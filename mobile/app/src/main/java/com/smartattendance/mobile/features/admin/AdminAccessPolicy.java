package com.smartattendance.mobile.features.admin;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Chính sách phân quyền RBAC/ABAC dùng chung cho mọi màn hình Quản trị trên Android,
 * khớp 100% quy tắc Backend Security & Web Admin roleCapabilities.ts.
 *
 * Phân tách rõ:
 * - OWNER: Chủ doanh nghiệp / Chủ chuỗi (toàn quyền tổ chức, tài chính, duyệt sửa doanh thu khóa).
 * - ADMIN: Quản trị vận hành / IT (chi nhánh, GPS/Wi-Fi, tài khoản trừ OWNER, reset máy, audit; KHÔNG xử lý tiền/lương/doanh thu).
 * - HR: Nhân sự (tài khoản trừ OWNER/ADMIN, mã mời 1h, điều chuyển chi nhánh, lịch ca, đơn nhân sự, preview công).
 * - ACCOUNTANT: Kế toán (đối soát sửa công, thẩm định kỳ khóa, chốt lương LOCKED -> PAID, chính sách lương, chốt doanh thu Cafe).
 * - MANAGER: Quản lý chi nhánh (Branch ABAC: GPS/Wi-Fi, mã mời 1h, lịch ca, duyệt đơn CN, preview công CN, nhập doanh thu OPEN cho CN Cafe).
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

    public static boolean canChangeOrgType(String role) {
        return "OWNER".equals(norm(role));
    }

    public static boolean canManageOrgAndBranches(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r);
    }

    public static boolean canViewBranches(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "HR".equals(r) || "MANAGER".equals(r);
    }

    /**
     * Chủ hệ thống / Quản trị vận hành IT vào thẳng Dashboard quản trị, không có ca phân công cá nhân.
     */
    public static boolean isExecutiveDashboardOnly(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r);
    }

    public static boolean canViewLivePresence(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "HR".equals(r) || "MANAGER".equals(r);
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
        return "OWNER".equals(r) || "ADMIN".equals(r) || "HR".equals(r) || "MANAGER".equals(r);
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
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r)
                || "MANAGER".equals(r);
    }

    /** Kế toán & Chủ hệ thống: chốt khóa LOCKED, xin sửa, quét cảnh báo chậm chốt. */
    public static boolean canManageRevenue(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ACCOUNTANT".equals(r);
    }

    /** Chủ hệ thống, Kế toán & Quản lý chi nhánh Cafe: nhập sổ doanh thu OPEN & xem sổ. */
    public static boolean canSubmitOpenRevenue(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ACCOUNTANT".equals(r) || "MANAGER".equals(r);
    }

    /** Chỉ hiển thị phân hệ Doanh thu & Labor Cost khi tổ chức có mô hình CAFE hoặc HYBRID. */
    public static boolean canAccessRevenueForOrg(String role, String orgType) {
        if (!canSubmitOpenRevenue(role)) return false;
        if (orgType == null || orgType.isBlank()) return true;
        String org = orgType.trim().toUpperCase(Locale.ROOT);
        return "CAFE".equals(org) || "HYBRID".equals(org);
    }

    /** Chỉ Chủ hệ thống (OWNER) được duyệt sửa doanh thu đã chốt khóa. */
    public static boolean canApproveLockedRevenueEdit(String role) {
        return "OWNER".equals(norm(role));
    }

    public static boolean canViewManualAdjustments(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r)
                || "MANAGER".equals(r);
    }

    public static boolean canReviewManualAdjustments(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ACCOUNTANT".equals(r);
    }

    public static boolean canManagePayPolicies(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ACCOUNTANT".equals(r);
    }

    public static boolean canPreviewPayroll(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r)
                || "MANAGER".equals(r);
    }

    /** Maker-Checker: chỉ OWNER và ACCOUNTANT được chốt khóa sổ kỳ lương (LOCKED) và xác nhận chi trả (PAID). */
    public static boolean canRunPayroll(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ACCOUNTANT".equals(r);
    }

    public static boolean canMarkPayrollPaid(String role) {
        return canRunPayroll(role);
    }

    public static List<String> assignableRolesFor(String actorRole) {
        String r = norm(actorRole);
        if ("OWNER".equals(r)) {
            return Arrays.asList("EMPLOYEE", "MANAGER", "HR", "ACCOUNTANT", "ADMIN", "OWNER");
        }
        if ("ADMIN".equals(r)) {
            return Arrays.asList("EMPLOYEE", "MANAGER", "HR", "ACCOUNTANT", "ADMIN");
        }
        if ("HR".equals(r)) {
            return Arrays.asList("EMPLOYEE", "MANAGER", "HR", "ACCOUNTANT");
        }
        return List.of();
    }
}
