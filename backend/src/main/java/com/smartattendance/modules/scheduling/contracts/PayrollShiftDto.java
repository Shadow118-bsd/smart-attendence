package com.smartattendance.modules.scheduling.contracts;

import java.time.Instant;
import java.util.UUID;

/**
 * Snapshot of a scheduled shift and its template attributes for M3 PayrollContextPort.
 */
public record PayrollShiftDto(
        UUID id,
        UUID branchId,
        Instant startsAt,
        Instant endsAt,
        String shiftPattern,
        String breakPolicy,
        Instant fixedBreakStartsAt,
        Instant fixedBreakEndsAt,
        Integer requiredWorkMinutes,
        boolean cancelled,
        long version
) {}
