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
import com.smartattendance.mobile.features.admin.WorkHoursChartAggregator;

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

        // MANAGER can approve device reset, manage branch invites, roster, preview branch EMPLOYEE payroll & view own branch revenue read-only (NO revenue input!)
        assertTrue(AdminAccessPolicy.canApproveDeviceReset("MANAGER"));
        assertTrue(AdminAccessPolicy.canManageBranchInvites("MANAGER"));
        assertTrue(AdminAccessPolicy.canManageRoster("MANAGER"));
        assertTrue(AdminAccessPolicy.canPreviewPayroll("MANAGER"));
        assertFalse(AdminAccessPolicy.canRunPayroll("MANAGER"));
        assertTrue(AdminAccessPolicy.canViewRevenue("MANAGER"));
        assertFalse(AdminAccessPolicy.canSubmitOpenRevenue("MANAGER"));
        assertFalse(AdminAccessPolicy.canInputRevenue("MANAGER"));
        assertFalse(AdminAccessPolicy.canViewLaborCost("MANAGER"));
        assertFalse(AdminAccessPolicy.canManageRevenue("MANAGER"));
        assertFalse(AdminAccessPolicy.canCreateOrEditUsers("MANAGER"));
        assertFalse(AdminAccessPolicy.canManagePayPolicies("MANAGER"));
        assertFalse(AdminAccessPolicy.canSwitchAllBranches("MANAGER"));

        // ADMIN (IT/Ops) does not manage revenue, payroll, or approve HR requests
        assertFalse(AdminAccessPolicy.canViewRevenue("ADMIN"));
        assertFalse(AdminAccessPolicy.canManageRevenue("ADMIN"));
        assertFalse(AdminAccessPolicy.canSubmitOpenRevenue("ADMIN"));
        assertFalse(AdminAccessPolicy.canApproveLockedRevenueEdit("ADMIN"));
        assertFalse(AdminAccessPolicy.canPreviewPayroll("ADMIN"));
        assertFalse(AdminAccessPolicy.canRunPayroll("ADMIN"));
        assertFalse(AdminAccessPolicy.canApproveRequests("ADMIN"));

        // Revenue & Labor Cost & Input RBAC (OWNER views + Labor Cost % only; ACCOUNTANT inputs + revenue-only)
        assertTrue(AdminAccessPolicy.canViewRevenue("OWNER"));
        assertTrue(AdminAccessPolicy.canViewRevenue("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canViewRevenue("MANAGER"));
        assertTrue(AdminAccessPolicy.canManageRevenue("OWNER"));
        assertTrue(AdminAccessPolicy.canManageRevenue("ACCOUNTANT"));
        assertFalse(AdminAccessPolicy.canInputRevenue("OWNER"));
        assertFalse(AdminAccessPolicy.canSubmitOpenRevenue("OWNER"));
        assertTrue(AdminAccessPolicy.canInputRevenue("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canSubmitOpenRevenue("ACCOUNTANT"));
        assertFalse(AdminAccessPolicy.canSubmitOpenRevenue("MANAGER"));
        assertTrue(AdminAccessPolicy.canViewLaborCost("OWNER"));
        assertFalse(AdminAccessPolicy.canViewLaborCost("ADMIN"));
        assertFalse(AdminAccessPolicy.canViewLaborCost("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canAccessRevenueForOrg("ACCOUNTANT", "CAFE"));
        assertFalse(AdminAccessPolicy.canAccessRevenueForOrg("ACCOUNTANT", "OFFICE"));
        assertTrue(AdminAccessPolicy.canViewWorkHours("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canViewWorkHours("OWNER"));
        assertFalse(AdminAccessPolicy.canViewWorkHours("EMPLOYEE"));
        assertTrue(AdminAccessPolicy.canApproveLockedRevenueEdit("OWNER"));
        assertFalse(AdminAccessPolicy.canApproveLockedRevenueEdit("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canRunPayroll("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canManagePayPolicies("ACCOUNTANT"));
        assertTrue(AdminAccessPolicy.canReviewManualAdjustments("ACCOUNTANT"));
        assertFalse(AdminAccessPolicy.canViewLivePresence("ACCOUNTANT"));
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

    @Test
    public void workHoursChartAggregatorComputesBranchesDaysAndWeeks() {
        AdminPlatformApi.BranchWorkHoursDto b1 = new AdminPlatformApi.BranchWorkHoursDto();
        b1.branchId = "b-1";
        b1.branchName = "Chi nhánh Quận 1";
        b1.workedMinutes = 600;
        b1.regularMinutes = 540;
        b1.otMinutes = 60;
        b1.completedShifts = 2;
        b1.staffCount = 3;

        AdminPlatformApi.BranchWorkHoursDto b2 = new AdminPlatformApi.BranchWorkHoursDto();
        b2.branchId = "b-3";
        b2.branchName = "Chi nhánh Quận 3";
        b2.workedMinutes = 300;
        b2.regularMinutes = 300;
        b2.otMinutes = 0;
        b2.completedShifts = 1;
        b2.staffCount = 2;

        List<WorkHoursChartAggregator.Bucket> branchBars =
                WorkHoursChartAggregator.fromBranches(Arrays.asList(b1, b2));
        assertEquals(3, branchBars.size());
        assertEquals("Tổng\nchuỗi", branchBars.get(0).label);
        assertEquals(900, branchBars.get(0).totalMinutes);
        assertEquals(840, branchBars.get(0).regularMinutes);
        assertEquals(60, branchBars.get(0).otMinutes);
        assertEquals("CN Quận 1", branchBars.get(1).label);
        assertEquals("CN Quận 3", branchBars.get(2).label);

        AdminPlatformApi.DailyWorkHoursPointDto d1 = new AdminPlatformApi.DailyWorkHoursPointDto();
        d1.date = "2026-12-14";
        d1.workedMinutes = 480;
        d1.regularMinutes = 450;
        d1.otMinutes = 30;
        d1.shiftCount = 1;

        AdminPlatformApi.DailyWorkHoursPointDto d2 = new AdminPlatformApi.DailyWorkHoursPointDto();
        d2.date = "2026-12-15";
        d2.workedMinutes = 360;
        d2.regularMinutes = 360;
        d2.otMinutes = 0;
        d2.shiftCount = 1;

        List<WorkHoursChartAggregator.Bucket> dayBars =
                WorkHoursChartAggregator.aggregateByTime(
                        Arrays.asList(d1, d2), WorkHoursChartAggregator.Granularity.DAY);
        assertEquals(2, dayBars.size());
        assertEquals("14/12", dayBars.get(0).label);
        assertEquals(480, dayBars.get(0).totalMinutes);

        // 2026-12-14 (Mon) and 2026-12-15 (Tue) merge into one ISO week bucket
        List<WorkHoursChartAggregator.Bucket> weekBars =
                WorkHoursChartAggregator.aggregateByTime(
                        Arrays.asList(d1, d2), WorkHoursChartAggregator.Granularity.WEEK);
        assertEquals(1, weekBars.size());
        assertEquals(840, weekBars.get(0).totalMinutes);
        assertEquals(30, weekBars.get(0).otMinutes);

        assertEquals("8h", WorkHoursChartAggregator.formatHoursCompact(480));
        assertEquals("4.5h", WorkHoursChartAggregator.formatHoursCompact(270));
        assertEquals("0h", WorkHoursChartAggregator.formatHoursCompact(0));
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
