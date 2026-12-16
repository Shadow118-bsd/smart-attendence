package com.smartattendance.modules.identity_tenant.internal.domain;

import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure domain authorization, validation, and EC P-256 key parsing policy for identity_tenant.
 * Implements: FR-001, FR-002, FR-008, BR-001, BR-003, REQ-ATZ-01, REQ-ATZ-02.
 */
public final class IdentityAccessPolicy {

    private static final Set<String> WEB_ADMIN_ROLES = Set.of("OWNER", "ADMIN", "HR", "ACCOUNTANT", "MANAGER");
    private static final Set<String> ORG_ADMIN_ROLES = Set.of("OWNER", "ADMIN");
    private static final Set<String> TENANT_WIDE_ROLES = Set.of("OWNER", "ADMIN", "HR", "ACCOUNTANT");
    private static final Set<String> PROVISION_ROLES = Set.of("OWNER", "ADMIN", "HR");
    private static final Set<String> ALL_ROLES = Set.of("OWNER", "ADMIN", "HR", "ACCOUNTANT", "MANAGER", "EMPLOYEE");
    private static final Set<String> ORG_TYPES = Set.of("OFFICE", "CAFE", "HYBRID");
    private static final Set<String> BRANCH_TYPES = Set.of("OFFICE", "CAFE");
    private static final Set<String> EMPLOYMENT_TYPES = Set.of("MONTHLY_FIXED", "HOURLY_SHIFT");

    private IdentityAccessPolicy() {}

    public static boolean isAllowedOnWebAdmin(String role) {
        return role != null && WEB_ADMIN_ROLES.contains(role.toUpperCase(Locale.ROOT));
    }

    public static boolean isOwner(String role) {
        return role != null && "OWNER".equalsIgnoreCase(role.trim());
    }

    public static boolean isOrgAdmin(String role) {
        return role != null && ORG_ADMIN_ROLES.contains(role.toUpperCase(Locale.ROOT));
    }

    public static boolean isTenantWide(String role) {
        return role != null && TENANT_WIDE_ROLES.contains(role.toUpperCase(Locale.ROOT));
    }

    public static boolean canProvisionUsers(String role) {
        return role != null && PROVISION_ROLES.contains(role.toUpperCase(Locale.ROOT));
    }

    public static boolean canProvisionTargetRole(String callerRole, String targetRole) {
        if (!canProvisionUsers(callerRole) || !isValidRole(targetRole)) return false;
        if ("HR".equalsIgnoreCase(callerRole) && isOrgAdmin(targetRole)) return false;
        // ADMIN (IT/Ops) không được tạo hoặc nâng quyền lên OWNER
        if ("ADMIN".equalsIgnoreCase(callerRole) && isOwner(targetRole)) return false;
        return true;
    }

    public static boolean canManagerAccessBranch(String role, UUID assignedBranchId, UUID targetBranchId) {
        if (targetBranchId == null) return false;
        if (isTenantWide(role)) return true;
        return assignedBranchId != null && assignedBranchId.equals(targetBranchId);
    }

    public static boolean canApproveBranchDecision(String approverRole, UUID approverBranchId, UUID targetBranchId) {
        if (approverRole == null) return false;
        if (isOrgAdmin(approverRole)) return true;
        return "MANAGER".equalsIgnoreCase(approverRole)
                && approverBranchId != null && approverBranchId.equals(targetBranchId);
    }

    public static boolean isValidRole(String role) {
        return role != null && ALL_ROLES.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    public static String normalizeOrgType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return ORG_TYPES.contains(up) ? up : null;
    }

    public static String normalizeBranchType(String raw, String fallback) {
        if (raw != null && !raw.isBlank()) {
            String up = raw.trim().toUpperCase(Locale.ROOT);
            if (BRANCH_TYPES.contains(up)) return up;
        }
        return fallback;
    }

    public static boolean isValidEmploymentType(String raw) {
        return raw != null && EMPLOYMENT_TYPES.contains(raw.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * Parses a Base64URL (Android SignedFace format) or standard Base64 X.509 SPKI EC P-256 public key.
     */
    public static Optional<ECPublicKey> parseEcP256PublicKey(String encodedSpki) {
        if (encodedSpki == null || encodedSpki.isBlank()) return Optional.empty();
        String trimmed = encodedSpki.trim();
        byte[] der = decodeBase64Flexible(trimmed);
        if (der == null || der.length == 0) return Optional.empty();
        try {
            PublicKey key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
            if (key instanceof ECPublicKey ecKey && ecKey.getParams().getOrder().bitLength() == 256) {
                return Optional.of(ecKey);
            }
            return Optional.empty();
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private static byte[] decodeBase64Flexible(String value) {
        try {
            return Base64.getUrlDecoder().decode(value);
        } catch (IllegalArgumentException ignored) {
            try {
                return Base64.getDecoder().decode(value);
            } catch (IllegalArgumentException ignored2) {
                return null;
            }
        }
    }
}
