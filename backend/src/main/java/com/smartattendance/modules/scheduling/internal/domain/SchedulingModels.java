package com.smartattendance.modules.scheduling.internal.domain;

import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Pure Java domain models for scheduling (0% Spring / JPA dependencies).
 */
public final class SchedulingModels {

    private SchedulingModels() {}

    public record ShiftTemplate(
            UUID id,
            UUID tenantId,
            UUID branchId,
            String branchType,
            String name,
            String shiftPattern,
            int minRestMinutesBetweenShifts,
            LocalTime startTime,
            LocalTime endTime,
            boolean crossesMidnight,
            String breakPolicy,
            LocalTime breakStartTime,
            LocalTime breakEndTime,
            Integer maxBreakMinutes,
            boolean heartbeatEnabled,
            int heartbeatIntervalMinutes,
            Integer lateGraceMinutes,
            Integer earlyLeaveGraceMinutes,
            Integer maxTempOutMinutes,
            Integer requiredWorkMinutes,
            Instant createdAt
    ) {}

    public record WorkShift(
            UUID id,
            UUID tenantId,
            UUID branchId,
            UUID userId,
            UUID shiftTemplateId,
            Instant scheduledStartAt,
            Instant scheduledEndAt,
            String status,
            long version,
            Instant createdAt,
            UUID splitGroupId,
            String assignedPosition
    ) {
        public WorkShift(
                UUID id, UUID tenantId, UUID branchId, UUID userId, UUID shiftTemplateId,
                Instant scheduledStartAt, Instant scheduledEndAt, String status, long version, Instant createdAt
        ) {
            this(id, tenantId, branchId, userId, shiftTemplateId, scheduledStartAt, scheduledEndAt, status, version, createdAt, null, null);
        }

        public WorkShift(
                UUID id, UUID tenantId, UUID branchId, UUID userId, UUID shiftTemplateId,
                Instant scheduledStartAt, Instant scheduledEndAt, String status, long version, Instant createdAt,
                UUID splitGroupId
        ) {
            this(id, tenantId, branchId, userId, shiftTemplateId, scheduledStartAt, scheduledEndAt, status, version, createdAt, splitGroupId, null);
        }
    }

    public record ShiftSwap(
            UUID id,
            UUID tenantId,
            UUID workShiftId,
            UUID requesterId,
            UUID targetUserId,
            String reason,
            String status,
            long version,
            Instant createdAt
    ) {}
}
