package com.smartattendance.modules.requests_approvals.internal.domain;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Pure domain decision & validation policy for HR requests and approvals (FR-005, BR-007).
 */
public final class HrRequestDecisionPolicy {

    private static final Set<String> USER_SUBMITTABLE_TYPES = Set.of(
            "LEAVE", "OVERTIME", "SHIFT_SWAP", "CORRECTION", "RESIGNATION", "FACE_REENROLLMENT"
    );
    private static final Set<String> SYSTEM_REQUEST_TYPES = Set.of(
            "LEAVE", "OVERTIME", "SHIFT_SWAP", "CORRECTION", "RESIGNATION",
            "FACE_REENROLLMENT", "LATE_CHECKOUT_REVIEW", "LOCKED_PERIOD_ADJUSTMENT"
    );
    private static final Set<String> EVIDENCE_TYPES = Set.of("PHOTO", "DOCUMENT");

    private HrRequestDecisionPolicy() {}

    public static String normalizeUserRequestType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return USER_SUBMITTABLE_TYPES.contains(up) ? up : null;
    }

    public static String normalizeSystemRequestType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return SYSTEM_REQUEST_TYPES.contains(up) ? up : null;
    }

    public static String normalizeDecision(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if ("APPROVE".equals(up) || "APPROVED".equals(up)) return "APPROVED";
        if ("REJECT".equals(up) || "REJECTED".equals(up)) return "REJECTED";
        return null;
    }

    public static String normalizeEvidenceMediaType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return EVIDENCE_TYPES.contains(up) ? up : null;
    }

    public static boolean isPending(String status) {
        return "PENDING".equalsIgnoreCase(status);
    }

    public static boolean matchesExpectedVersion(long currentVersion, long expectedVersion) {
        return currentVersion == expectedVersion;
    }

    public static boolean isSelfApproval(UUID requesterId, UUID approverId) {
        return requesterId != null && requesterId.equals(approverId);
    }
}
