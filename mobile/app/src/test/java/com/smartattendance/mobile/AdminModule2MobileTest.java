package com.smartattendance.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.features.admin.AdminAccessPolicy;
import com.smartattendance.mobile.features.admin.AdminApiErrorParser;
import com.smartattendance.mobile.features.admin.AdminUxFormatter;

import org.junit.Test;

import java.math.BigDecimal;
import java.util.List;

/**
 * Unit test cho phân hệ Quản trị Module 2 trên Android (chạy trực tiếp trong Android Studio).
 */
public class AdminModule2MobileTest {

    @Test
    public void rbacMatrixMatchesBackendRulesAcrossAllSixRoles() {
        // Admin Hub visibility
        assertTrue(AdminAccessPolicy.canAccessAdminHub("OWNER"));
        assertTrue(AdminAccessPolicy.canAccessAdminHub("ADMIN"));
        assertTrue(AdminAccessPolicy.canAccessAdminHub("HR"));
        assertTrue(AdminAccessPolicy.canAccessAdminHub("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canAccessAdminHub("MANAGER"));
        assertFalse(AdminAccessPolicy.canAccessAdminHub("EMPLOYEE"));
        assertTrue(SecureSessionManager.canAccessAdminHub("HR"));
        assertFalse(SecureSessionManager.canAccessAdminHub("EMPLOYEE"));

        // Org mode (OWNER only) & Branch creation (OWNER / ADMIN IT-Ops)
        assertTrue(AdminAccessPolicy.canChangeOrgType("OWNER"));
        assertFalse(AdminAccessPolicy.canChangeOrgType("ADMIN"));
        assertTrue(AdminAccessPolicy.canManageOrgAndBranches("OWNER"));
        assertTrue(AdminAccessPolicy.canManageOrgAndBranches("ADMIN"));
        assertTrue(AdminAccessPolicy.isExecutiveDashboardOnly("OWNER"));
        assertTrue(AdminAccessPolicy.isExecutiveDashboardOnly("ADMIN"));
        assertFalse(AdminAccessPolicy.isExecutiveDashboardOnly("MANAGER"));
        assertFalse(AdminAccessPolicy.isExecutiveDashboardOnly("EMPLOYEE"));
        assertFalse(AdminAccessPolicy.canManageOrgAndBranches("HR"));
        assertFalse(AdminAccessPolicy.canManageOrgAndBranches("MANAGER"));

        // HR cannot escalate to OWNER or ADMIN; ADMIN cannot escalate to OWNER
        List<String> hrRoles = AdminAccessPolicy.assignableRolesFor("HR");
        assertTrue(hrRoles.contains("EMPLOYEE"));
        assertTrue(hrRoles.contains("MANAGER"));
        assertFalse(hrRoles.contains("OWNER"));
        assertFalse(hrRoles.contains("ADMIN"));

        List<String> adminRoles = AdminAccessPolicy.assignableRolesFor("ADMIN");
        assertTrue(adminRoles.contains("ADMIN"));
        assertFalse(adminRoles.contains("OWNER"));

        // OWNER can assign all roles
        List<String> ownerRoles = AdminAccessPolicy.assignableRolesFor("OWNER");
        assertTrue(ownerRoles.contains("OWNER"));
        assertTrue(ownerRoles.contains("ADMIN"));

        // HR can manage branch invites & preview payroll, but cannot close payroll or manage revenue
        assertTrue(AdminAccessPolicy.canManageBranchInvites("HR"));
        assertTrue(AdminAccessPolicy.canPreviewPayroll("HR"));
        assertFalse(AdminAccessPolicy.canRunPayroll("HR"));
        assertFalse(AdminAccessPolicy.canSubmitOpenRevenue("HR"));

        // MANAGER can approve device reset, manage branch invites, roster, preview payroll & submit OPEN Cafe revenue
        assertTrue(AdminAccessPolicy.canApproveDeviceReset("MANAGER"));
        assertTrue(AdminAccessPolicy.canManageBranchInvites("MANAGER"));
        assertTrue(AdminAccessPolicy.canManageRoster("MANAGER"));
        assertTrue(AdminAccessPolicy.canPreviewPayroll("MANAGER"));
        assertFalse(AdminAccessPolicy.canRunPayroll("MANAGER"));
        assertTrue(AdminAccessPolicy.canSubmitOpenRevenue("MANAGER"));
        assertFalse(AdminAccessPolicy.canManageRevenue("MANAGER"));
        assertFalse(AdminAccessPolicy.canCreateOrEditUsers("MANAGER"));
        assertFalse(AdminAccessPolicy.canManagePayPolicies("MANAGER"));
        assertFalse(AdminAccessPolicy.canSwitchAllBranches("MANAGER"));

        // ADMIN (IT/Ops) does not manage revenue, payroll, or approve HR requests
        assertFalse(AdminAccessPolicy.canManageRevenue("ADMIN"));
        assertFalse(AdminAccessPolicy.canSubmitOpenRevenue("ADMIN"));
        assertFalse(AdminAccessPolicy.canApproveLockedRevenueEdit("ADMIN"));
        assertFalse(AdminAccessPolicy.canPreviewPayroll("ADMIN"));
        assertFalse(AdminAccessPolicy.canRunPayroll("ADMIN"));
        assertFalse(AdminAccessPolicy.canApproveRequests("ADMIN"));

        // ACCOUNTANT owns Maker-Checker payroll closing, policy, revenue lock, locked-period review & manual cross-check
        assertTrue(AdminAccessPolicy.canManageRevenue("OWNER"));
        assertTrue(AdminAccessPolicy.canManageRevenue("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canAccessRevenueForOrg("ACCOUNTANT", "CAFE"));
        assertFalse(AdminAccessPolicy.canAccessRevenueForOrg("ACCOUNTANT", "OFFICE"));
        assertTrue(AdminAccessPolicy.canApproveLockedRevenueEdit("OWNER"));
        assertFalse(AdminAccessPolicy.canApproveLockedRevenueEdit("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canRunPayroll("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canManagePayPolicies("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canReviewManualAdjustments("ACCOUNTANT"));
        assertFalse(AdminAccessPolicy.canViewLivePresence("ACCOUNTANT"));
        assertFalse(AdminAccessPolicy.canViewManualAdjustments("EMPLOYEE"));
    }

    @Test
    public void uxFormatterProducesCleanVietnameseLabels() {
        assertEquals("Chủ hệ thống", AdminUxFormatter.formatRole("OWNER"));
        assertEquals("Nhân sự (HR)", AdminUxFormatter.formatRole("HR"));
        assertEquals("Quản lý chi nhánh", AdminUxFormatter.formatRole("MANAGER"));
        assertEquals("Lương giờ / Theo ca", AdminUxFormatter.formatEmploymentType("HOURLY_SHIFT"));
        assertEquals("Ca gãy", AdminUxFormatter.formatShiftPattern("SPLIT_SHIFT"));
        assertEquals("Thiếu mốc vào ca hoặc ra ca", AdminUxFormatter.formatPayrollIssue("MISSING_MARK"));
        assertEquals("Chốt & khóa sổ kỳ lương", AdminUxFormatter.formatAuditAction("PAYROLL_RUN"));
        assertEquals("Liên kết thiết bị tin cậy", AdminUxFormatter.formatAuditAction("DEVICE_BOUND"));
        assertEquals("Chặn đăng nhập từ thiết bị lạ", AdminUxFormatter.formatAuditAction("LOGIN_DEVICE_MISMATCH"));
        assertEquals("Chốt khóa doanh thu ngày", AdminUxFormatter.formatAuditAction("REVENUE_LOCKED"));
        assertEquals("Xếp ca gãy 2 khung giờ", AdminUxFormatter.formatAuditAction("SPLIT_SHIFT_ASSIGNED"));
        assertEquals("Thiết bị", AdminUxFormatter.formatResourceType("USER_DEVICE"));
        assertEquals("Doanh thu chi nhánh", AdminUxFormatter.formatResourceType("BRANCH_REVENUE"));
        assertEquals("Bảng lương", AdminUxFormatter.formatResourceType("PAYROLL"));
        assertEquals("Đã chốt khóa", AdminUxFormatter.formatRevenueStatus("LOCKED"));
        assertEquals("Bị chặn sửa trực tiếp (đã khóa)", AdminUxFormatter.formatRevenueAction("BLOCKED_EDIT_LOCKED"));
        assertEquals("Tối ưu (≤ 25%)", AdminUxFormatter.formatLaborCostStatus("OPTIMAL"));
        assertEquals("8.0h", AdminUxFormatter.formatHours(480));
        assertTrue(AdminUxFormatter.formatVnd(BigDecimal.valueOf(200000)).contains("200"));
        assertTrue(AdminUxFormatter.formatHourlyRate(BigDecimal.valueOf(25000)).contains("/giờ"));
    }

    @Test
    public void shiftIsoRangeHandlesDaytimeAndOvernightShiftsInVietnamZone() {
        String[] day = AdminUxFormatter.buildShiftIsoRange("2026-12-15", "08:00", "17:30", false);
        assertEquals("2026-12-15T01:00:00Z", day[0]);
        assertEquals("2026-12-15T10:30:00Z", day[1]);

        String[] night = AdminUxFormatter.buildShiftIsoRange("2026-12-15", "22:00", "06:00", true);
        assertEquals("2026-12-15T15:00:00Z", night[0]);
        assertEquals("2026-12-15T23:00:00Z", night[1]);

        String[] bounds = AdminUxFormatter.resolveMonthBounds("2026-12");
        assertEquals("2026-12-01", bounds[0]);
        assertEquals("2026-12-31", bounds[1]);
    }

    @Test
    public void apiErrorParserExtractsBackendMessageCleanly() {
        String json = "{\"success\":false,\"error\":{\"code\":\"SHIFT_OVERLAP\",\"message\":\"Nhân sự đã có ca làm việc trùng thời gian.\"}}";
        assertEquals("Nhân sự đã có ca làm việc trùng thời gian.", AdminApiErrorParser.extractFromJson(json));
    }
}
