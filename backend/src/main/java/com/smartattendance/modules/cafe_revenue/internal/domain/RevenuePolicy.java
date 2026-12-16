package com.smartattendance.modules.cafe_revenue.internal.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Set;

/**
 * Pure Java domain policies for Cafe Chain Daily Revenue, Lock Immutability,
 * Overdue Unlock Alerts (3d -> Accountant, 7d -> Owner), and Labor Cost % evaluation.
 */
public final class RevenuePolicy {

    public static final long OVERDUE_ACCOUNTANT_DAYS = 3L;
    public static final long OVERDUE_OWNER_DAYS = 7L;
    private static final BigDecimal OPTIMAL_LABOR_THRESHOLD = new BigDecimal("25.0");
    private static final BigDecimal WARNING_LABOR_THRESHOLD = new BigDecimal("35.0");
    private static final Set<String> REVENUE_VIEWERS = Set.of("ACCOUNTANT", "OWNER", "MANAGER");
    private static final Set<String> REVENUE_MANAGERS = Set.of("ACCOUNTANT", "OWNER");
    private static final Set<String> REVENUE_INPUTTERS = Set.of("ACCOUNTANT");
    private static final Set<String> OPEN_REVENUE_SUBMITTERS = Set.of("ACCOUNTANT", "MANAGER");
    private static final Set<String> OWNER_APPROVERS = Set.of("OWNER");

    private RevenuePolicy() {}

    public static boolean canViewRevenue(String role) {
        return role != null && REVENUE_VIEWERS.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * Chỉ Kế toán được quyền nhập, cập nhật doanh thu đang mở, chốt khóa và gửi yêu cầu sửa sau khóa.
     * Chủ hệ thống (OWNER/ADMIN) chỉ xem biểu đồ/chi tiết doanh thu và phê duyệt yêu cầu điều chỉnh.
     */
    public static boolean canInputRevenue(String role) {
        return role != null && REVENUE_INPUTTERS.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean canManageRevenue(String role) {
        return role != null && REVENUE_MANAGERS.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean canSubmitOpenRevenue(String role) {
        return role != null && OPEN_REVENUE_SUBMITTERS.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean canViewLaborCost(String role) {
        return role != null && OWNER_APPROVERS.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean canApproveLockedEdit(String role) {
        return role != null && OWNER_APPROVERS.contains(role.trim().toUpperCase(Locale.ROOT));
    }

    public static boolean isLocked(String status) {
        return "LOCKED".equalsIgnoreCase(status);
    }

    public static long daysOpenSince(LocalDate revenueDate, LocalDate today) {
        if (revenueDate == null || today == null) return 0L;
        return Math.max(0L, ChronoUnit.DAYS.between(revenueDate, today));
    }

    /**
     * Classifies an OPEN revenue entry for overdue alert escalation:
     * - >= 7 days open: OWNER_AND_ACCOUNTANT
     * - >= 3 days open: ACCOUNTANT_ONLY
     * - < 3 days open: NONE
     */
    public static String overdueAlertTier(String status, LocalDate revenueDate, LocalDate today) {
        if (isLocked(status)) return "NONE";
        long ageDays = daysOpenSince(revenueDate, today);
        if (ageDays >= OVERDUE_OWNER_DAYS) return "OWNER_AND_ACCOUNTANT";
        if (ageDays >= OVERDUE_ACCOUNTANT_DAYS) return "ACCOUNTANT_ONLY";
        return "NONE";
    }

    /**
     * Labor Cost % = (totalPayrollCost / totalRevenue) * 100, rounded to 1 decimal place.
     * Returns null when revenue is zero or negative so UI can show "Chưa có doanh thu".
     */
    public static BigDecimal calculateLaborCostPercent(BigDecimal totalPayrollCost, BigDecimal totalRevenue) {
        if (totalRevenue == null || totalRevenue.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        BigDecimal payroll = totalPayrollCost == null ? BigDecimal.ZERO : totalPayrollCost;
        return payroll
                .multiply(BigDecimal.valueOf(100))
                .divide(totalRevenue, 1, RoundingMode.HALF_UP);
    }

    public static String classifyLaborCostStatus(BigDecimal laborCostPercent) {
        if (laborCostPercent == null) return "NO_REVENUE";
        if (laborCostPercent.compareTo(OPTIMAL_LABOR_THRESHOLD) <= 0) return "OPTIMAL";
        if (laborCostPercent.compareTo(WARNING_LABOR_THRESHOLD) <= 0) return "WARNING";
        return "HIGH";
    }
}
