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

    public static boolean canManageBranchTempOutPolicy(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "MANAGER".equals(r);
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

    /**
     * Chính sách chọn người để xếp ca:
     * - Không ai được xếp ca cho Chủ hệ thống (OWNER).
     * - Quản lý chi nhánh (MANAGER) chỉ được xếp ca cho nhân viên (EMPLOYEE) thuộc chi nhánh
     *   hoặc cho chính bản thân mình (làm bù ca khi thiếu người).
     */
    public static boolean canAssignShiftTo(
            String actorRole,
            String actorEmail,
            String targetRole,
            String targetEmail) {
        String tr = norm(targetRole);
        if ("OWNER".equals(tr)) {
            return false;
        }
        String ar = norm(actorRole);
        if ("MANAGER".equals(ar)) {
            if ("EMPLOYEE".equals(tr)) {
                return true;
            }
            return actorEmail != null
                    && !actorEmail.trim().isEmpty()
                    && targetEmail != null
                    && actorEmail.trim().equalsIgnoreCase(targetEmail.trim());
        }
        return canManageRoster(ar);
    }

    public static boolean canApproveRequests(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r)
                || "MANAGER".equals(r);
    }

    /** Chủ hệ thống, Kế toán & Quản lý chi nhánh Cafe: được xem sổ/biểu đồ doanh thu. */
    public static boolean canViewRevenue(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ACCOUNTANT".equals(r) || "MANAGER".equals(r);
    }

    /** Kế toán & Chủ hệ thống: xem yêu cầu sửa sau khóa & quét cảnh báo chậm chốt. */
    public static boolean canManageRevenue(String role) {
        String r = norm(role);
        return "OWNER".equals(r) || "ACCOUNTANT".equals(r);
    }

    /**
     * Chỉ Kế toán được phép chốt khóa doanh thu và gửi yêu cầu sửa sau khóa.
     * Chủ hệ thống (OWNER) chỉ xem biểu đồ/chi tiết doanh thu và phê duyệt sửa, KHÔNG nhập doanh thu.
     */
    public static boolean canInputRevenue(String role) {
        return "ACCOUNTANT".equals(norm(role));
    }

    /** Chỉ Kế toán được phép nhập / cập nhật sổ doanh thu OPEN (OWNER và MANAGER KHÔNG được nhập). */
    public static boolean canSubmitOpenRevenue(String role) {
        return "ACCOUNTANT".equals(norm(role));
    }

    /** Chỉ Chủ hệ thống (OWNER) xem chỉ số Labor Cost %. Kế toán chỉ xem chi tiết doanh thu. */
    public static boolean canViewLaborCost(String role) {
        return "OWNER".equals(norm(role));
    }

    /** Chỉ hiển thị phân hệ Doanh thu & Labor Cost khi tổ chức có mô hình CAFE hoặc HYBRID. */
    public static boolean canAccessRevenueForOrg(String role, String orgType) {
        if (!canViewRevenue(role)) return false;
        if (orgType == null || orgType.isBlank()) return true;
        String org = orgType.trim().toUpperCase(Locale.ROOT);
        return "CAFE".equals(org) || "HYBRID".equals(org);
    }

    /** Xem thống kê & biểu đồ giờ công nhân sự toàn chuỗi / theo chi nhánh / từng nhân sự. */
    public static boolean canViewWorkHours(String role) {
        return canAccessAdminHub(role);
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

    public static boolean canUpdateEmployeePayRate(String role) {
        String r = norm(role);
        return "OWNER".equals(r)
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r);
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
