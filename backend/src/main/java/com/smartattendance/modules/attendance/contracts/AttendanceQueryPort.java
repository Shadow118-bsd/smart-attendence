package com.smartattendance.modules.attendance.contracts;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceQueryPort {
    Optional<SessionSummary> activeSession(UUID tenantId, UUID userId);

    /** The caller supplies roster pairs already authorized for this branch. */
    List<Presence> presence(UUID tenant, UUID branch, List<RosterPair> roster, Instant asOf);
    /** Snapshot from the roster owner. eligible excludes cancelled, leave and valid swaps. */
    record RosterPair(UUID userId, UUID shiftId, Instant startsAt, Instant endsAt, boolean eligible) {
        public RosterPair(UUID userId, UUID shiftId) { this(userId, shiftId, null, null, false); }
    }
    record Presence(UUID userId, UUID shiftId, UUID sessionId, String sessionStatus,
                    Instant lastHeartbeatAt, boolean signalLost, UUID confirmedGeofenceAlert,
                    boolean returnOverdue, Instant alertStartedAt, Instant alertLastOutsideAt,
                    Instant alertEndedAt, boolean alertVerified) {
        public Presence(UUID userId, UUID shiftId, UUID sessionId, String sessionStatus,
                        Instant lastHeartbeatAt, boolean signalLost, UUID confirmedGeofenceAlert,
                        boolean returnOverdue) {
            this(userId, shiftId, sessionId, sessionStatus, lastHeartbeatAt, signalLost,
                    confirmedGeofenceAlert, returnOverdue, null, null, null, false);
        }
    }

    record SessionSummary(UUID sessionId, UUID clientSessionId, UUID workShiftId, UUID branchId,
                          String status, String breakPolicy, Instant checkInAt,
                          boolean heartbeatEnabled, Integer maxTempOutCount, SessionTiming timing) {}

    record SessionTiming(Instant fixedBreakStartAt, Instant fixedBreakEndAt, Integer maxBreakMinutes,
                         long completedBreakSeconds, Instant breakStartedAt, Integer maxTempOutMinutes,
                         int tempOutCount, Instant tempOutStartedAt, int heartbeatIntervalMinutes,
                         Instant lastHeartbeatAt) {}
}
