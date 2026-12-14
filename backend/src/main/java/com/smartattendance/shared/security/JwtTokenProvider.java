package com.smartattendance.shared.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure Java 17 RFC 7519 HS256 JWT signer/verifier + CSPRNG opaque refresh token generator.
 * Compatible with Android SecureSessionManager (reads sub & tenantId/tenant_id claims).
 * Enforces Fail-Fast secret validation (REQ-CFG-03).
 */
@Component
public class JwtTokenProvider {

    private static final String HMAC_ALG = "HmacSHA256";
    private static final Base64.Encoder B64_URL_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_URL_DEC = Base64.getUrlDecoder();
    private static final String HEADER_B64 = B64_URL_ENC.encodeToString(
            "{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8)
    );

    private final SecureRandom secureRandom = new SecureRandom();
    private final ObjectMapper objectMapper;
    private final String jwtSecret;
    private final long accessTokenTtlMinutes;
    private final long refreshTokenTtlDays;

    public JwtTokenProvider(
            ObjectMapper objectMapper,
            @Value("${app.security.jwt-secret:}") String jwtSecret,
            @Value("${app.security.access-token-ttl-minutes:60}") long accessTokenTtlMinutes,
            @Value("${app.security.refresh-token-ttl-days:30}") long refreshTokenTtlDays
    ) {
        this.objectMapper = objectMapper;
        this.jwtSecret = jwtSecret;
        this.accessTokenTtlMinutes = accessTokenTtlMinutes;
        this.refreshTokenTtlDays = refreshTokenTtlDays;
    }

    @PostConstruct
    void validateConfig() {
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("app.security.jwt-secret must be configured with at least 32 bytes (256-bit)");
        }
    }

    public String createAccessToken(AuthenticatedPrincipal principal) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(accessTokenTtlMinutes * 60);

        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", principal.userId().toString());
        claims.put("tenantId", principal.tenantId().toString());
        claims.put("email", principal.email());
        claims.put("role", principal.role());
        claims.put("empType", principal.employmentType());
        if (principal.defaultBranchId() != null) {
            claims.put("branchId", principal.defaultBranchId().toString());
        }
        claims.put("jti", UUID.randomUUID().toString());
        claims.put("iat", now.getEpochSecond());
        claims.put("exp", exp.getEpochSecond());

        try {
            String payloadB64 = B64_URL_ENC.encodeToString(objectMapper.writeValueAsBytes(claims));
            String signingInput = HEADER_B64 + "." + payloadB64;
            String signatureB64 = B64_URL_ENC.encodeToString(hmacSha256(signingInput));
            return signingInput + "." + signatureB64;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign JWT token", ex);
        }
    }

    public Optional<AuthenticatedPrincipal> parseAndVerify(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        String[] parts = token.split("\\.");
        if (parts.length != 3) return Optional.empty();
        try {
            String signingInput = parts[0] + "." + parts[1];
            byte[] expectedSig = hmacSha256(signingInput);
            byte[] actualSig = B64_URL_DEC.decode(parts[2]);
            if (!MessageDigest.isEqual(expectedSig, actualSig)) return Optional.empty();

            byte[] payloadBytes = B64_URL_DEC.decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(payloadBytes, new TypeReference<>() {});
            Object expObj = claims.get("exp");
            if (!(expObj instanceof Number expNum)) return Optional.empty();
            if (Instant.now().getEpochSecond() >= expNum.longValue()) return Optional.empty();

            UUID userId = UUID.fromString(String.valueOf(claims.get("sub")));
            UUID tenantId = UUID.fromString(String.valueOf(
                    claims.containsKey("tenantId") ? claims.get("tenantId") : claims.get("tenant_id")
            ));
            String email = String.valueOf(claims.get("email"));
            String role = String.valueOf(claims.get("role"));
            String empType = String.valueOf(claims.get("empType"));
            UUID branchId = claims.get("branchId") != null ? UUID.fromString(String.valueOf(claims.get("branchId"))) : null;

            return Optional.of(new AuthenticatedPrincipal(userId, tenantId, email, role, empType, branchId));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public String generateOpaqueRefreshToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return "sa_rt_" + B64_URL_ENC.encodeToString(bytes);
    }

    public String sha256Hex(String rawToken) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public long getRefreshTokenTtlDays() {
        return refreshTokenTtlDays;
    }

    private byte[] hmacSha256(String data) throws Exception {
        Mac mac = Mac.getInstance(HMAC_ALG);
        mac.init(new SecretKeySpec(jwtSecret.getBytes(StandardCharsets.UTF_8), HMAC_ALG));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }
}
