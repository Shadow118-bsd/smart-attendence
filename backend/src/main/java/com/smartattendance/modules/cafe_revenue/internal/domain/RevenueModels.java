package com.smartattendance.modules.cafe_revenue.internal.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Pure Java domain models for cafe_revenue (0% Spring / JPA dependencies).
 */
public final class RevenueModels {

    private RevenueModels() {}

    public record BranchDailyRevenue(
            UUID id,
            UUID tenantId,
            UUID branchId,
            LocalDate revenueDate,
            BigDecimal totalRevenue,
            int orderCount,
            String status,
            boolean alert3dSent,
            boolean alert7dSent,
            String note,
            UUID recordedBy,
            UUID lockedBy,
            Instant lockedAt,
            Instant createdAt,
            Instant updatedAt,
            long version
    ) {}

    public record RevenueChangeLog(
            UUID id,
            UUID tenantId,
            UUID revenueId,
            String action,
            BigDecimal oldValue,
            BigDecimal newValue,
            String reason,
            UUID actorId,
            UUID approvedBy,
            Instant createdAt
    ) {}

    public record RevenueEditRequest(
            UUID id,
            UUID tenantId,
            UUID revenueId,
            UUID branchId,
            UUID requestedBy,
            BigDecimal proposedRevenue,
            int proposedOrderCount,
            String reason,
            String status,
            UUID decidedBy,
            String decisionNote,
            Instant decidedAt,
            long version,
            Instant createdAt
    ) {}
}
