package com.smartattendance.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.smartattendance.mobile.core.network.AdminPlatformApi;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.features.admin.AdminAccessPolicy;
import com.smartattendance.mobile.features.admin.AdminApiErrorParser;
import com.smartattendance.mobile.features.admin.AdminUxFormatter;
import com.smartattendance.mobile.features.admin.RevenueChartAggregator;

import org.junit.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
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

        // Org & Branch management: OWNER / ADMIN only (and enter Dashboard directly without shift check-in)
        assertTrue(AdminAccessPolicy.canManageOrgAndBranches("OWNER"));
        assertTrue(AdminAccessPolicy.canManageOrgAndBranches("ADMIN"));
        assertTrue(AdminAccessPolicy.isExecutiveDashboardOnly("OWNER"));
        assertTrue(AdminAccessPolicy.isExecutiveDashboardOnly("ADMIN"));
        assertFalse(AdminAccessPolicy.isExecutiveDashboardOnly("MANAGER"));
        assertFalse(AdminAccessPolicy.isExecutiveDashboardOnly("EMPLOYEE"));
        assertFalse(AdminAccessPolicy.canManageOrgAndBranches("HR"));
        assertFalse(AdminAccessPolicy.canManageOrgAndBranches("MANAGER"));

        // HR cannot escalate to OWNER or ADMIN
        List<String> hrRoles = AdminAccessPolicy.assignableRolesFor("HR");
        assertTrue(hrRoles.contains("EMPLOYEE"));
        assertTrue(hrRoles.contains("MANAGER"));
        assertFalse(hrRoles.contains("OWNER"));
        assertFalse(hrRoles.contains("ADMIN"));

        // OWNER can assign all roles
        List<String> ownerRoles = AdminAccessPolicy.assignableRolesFor("OWNER");
        assertTrue(ownerRoles.contains("OWNER"));
        assertTrue(ownerRoles.contains("ADMIN"));

        // MANAGER can approve device reset, manage branch invites & roster, but not manage revenue
        assertTrue(AdminAccessPolicy.canApproveDeviceReset("MANAGER"));
        assertTrue(AdminAccessPolicy.canManageBranchInvites("MANAGER"));
        assertTrue(AdminAccessPolicy.canManageRoster("MANAGER"));
        assertFalse(AdminAccessPolicy.canManageRevenue("MANAGER"));
        assertFalse(AdminAccessPolicy.canCreateOrEditUsers("MANAGER"));
        assertFalse(AdminAccessPolicy.canManagePayPolicies("MANAGER"));
        assertFalse(AdminAccessPolicy.canSwitchAllBranches("MANAGER"));

        // Revenue & Locked Edit & Accountant Payroll permissions
        assertTrue(AdminAccessPolicy.canViewRevenue("OWNER"));
        assertTrue(AdminAccessPolicy.canViewRevenue("ADMIN"));
        assertTrue(AdminAccessPolicy.canViewRevenue("ACCOUNTANT"));
        assertFalse(AdminAccessPolicy.canInputRevenue("OWNER"));
        assertFalse(AdminAccessPolicy.canInputRevenue("ADMIN"));
        assertTrue(AdminAccessPolicy.canInputRevenue("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canViewLaborCost("OWNER"));
        assertTrue(AdminAccessPolicy.canViewLaborCost("ADMIN"));
        assertFalse(AdminAccessPolicy.canViewLaborCost("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canApproveLockedRevenueEdit("OWNER"));
        assertFalse(AdminAccessPolicy.canApproveLockedRevenueEdit("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canViewManualAdjustments("ACCOUNTANT"));
        assertFalse(AdminAccessPolicy.canViewManualAdjustments("EMPLOYEE"));

        // Accountant full payroll privileges
        assertTrue(AdminAccessPolicy.canManagePayPolicies("OWNER"));
        assertTrue(AdminAccessPolicy.canManagePayPolicies("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canUpdateEmployeePayRate("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canRunPayroll("ACCOUNTANT"));
        assertFalse(AdminAccessPolicy.canManagePayPolicies("HR"));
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

    @Test
    public void revenueChartAggregatorGroupsByDayWeekAndQuarterCorrectly() {
        AdminPlatformApi.DailySeriesPointDto p1 = point("2026-02-10", 5_000_000, 5_000_000, 0, 80);
        AdminPlatformApi.DailySeriesPointDto p2 = point("2026-12-14", 10_000_000, 10_000_000, 0, 150);
        AdminPlatformApi.DailySeriesPointDto p3 = point("2026-12-15", 4_800_000, 0, 4_800_000, 70);

        List<RevenueChartAggregator.Bucket> byDay =
                RevenueChartAggregator.aggregate(
                        Arrays.asList(p2, p3),
                        RevenueChartAggregator.Granularity.DAY,
                        LocalDate.of(2026, 12, 1),
                        LocalDate.of(2026, 12, 31));
        assertEquals(2, byDay.size());
        assertEquals("14/12", byDay.get(0).label);
        assertEquals(0, BigDecimal.valueOf(10_000_000).compareTo(byDay.get(0).lockedRevenue));
        assertEquals("15/12", byDay.get(1).label);
        assertEquals(0, BigDecimal.valueOf(4_800_000).compareTo(byDay.get(1).openRevenue));

        // 2026-12-14 (Mon) and 2026-12-15 (Tue) belong to the exact same ISO week
        List<RevenueChartAggregator.Bucket> byWeek =
                RevenueChartAggregator.aggregate(
                        Arrays.asList(p2, p3),
                        RevenueChartAggregator.Granularity.WEEK,
                        LocalDate.of(2026, 11, 1),
                        LocalDate.of(2026, 12, 31));
        assertEquals(1, byWeek.size());
        assertEquals(0, BigDecimal.valueOf(14_800_000).compareTo(byWeek.get(0).totalRevenue));
        assertEquals(220, byWeek.get(0).orderCount);

        // Quarterly across full 2026 produces Q1..Q4 with exact sums in Q1 and Q4
        List<RevenueChartAggregator.Bucket> byQuarter =
                RevenueChartAggregator.aggregate(
                        Arrays.asList(p1, p2, p3),
                        RevenueChartAggregator.Granularity.QUARTER,
                        LocalDate.of(2026, 1, 1),
                        LocalDate.of(2026, 12, 31));
        assertEquals(4, byQuarter.size());
        assertEquals("Q1/26", byQuarter.get(0).label);
        assertEquals(0, BigDecimal.valueOf(5_000_000).compareTo(byQuarter.get(0).totalRevenue));
        assertEquals("Q4/26", byQuarter.get(3).label);
        assertEquals(0, BigDecimal.valueOf(14_800_000).compareTo(byQuarter.get(3).totalRevenue));

        // Compact VND formatting
        assertEquals("14.8tr", RevenueChartAggregator.formatCompactVnd(BigDecimal.valueOf(14_800_000)));
        assertEquals("10tr", RevenueChartAggregator.formatCompactVnd(BigDecimal.valueOf(10_000_000)));
        assertEquals("850k", RevenueChartAggregator.formatCompactVnd(BigDecimal.valueOf(850_000)));
        assertEquals("1.2tỷ", RevenueChartAggregator.formatCompactVnd(BigDecimal.valueOf(1_200_000_000)));
    }

    private static AdminPlatformApi.DailySeriesPointDto point(
            String date, long total, long locked, long open, int orders) {
        AdminPlatformApi.DailySeriesPointDto dto = new AdminPlatformApi.DailySeriesPointDto();
        dto.date = date;
        dto.totalRevenue = BigDecimal.valueOf(total);
        dto.lockedRevenue = BigDecimal.valueOf(locked);
        dto.openRevenue = BigDecimal.valueOf(open);
        dto.orderCount = orders;
        return dto;
    }
}
