package com.smartattendance.modules.attendance.contracts;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceQueryPort {
    Optional<SessionSummary> activeSession(UUID tenantId, UUID userId);

    record SessionSummary(UUID sessionId, UUID clientSessionId, UUID workShiftId, UUID branchId,
                          String status, String breakPolicy, Instant checkInAt) {}
}
