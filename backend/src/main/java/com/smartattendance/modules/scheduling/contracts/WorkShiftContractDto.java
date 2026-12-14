package com.smartattendance.modules.scheduling.contracts;

import java.time.Instant;
import java.util.UUID;

public record WorkShiftContractDto(
        UUID id,
        UUID tenantId,
        UUID branchId,
        UUID userId,
        String title,
        Instant scheduledStartAt,
        Instant scheduledEndAt,
        boolean crossesMidnight,
        String breakPolicy,
        boolean heartbeatEnabled,
        String status,
        long version
) {}
