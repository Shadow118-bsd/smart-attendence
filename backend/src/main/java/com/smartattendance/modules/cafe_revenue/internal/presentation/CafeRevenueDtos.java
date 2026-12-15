package com.smartattendance.modules.cafe_revenue.internal.presentation;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class CafeRevenueDtos {

    private CafeRevenueDtos() {}

    public record UpsertRevenueRequest(
            @NotNull UUID branchId,
            @NotNull LocalDate revenueDate,
            @NotNull @DecimalMin("0") BigDecimal totalRevenue,
            @Min(0) int orderCount,
            @Size(max = 500) String note
    ) {}

    public record LockRevenueRequest(
            long expectedVersion
    ) {}

    public record CreateRevenueEditRequest(
            @NotNull @DecimalMin("0") BigDecimal proposedRevenue,
            @Min(0) int proposedOrderCount,
            @NotBlank @Size(max = 1000) String reason
    ) {}

    public record DecideRevenueEditRequest(
            @NotBlank String decision,
            long expectedVersion,
            @Size(max = 500) String decisionNote
    ) {}

    public record DailyRevenueDto(
            String id,
            String branchId,
            String branchName,
            String revenueDate,
            BigDecimal totalRevenue,
            int orderCount,
            String status,
            long daysOpen,
            String overdueTier,
            boolean alert3dSent,
            boolean alert7dSent,
            String note,
            String recordedByName,
            String lockedByName,
            String lockedAt,
            long version
    ) {}

    public record RevenueChangeLogDto(
            String id,
            String revenueId,
            String action,
            BigDecimal oldValue,
            BigDecimal newValue,
            String reason,
            String actorName,
            String approvedByName,
            String createdAt
    ) {}

    public record RevenueEditRequestDto(
            String id,
            String revenueId,
            String branchId,
            String branchName,
            String revenueDate,
            BigDecimal currentRevenue,
            BigDecimal proposedRevenue,
            int proposedOrderCount,
            String reason,
            String status,
            String requestedByName,
            String decidedByName,
            String decisionNote,
            String decidedAt,
            long version,
            String createdAt
    ) {}

    public record OverdueRevenueAlertDto(
            String revenueId,
            String branchId,
            String branchName,
            String revenueDate,
            BigDecimal totalRevenue,
            long daysOpen,
            String alertTier,
            String message
    ) {}

    public record DailySeriesPointDto(
            String date,
            BigDecimal totalRevenue,
            BigDecimal lockedRevenue,
            BigDecimal openRevenue,
            int orderCount
    ) {}

    public record BranchStaffMemberDto(
            String id,
            String employeeCode,
            String fullName,
            String jobTitle,
            String displayNameWithTitle,
            String role,
            String employmentType,
            BigDecimal hourlyRate,
            boolean branchLocked
    ) {}

    public record BranchRevenueBreakdownDto(
            String branchId,
            String branchName,
            String address,
            String branchType,
            String closingTime,
            int geofenceRadiusMeters,
            int approvedWifiCount,
            BigDecimal totalRevenue,
            BigDecimal lockedRevenue,
            BigDecimal openRevenue,
            int orderCount,
            BigDecimal payrollCost,
            BigDecimal laborCostPercent,
            String laborCostStatus,
            int staffCount,
            List<BranchStaffMemberDto> staff
    ) {}

    public record RevenueSummaryDto(
            String fromDate,
            String toDate,
            BigDecimal totalRevenue,
            BigDecimal lockedRevenue,
            BigDecimal openRevenue,
            int totalOrders,
            int lockedCount,
            int openCount,
            BigDecimal totalPayrollCost,
            BigDecimal laborCostPercent,
            String laborCostStatus,
            List<OverdueRevenueAlertDto> overdueAlerts,
            List<DailySeriesPointDto> dailySeries,
            List<BranchRevenueBreakdownDto> branches,
            List<DailyRevenueDto> revenues
    ) {}

    public record OverdueCheckResultDto(
            int alertsTriggered,
            List<OverdueRevenueAlertDto> overdueEntries
    ) {}
}
