package com.smartattendance.modules.cafe_revenue.internal.infrastructure;

import com.smartattendance.modules.cafe_revenue.internal.application.port.CafeRevenueStorePort;
import com.smartattendance.modules.cafe_revenue.internal.domain.RevenueModels.*;
import com.smartattendance.shared.error.AppException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Component
@Profile("!dev-stub")
class CafeRevenuePersistenceAdapter implements CafeRevenueStorePort {

    private final BranchDailyRevenueJpaRepository revenueRepo;
    private final RevenueChangeLogJpaRepository changeLogRepo;
    private final RevenueEditRequestJpaRepository editRequestRepo;

    CafeRevenuePersistenceAdapter(
            BranchDailyRevenueJpaRepository revenueRepo,
            RevenueChangeLogJpaRepository changeLogRepo,
            RevenueEditRequestJpaRepository editRequestRepo
    ) {
        this.revenueRepo = revenueRepo;
        this.changeLogRepo = changeLogRepo;
        this.editRequestRepo = editRequestRepo;
    }

    @Override
    public BranchDailyRevenue saveRevenue(BranchDailyRevenue r) {
        BranchDailyRevenueJpaEntity saved = revenueRepo.saveAndFlush(new BranchDailyRevenueJpaEntity(
                r.id(), r.tenantId(), r.branchId(), r.revenueDate(),
                r.totalRevenue(), r.orderCount(), r.status(),
                r.alert3dSent(), r.alert7dSent(), r.note(),
                r.recordedBy(), r.lockedBy(), r.lockedAt(), r.createdAt(), r.updatedAt()
        ));
        return toDomain(saved);
    }

    @Override
    public Optional<BranchDailyRevenue> findRevenueById(UUID tenantId, UUID revenueId) {
        return revenueRepo.findByTenantIdAndId(tenantId, revenueId).map(this::toDomain);
    }

    @Override
    public Optional<BranchDailyRevenue> findRevenueByBranchAndDate(UUID tenantId, UUID branchId, LocalDate date) {
        return revenueRepo.findByTenantIdAndBranchIdAndRevenueDate(tenantId, branchId, date).map(this::toDomain);
    }

    @Override
    public List<BranchDailyRevenue> findRevenuesInRange(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        List<BranchDailyRevenueJpaEntity> rows = branchId != null
                ? revenueRepo.findByTenantIdAndBranchIdAndRevenueDateBetweenOrderByRevenueDateDesc(tenantId, branchId, from, to)
                : revenueRepo.findByTenantIdAndRevenueDateBetweenOrderByRevenueDateDesc(tenantId, from, to);
        return rows.stream().map(this::toDomain).toList();
    }

    @Override
    public List<BranchDailyRevenue> findOpenRevenues(UUID tenantId) {
        return revenueRepo.findByTenantIdAndStatusOrderByRevenueDateAsc(tenantId, "OPEN")
                .stream().map(this::toDomain).toList();
    }

    @Override
    public BranchDailyRevenue updateOpenRevenue(
            UUID tenantId, UUID revenueId, BigDecimal totalRevenue, int orderCount, String note, Instant now
    ) {
        BranchDailyRevenueJpaEntity entity = revenueRepo.findByTenantIdAndId(tenantId, revenueId)
                .orElseThrow(() -> AppException.notFound("REVENUE_NOT_FOUND", "Không tìm thấy bản ghi doanh thu."));
        entity.updateValues(totalRevenue, orderCount, note, now);
        return toDomain(revenueRepo.saveAndFlush(entity));
    }

    @Override
    public BranchDailyRevenue lockRevenue(UUID tenantId, UUID revenueId, UUID lockedBy, long expectedVersion, Instant now) {
        BranchDailyRevenueJpaEntity entity = revenueRepo.findByTenantIdAndId(tenantId, revenueId)
                .orElseThrow(() -> AppException.notFound("REVENUE_NOT_FOUND", "Không tìm thấy bản ghi doanh thu."));
        if (entity.getVersion() != expectedVersion) {
            throw AppException.conflict("VERSION_CONFLICT", "Bản ghi doanh thu vừa được cập nhật bởi người khác. Vui lòng tải lại.");
        }
        entity.lock(lockedBy, now);
        return toDomain(revenueRepo.saveAndFlush(entity));
    }

    @Override
    public BranchDailyRevenue applyApprovedLockedAdjustment(
            UUID tenantId, UUID revenueId, BigDecimal newRevenue, int newOrderCount, String note, Instant now
    ) {
        BranchDailyRevenueJpaEntity entity = revenueRepo.findByTenantIdAndId(tenantId, revenueId)
                .orElseThrow(() -> AppException.notFound("REVENUE_NOT_FOUND", "Không tìm thấy bản ghi doanh thu."));
        entity.updateValues(newRevenue, newOrderCount, note, now);
        return toDomain(revenueRepo.saveAndFlush(entity));
    }

    @Override
    public BranchDailyRevenue markOverdueAlerts(UUID tenantId, UUID revenueId, boolean alert3dSent, boolean alert7dSent, Instant now) {
        BranchDailyRevenueJpaEntity entity = revenueRepo.findByTenantIdAndId(tenantId, revenueId)
                .orElseThrow(() -> AppException.notFound("REVENUE_NOT_FOUND", "Không tìm thấy bản ghi doanh thu."));
        entity.markAlerts(alert3dSent, alert7dSent, now);
        return toDomain(revenueRepo.saveAndFlush(entity));
    }

    @Override
    public RevenueChangeLog appendChangeLog(RevenueChangeLog log) {
        RevenueChangeLogJpaEntity saved = changeLogRepo.saveAndFlush(new RevenueChangeLogJpaEntity(
                log.id(), log.tenantId(), log.revenueId(), log.action(),
                log.oldValue(), log.newValue(), log.reason(),
                log.actorId(), log.approvedBy(), log.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    public List<RevenueChangeLog> findChangeLogsByRevenue(UUID tenantId, UUID revenueId) {
        return changeLogRepo.findByTenantIdAndRevenueIdOrderByCreatedAtDesc(tenantId, revenueId)
                .stream().map(this::toDomain).toList();
    }

    @Override
    public RevenueEditRequest saveEditRequest(RevenueEditRequest r) {
        RevenueEditRequestJpaEntity saved = editRequestRepo.saveAndFlush(new RevenueEditRequestJpaEntity(
                r.id(), r.tenantId(), r.revenueId(), r.branchId(), r.requestedBy(),
                r.proposedRevenue(), r.proposedOrderCount(), r.reason(), r.status(), r.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    public Optional<RevenueEditRequest> findEditRequestById(UUID tenantId, UUID requestId) {
        return editRequestRepo.findByTenantIdAndId(tenantId, requestId).map(this::toDomain);
    }

    @Override
    public List<RevenueEditRequest> findEditRequests(UUID tenantId, String status) {
        List<RevenueEditRequestJpaEntity> rows = (status != null && !status.isBlank())
                ? editRequestRepo.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, status.trim().toUpperCase(Locale.ROOT))
                : editRequestRepo.findByTenantIdOrderByCreatedAtDesc(tenantId);
        return rows.stream().map(this::toDomain).toList();
    }

    @Override
    public RevenueEditRequest decideEditRequest(
            UUID tenantId, UUID requestId, String nextStatus, UUID decidedBy,
            String decisionNote, long expectedVersion, Instant now
    ) {
        RevenueEditRequestJpaEntity entity = editRequestRepo.findByTenantIdAndId(tenantId, requestId)
                .orElseThrow(() -> AppException.notFound("EDIT_REQUEST_NOT_FOUND", "Không tìm thấy yêu cầu điều chỉnh doanh thu."));
        if (entity.getVersion() != expectedVersion) {
            throw AppException.conflict("VERSION_CONFLICT", "Yêu cầu điều chỉnh vừa được xử lý. Vui lòng tải lại.");
        }
        entity.decide(nextStatus, decidedBy, decisionNote, now);
        return toDomain(editRequestRepo.saveAndFlush(entity));
    }

    private BranchDailyRevenue toDomain(BranchDailyRevenueJpaEntity e) {
        return new BranchDailyRevenue(
                e.getId(), e.getTenantId(), e.getBranchId(), e.getRevenueDate(),
                e.getTotalRevenue(), e.getOrderCount(), e.getStatus(),
                e.isAlert3dSent(), e.isAlert7dSent(), e.getNote(),
                e.getRecordedBy(), e.getLockedBy(), e.getLockedAt(),
                e.getCreatedAt(), e.getUpdatedAt(), e.getVersion()
        );
    }

    private RevenueChangeLog toDomain(RevenueChangeLogJpaEntity e) {
        return new RevenueChangeLog(
                e.getId(), e.getTenantId(), e.getRevenueId(), e.getAction(),
                e.getOldValue(), e.getNewValue(), e.getReason(),
                e.getActorId(), e.getApprovedBy(), e.getCreatedAt()
        );
    }

    private RevenueEditRequest toDomain(RevenueEditRequestJpaEntity e) {
        return new RevenueEditRequest(
                e.getId(), e.getTenantId(), e.getRevenueId(), e.getBranchId(), e.getRequestedBy(),
                e.getProposedRevenue(), e.getProposedOrderCount(), e.getReason(), e.getStatus(),
                e.getDecidedBy(), e.getDecisionNote(), e.getDecidedAt(), e.getVersion(), e.getCreatedAt()
        );
    }
}
