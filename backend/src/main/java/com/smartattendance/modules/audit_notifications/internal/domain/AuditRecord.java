package com.smartattendance.modules.audit_notifications.internal.domain;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure immutable 6-field Audit Record domain model with automatic sensitive-key redaction.
 * Implements: BR-006, REQ-LOG-02, REQ-LOG-03.
 */
public record AuditRecord(
        UUID id,
        UUID tenantId,
        UUID actorId,
        String action,
        String resourceType,
        String resourceId,
        String result,
        Map<String, Object> context,
        Instant createdAt
) {
    private static final Set<String> VALID_RESULTS = Set.of("SUCCESS", "DENIED", "FAILED");
    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password", "token", "secret", "authorization", "cookie",
            "refreshtoken", "publickey", "embedding", "biometric", "facevector"
    );

    public static AuditRecord create(
            UUID id,
            UUID tenantId,
            UUID actorId,
            String action,
            String resourceType,
            String resourceId,
            String result,
            Map<String, Object> rawContext,
            Instant createdAt
    ) {
        String normalizedResult = (result != null && VALID_RESULTS.contains(result.toUpperCase(Locale.ROOT)))
                ? result.toUpperCase(Locale.ROOT)
                : "SUCCESS";
        return new AuditRecord(
                id,
                tenantId,
                actorId,
                truncate(action, 80),
                truncate(resourceType, 80),
                truncate(resourceId != null ? resourceId : "N/A", 100),
                normalizedResult,
                redactContext(rawContext),
                createdAt
        );
    }

    private static Map<String, Object> redactContext(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        Map<String, Object> safe = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            String key = entry.getKey();
            if (key == null) continue;
            String lower = key.toLowerCase(Locale.ROOT);
            boolean sensitive = SENSITIVE_KEYS.stream().anyMatch(lower::contains);
            safe.put(key, sensitive ? "[REDACTED]" : entry.getValue());
        }
        return Collections.unmodifiableMap(safe);
    }

    private static String truncate(String val, int max) {
        if (val == null) return "";
        return val.length() <= max ? val : val.substring(0, max);
    }
}
