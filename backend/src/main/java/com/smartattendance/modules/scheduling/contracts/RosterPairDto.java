package com.smartattendance.modules.scheduling.contracts;

import java.time.Instant;
import java.util.UUID;

public record RosterPairDto(
        UUID userId,
        UUID shiftId,
        UUID branchId,
        Instant startsAt,
        Instant endsAt,
        boolean cancelled
) {}
