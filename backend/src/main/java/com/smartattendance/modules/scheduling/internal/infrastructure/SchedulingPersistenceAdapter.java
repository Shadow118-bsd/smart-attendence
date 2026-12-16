package com.smartattendance.modules.scheduling.internal.infrastructure;

import com.smartattendance.modules.scheduling.internal.application.port.SchedulingStorePort;
import com.smartattendance.modules.scheduling.internal.domain.SchedulingModels.*;
import com.smartattendance.shared.error.AppException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
@Profile("!dev-stub")
class SchedulingPersistenceAdapter implements SchedulingStorePort {

    private final ShiftTemplateJpaRepository templateRepo;
    private final WorkShiftJpaRepository workShiftRepo;
    private final ShiftSwapJpaRepository shiftSwapRepo;

    SchedulingPersistenceAdapter(
            ShiftTemplateJpaRepository templateRepo,
            WorkShiftJpaRepository workShiftRepo,
            ShiftSwapJpaRepository shiftSwapRepo
    ) {
        this.templateRepo = templateRepo;
        this.workShiftRepo = workShiftRepo;
        this.shiftSwapRepo = shiftSwapRepo;
    }

    @Override
    public ShiftTemplate saveTemplate(ShiftTemplate t) {
        ShiftTemplateJpaEntity saved = templateRepo.save(new ShiftTemplateJpaEntity(
                t.id(), t.tenantId(), t.branchId(), t.branchType(), t.name(),
                t.shiftPattern(), t.minRestMinutesBetweenShifts(),
                t.startTime(), t.endTime(), t.crossesMidnight(), t.breakPolicy(),
                t.breakStartTime(), t.breakEndTime(), t.maxBreakMinutes(),
                t.heartbeatEnabled(), t.heartbeatIntervalMinutes(),
                t.lateGraceMinutes(), t.earlyLeaveGraceMinutes(),
                t.maxTempOutMinutes(), t.requiredWorkMinutes(), t.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    public Optional<ShiftTemplate> findTemplateById(UUID tenantId, UUID templateId) {
        return templateRepo.findByTenantIdAndId(tenantId, templateId).map(this::toDomain);
    }

    @Override
    public List<ShiftTemplate> findTemplatesByTenant(UUID tenantId) {
        return templateRepo.findByTenantIdOrderByCreatedAtAsc(tenantId).stream()
                .map(this::toDomain).toList();
    }

    @Override
    public Map<UUID, ShiftTemplate> findTemplatesByIds(UUID tenantId, Collection<UUID> templateIds) {
        if (templateIds == null || templateIds.isEmpty()) return Map.of();
        return templateRepo.findByTenantIdAndIdIn(tenantId, templateIds).stream()
                .map(this::toDomain)
                .collect(Collectors.toMap(ShiftTemplate::id, t -> t, (a, b) -> a));
    }

    @Override
    public WorkShift saveWorkShift(WorkShift s) {
        WorkShiftJpaEntity saved = workShiftRepo.save(new WorkShiftJpaEntity(
                s.id(), s.tenantId(), s.branchId(), s.userId(), s.shiftTemplateId(),
                s.splitGroupId(), s.assignedPosition(), s.scheduledStartAt(), s.scheduledEndAt(), s.status(), s.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    public Optional<WorkShift> findWorkShiftById(UUID tenantId, UUID shiftId) {
        return workShiftRepo.findByTenantIdAndId(tenantId, shiftId).map(this::toDomain);
    }

    @Override
    public List<WorkShift> findUserShiftsInRange(UUID tenantId, UUID userId, Instant from, Instant to) {
        return workShiftRepo.findUserShiftsOverlappingWindow(tenantId, userId, from, to).stream()
                .map(this::toDomain).toList();
    }

    @Override
    public List<WorkShift> findBranchShiftsInRange(UUID tenantId, UUID branchId, Instant from, Instant to) {
        return workShiftRepo.findBranchShiftsOverlappingWindow(tenantId, branchId, from, to).stream()
                .map(this::toDomain).toList();
    }

    @Override
    public WorkShift reassignWorkShift(UUID tenantId, UUID shiftId, UUID newUserId, long expectedVersion) {
        WorkShiftJpaEntity entity = workShiftRepo.findByTenantIdAndId(tenantId, shiftId)
                .orElseThrow(() -> AppException.notFound("SHIFT_NOT_FOUND", "Không tìm thấy ca làm việc."));
        if (entity.getVersion() != expectedVersion) {
            throw AppException.conflict("VERSION_CONFLICT", "Ca làm việc vừa được người khác cập nhật. Vui lòng tải lại.");
        }
        entity.setUserId(newUserId);
        return toDomain(workShiftRepo.saveAndFlush(entity));
    }

    @Override
    public List<WorkShift> cancelWorkShiftOrSplitGroup(UUID tenantId, UUID shiftId) {
        WorkShiftJpaEntity target = workShiftRepo.findByTenantIdAndId(tenantId, shiftId)
                .orElseThrow(() -> AppException.notFound("SHIFT_NOT_FOUND", "Không tìm thấy ca làm việc."));
        List<WorkShiftJpaEntity> toCancel = target.getSplitGroupId() != null
                ? workShiftRepo.findByTenantIdAndSplitGroupId(tenantId, target.getSplitGroupId())
                : List.of(target);
        for (WorkShiftJpaEntity e : toCancel) {
            e.setStatus("CANCELLED");
            workShiftRepo.save(e);
        }
        return toCancel.stream().map(this::toDomain).toList();
    }

    @Override
    public ShiftSwap saveShiftSwap(ShiftSwap swap) {
        ShiftSwapJpaEntity saved = shiftSwapRepo.save(new ShiftSwapJpaEntity(
                swap.id(), swap.tenantId(), swap.workShiftId(), swap.requesterId(),
                swap.targetUserId(), swap.reason(), swap.status(), swap.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    public Optional<ShiftSwap> findShiftSwapById(UUID tenantId, UUID swapId) {
        return shiftSwapRepo.findByTenantIdAndId(tenantId, swapId).map(this::toDomain);
    }

    @Override
    public void updateShiftSwapStatus(UUID tenantId, UUID swapId, String nextStatus) {
        shiftSwapRepo.findByTenantIdAndId(tenantId, swapId).ifPresent(entity -> {
            entity.setStatus(nextStatus);
            shiftSwapRepo.save(entity);
        });
    }

    private ShiftTemplate toDomain(ShiftTemplateJpaEntity e) {
        return new ShiftTemplate(
                e.getId(), e.getTenantId(), e.getBranchId(), e.getBranchType(), e.getName(),
                e.getShiftPattern(), e.getMinRestMinutesBetweenShifts(),
                e.getStartTime(), e.getEndTime(), e.isCrossesMidnight(), e.getBreakPolicy(),
                e.getBreakStartTime(), e.getBreakEndTime(), e.getMaxBreakMinutes(),
                e.isHeartbeatEnabled(), e.getHeartbeatIntervalMinutes(),
                e.getLateGraceMinutes(), e.getEarlyLeaveGraceMinutes(),
                e.getMaxTempOutMinutes(), e.getRequiredWorkMinutes(), e.getCreatedAt()
        );
    }

    private WorkShift toDomain(WorkShiftJpaEntity e) {
        return new WorkShift(
                e.getId(), e.getTenantId(), e.getBranchId(), e.getUserId(), e.getShiftTemplateId(),
                e.getScheduledStartAt(), e.getScheduledEndAt(), e.getStatus(), e.getVersion(), e.getCreatedAt(),
                e.getSplitGroupId(), e.getAssignedPosition()
        );
    }

    private ShiftSwap toDomain(ShiftSwapJpaEntity e) {
        return new ShiftSwap(
                e.getId(), e.getTenantId(), e.getWorkShiftId(), e.getRequesterId(),
                e.getTargetUserId(), e.getReason(), e.getStatus(), e.getVersion(), e.getCreatedAt()
        );
    }
}
