package com.smartattendance.modules.attendance.internal.application;

import com.smartattendance.modules.attendance.internal.domain.AttendanceSession;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.Event;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceLedger {
    void lock(UUID tenant, UUID user);
    Optional<AttendanceSession> active(UUID tenant, UUID user);
    Optional<AttendanceSession> session(UUID tenant, UUID user, UUID sessionId, UUID clientSessionId);
    boolean shiftHasSession(UUID tenant, UUID user, UUID shift);
    Optional<Receipt> receipt(UUID tenant, UUID user, UUID eventId);
    boolean tryAutoCloseLock(UUID tenant);
    List<DueSession> dueSessions(UUID tenant, Instant cutoff);

    /** Time already recorded as breaks or authorized temp-out, plus any interval still open. */
    int nonWorkMinutes(UUID tenant, AttendanceSession session, Instant checkOut);

    void create(UUID tenant, UUID user, AttendanceSession session);
    void update(UUID tenant, UUID user, AttendanceSession session);
    void storeEvent(UUID tenant, UUID user, UUID device, Event event, UUID eventId, Instant captured,
                    Instant received, byte[] fingerprint, AttendanceResult result, String reason);

    record Receipt(UUID device, Event event, byte[] fingerprint, AttendanceResult result) {}
    record DueSession(UUID user, AttendanceSession session) {}

    record AttendanceResult(UUID sessionId, UUID clientSessionId, String status, String breakPolicy,
                            String outcome, boolean idempotentReplay) {
        public AttendanceResult replay() {
            return new AttendanceResult(sessionId, clientSessionId, status, breakPolicy, outcome, true);
        }
    }
}
