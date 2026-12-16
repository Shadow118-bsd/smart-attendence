package com.smartattendance.modules.identity_tenant.internal.domain;

import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.BranchInvite;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;

/**
 * Pure domain policy for 1-hour branch invites, 1-branch member locking,
 * and standard CAFE display formatting ("Họ tên - Chức danh").
 */
public final class BranchInvitePolicy {

    public static final long INVITE_TTL_MINUTES = 60L;
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private BranchInvitePolicy() {}

    public static Instant computeExpiry(Instant createdAt) {
        return createdAt.plus(INVITE_TTL_MINUTES, ChronoUnit.MINUTES);
    }

    public static boolean isExpired(BranchInvite invite, Instant now) {
        if (invite == null || invite.expiresAt() == null || now == null) return true;
        return !invite.expiresAt().isAfter(now);
    }

    public static String effectiveStatus(BranchInvite invite, Instant now) {
        if (invite == null) return "EXPIRED";
        if ("REVOKED".equalsIgnoreCase(invite.status()) || invite.revokedAt() != null) {
            return "REVOKED";
        }
        if ("EXPIRED".equalsIgnoreCase(invite.status()) || isExpired(invite, now)) {
            return "EXPIRED";
        }
        return "ACTIVE";
    }

    public static boolean isUsable(BranchInvite invite, Instant now) {
        return "ACTIVE".equals(effectiveStatus(invite, now));
    }

    public static boolean canManageBranchInvites(String callerRole, UUID callerBranchId, UUID targetBranchId) {
        if (callerRole == null || targetBranchId == null) return false;
        if (IdentityAccessPolicy.isOrgAdmin(callerRole) || "HR".equalsIgnoreCase(callerRole.trim())) return true;
        return "MANAGER".equalsIgnoreCase(callerRole)
                && callerBranchId != null
                && callerBranchId.equals(targetBranchId);
    }

    public static String generateInviteCode() {
        StringBuilder sb = new StringBuilder("CF-");
        for (int i = 0; i < 6; i++) {
            sb.append(CODE_ALPHABET.charAt(SECURE_RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    public static String formatDisplayNameWithTitle(String fullName, String jobTitle, String role) {
        String cleanName = fullName == null ? "" : fullName.trim();
        String title = (jobTitle != null && !jobTitle.isBlank())
                ? jobTitle.trim()
                : defaultTitleForRole(role);
        if (cleanName.isEmpty()) return title;
        if (title.isEmpty()) return cleanName;
        return cleanName + " - " + title;
    }

    public static String defaultTitleForRole(String role) {
        if (role == null) return "Nhân viên";
        return switch (role.trim().toUpperCase(Locale.ROOT)) {
            case "OWNER" -> "Chủ hệ thống";
            case "ADMIN" -> "Quản trị vận hành / IT";
            case "HR" -> "Nhân sự";
            case "ACCOUNTANT" -> "Kế toán";
            case "MANAGER" -> "Quản lý chi nhánh";
            default -> "Nhân viên";
        };
    }
}
