package com.smartattendance.modules.scheduling.contracts;

import java.time.Instant;
import java.util.UUID;

/**
 * Snapshot of a scheduled shift and its policy fields for attendance evaluation (M3 AttendanceContextPort).
 */
public record AttendanceShiftSnapshotDto(
        UUID id,
        UUID branchId,
        Instant startsAt,
        Instant endsAt,
        String breakPolicy,
        Instant fixedBreakStartsAt,
        Instant fixedBreakEndsAt,
        boolean heartbeatEnabled,
        boolean cancelled,
        int heartbeatIntervalMinutes,
        Integer lateGraceMinutes,
        Integer earlyLeaveGraceMinutes,
        Integer maxBreakMinutes,
        Integer maxTempOutMinutes,
        Integer requiredWorkMinutes
) {}
