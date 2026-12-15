package com.smartattendance.modules.cafe_revenue.internal.application.port;

import com.smartattendance.modules.cafe_revenue.internal.domain.RevenueModels.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CafeRevenueStorePort {

    BranchDailyRevenue saveRevenue(BranchDailyRevenue revenue);
    Optional<BranchDailyRevenue> findRevenueById(UUID tenantId, UUID revenueId);
    Optional<BranchDailyRevenue> findRevenueByBranchAndDate(UUID tenantId, UUID branchId, LocalDate date);
    List<BranchDailyRevenue> findRevenuesInRange(UUID tenantId, UUID branchId, LocalDate from, LocalDate to);
    List<BranchDailyRevenue> findOpenRevenues(UUID tenantId);
    BranchDailyRevenue updateOpenRevenue(
            UUID tenantId, UUID revenueId, BigDecimal totalRevenue, int orderCount, String note, Instant now
    );
    BranchDailyRevenue lockRevenue(UUID tenantId, UUID revenueId, UUID lockedBy, long expectedVersion, Instant now);
    BranchDailyRevenue applyApprovedLockedAdjustment(
            UUID tenantId, UUID revenueId, BigDecimal newRevenue, int newOrderCount, String note, Instant now
    );
    BranchDailyRevenue markOverdueAlerts(UUID tenantId, UUID revenueId, boolean alert3dSent, boolean alert7dSent, Instant now);

    RevenueChangeLog appendChangeLog(RevenueChangeLog log);
    List<RevenueChangeLog> findChangeLogsByRevenue(UUID tenantId, UUID revenueId);

    RevenueEditRequest saveEditRequest(RevenueEditRequest request);
    Optional<RevenueEditRequest> findEditRequestById(UUID tenantId, UUID requestId);
    List<RevenueEditRequest> findEditRequests(UUID tenantId, String status);
    RevenueEditRequest decideEditRequest(
            UUID tenantId, UUID requestId, String nextStatus, UUID decidedBy,
            String decisionNote, long expectedVersion, Instant now
    );
}
