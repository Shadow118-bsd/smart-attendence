package com.smartattendance.shared.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenProviderTest {

    private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

    @Test
    void signsAndVerifiesTokenWithSubAndTenantClaims() {
        JwtTokenProvider provider = new JwtTokenProvider(new ObjectMapper(), VALID_SECRET, 60, 30);
        provider.validateConfig();

        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        AuthenticatedPrincipal original = new AuthenticatedPrincipal(
                userId, tenantId, "owner@demo.vn", "OWNER", "MONTHLY_FIXED", branchId
        );

        String token = provider.createAccessToken(original);
        Optional<AuthenticatedPrincipal> parsed = provider.parseAndVerify(token);

        assertThat(parsed).isPresent();
        assertThat(parsed.get().userId()).isEqualTo(userId);
        assertThat(parsed.get().tenantId()).isEqualTo(tenantId);
        assertThat(parsed.get().defaultBranchId()).isEqualTo(branchId);
        assertThat(parsed.get().role()).isEqualTo("OWNER");
    }

    @Test
    void rejectsTamperedOrExpiredTokens() {
        JwtTokenProvider provider = new JwtTokenProvider(new ObjectMapper(), VALID_SECRET, 60, 30);
        AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                UUID.randomUUID(), UUID.randomUUID(), "mgr@demo.vn", "MANAGER", "MONTHLY_FIXED", null
        );
        String token = provider.createAccessToken(principal);
        String tampered = token.substring(0, token.length() - 2) + "xx";

        assertThat(provider.parseAndVerify(tampered)).isEmpty();
        assertThat(provider.parseAndVerify("not.a.jwt")).isEmpty();

        JwtTokenProvider expiredProvider = new JwtTokenProvider(new ObjectMapper(), VALID_SECRET, -1, 30);
        String expired = expiredProvider.createAccessToken(principal);
        assertThat(expiredProvider.parseAndVerify(expired)).isEmpty();
    }

    @Test
    void failsFastWhenJwtSecretTooShort() {
        JwtTokenProvider weak = new JwtTokenProvider(new ObjectMapper(), "too-short-secret", 60, 30);
        assertThatThrownBy(weak::validateConfig).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void generatesOpaqueRefreshTokensAndDeterministicSha256() {
        JwtTokenProvider provider = new JwtTokenProvider(new ObjectMapper(), VALID_SECRET, 60, 30);
        String rt1 = provider.generateOpaqueRefreshToken();
        String rt2 = provider.generateOpaqueRefreshToken();

        assertThat(rt1).startsWith("sa_rt_").isNotEqualTo(rt2);
        assertThat(provider.sha256Hex(rt1)).hasSize(64).isEqualTo(provider.sha256Hex(rt1));
    }
}
