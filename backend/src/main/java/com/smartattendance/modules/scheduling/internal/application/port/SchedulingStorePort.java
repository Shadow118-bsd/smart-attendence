package com.smartattendance.modules.scheduling.internal.application.port;

import com.smartattendance.modules.scheduling.internal.domain.SchedulingModels.*;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface SchedulingStorePort {

    ShiftTemplate saveTemplate(ShiftTemplate template);
    Optional<ShiftTemplate> findTemplateById(UUID tenantId, UUID templateId);
    List<ShiftTemplate> findTemplatesByTenant(UUID tenantId);
    Map<UUID, ShiftTemplate> findTemplatesByIds(UUID tenantId, Collection<UUID> templateIds);

    WorkShift saveWorkShift(WorkShift shift);
    Optional<WorkShift> findWorkShiftById(UUID tenantId, UUID shiftId);
    List<WorkShift> findUserShiftsInRange(UUID tenantId, UUID userId, Instant from, Instant to);
    List<WorkShift> findBranchShiftsInRange(UUID tenantId, UUID branchId, Instant from, Instant to);
    WorkShift reassignWorkShift(UUID tenantId, UUID shiftId, UUID newUserId, long expectedVersion);
    List<WorkShift> cancelWorkShiftOrSplitGroup(UUID tenantId, UUID shiftId);

    ShiftSwap saveShiftSwap(ShiftSwap swap);
    Optional<ShiftSwap> findShiftSwapById(UUID tenantId, UUID swapId);
    void updateShiftSwapStatus(UUID tenantId, UUID swapId, String nextStatus);
}
