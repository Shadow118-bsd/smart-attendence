package com.smartattendance.mobile.features.admin;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Chính sách phân quyền RBAC/ABAC dùng chung cho mọi màn hình Quản trị trên Android,
 * khớp 100% quy tắc Backend Security để tránh lặp logic và giảm lỗi giữa các Role.
 */
public final class AdminAccessPolicy {

    private AdminAccessPolicy() {}

    private static String norm(String role) {
        return role == null ? "EMPLOYEE" : role.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean canAccessAdminHub(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "ADMIN".equals(r)
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r)
                || "MANAGER".equals(r);
    }

    public static boolean canSwitchAllBranches(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "ADMIN".equals(r)
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r);
    }

    public static boolean canManageOrgAndBranches(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r);
    }

    /**
     * Chủ hệ thống / Quản trị viên vào thẳng Dashboard quản trị, không có ca phân công cá nhân.
     */
    public static boolean isExecutiveDashboardOnly(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r);
    }

    public static boolean canPinBranchLocation(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "MANAGER".equals(r);
    }

    public static boolean canCreateOrEditUsers(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "HR".equals(r);
    }

    public static boolean canApproveDeviceReset(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "MANAGER".equals(r);
    }

    public static boolean canManageBranchInvites(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "MANAGER".equals(r);
    }

    public static boolean canManageRoster(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "ADMIN".equals(r)
                || "HR".equals(r)
                || "MANAGER".equals(r);
    }

    public static boolean canApproveRequests(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "ADMIN".equals(r)
                || "HR".equals(r)
                || "MANAGER".equals(r);
    }

    public static boolean canViewRevenue(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "ACCOUNTANT".equals(r);
    }

    /**
     * Chỉ Kế toán được phép nhập doanh thu ngày, chốt khóa và gửi yêu cầu sửa sau khóa.
     * Chủ hệ thống (OWNER / ADMIN) chỉ xem biểu đồ/chi tiết doanh thu và phê duyệt sửa.
     */
    public static boolean canInputRevenue(String role) {
        return "ACCOUNTANT".equals(norm(role));
    }

    public static boolean canViewLaborCost(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r);
    }

    public static boolean canManageRevenue(String role) {
        return canViewRevenue(role);
    }

    public static boolean canApproveLockedRevenueEdit(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r);
    }

    public static boolean canViewManualAdjustments(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "ADMIN".equals(r)
                || "ACCOUNTANT".equals(r)
                || "MANAGER".equals(r);
    }

    public static boolean canManagePayPolicies(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "ACCOUNTANT".equals(r);
    }

    public static boolean canUpdateEmployeePayRate(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "ADMIN".equals(r)
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r);
    }

    public static boolean canRunPayroll(String role) {
        return canAccessAdminHub(role);
    }

    public static List<String> assignableRolesFor(String actorRole) {
        String r = norm(actorRole);
        if ("OWNER".equals(r) || "ADMIN".equals(r)) {
            return Arrays.asList("EMPLOYEE", "MANAGER", "HR", "ACCOUNTANT", "ADMIN", "OWNER");
        }
        if ("HR".equals(r)) {
            return Arrays.asList("EMPLOYEE", "MANAGER", "HR", "ACCOUNTANT");
        }
        return List.of();
    }
}
