package com.smartattendance.modules.attendance.internal.application;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort.Policy;
import com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.Presence;
import com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.SessionTiming;
import com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.RosterPair;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.Event;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttendanceLedger {
    void lock(UUID tenant, UUID user);
    Optional<AttendanceSession> active(UUID tenant, UUID user);
    List<Presence> presence(UUID tenant, UUID branch, List<RosterPair> roster, Instant asOf);
    List<Violation> violations(UUID tenant, UUID user, Instant asOf);
    record Violation(String id, UUID workShiftId, String code, String title, String shiftDateLabel,
                     String awayWindow, Integer awayMinutes, Integer remainingHoursToAppeal) {}
    Optional<AttendanceSession> session(UUID tenant, UUID user, UUID sessionId, UUID clientSessionId);
    boolean shiftHasSession(UUID tenant, UUID user, UUID shift);
    int countTempOutEvents(UUID tenant, UUID sessionId);
    SessionTiming timing(UUID tenant, UUID user, UUID sessionId);
    Optional<Receipt> receipt(UUID tenant, UUID user, UUID eventId);
    boolean tryAutoCloseLock(UUID tenant);
    List<DueSession> dueSessions(UUID tenant, Instant cutoff);

    /** Time already recorded as breaks or authorized temp-out, plus any interval still open. */
    default int nonWorkMinutes(UUID tenant, AttendanceSession session, Instant checkOut) {
        return nonWorkMinutes(tenant, session, checkOut, session.regularStart(session.checkIn()));
    }
    int nonWorkMinutes(UUID tenant, AttendanceSession session, Instant checkOut, Instant checkIn);
    Optional<GeofenceNotice> updateGeofenceAlert(UUID tenant, UUID session, UUID eventId, Instant capturedAt);
    record GeofenceNotice(UUID branch, UUID shift, UUID alertId, boolean confirmed) {}
    record AlertTarget(UUID user, UUID branch, UUID session) {}
    Optional<AlertTarget> confirmedAlert(UUID tenant, UUID alert);
    boolean recordInterval(UUID tenant, UUID decision, UUID alert, UUID approver, UUID session, Instant start, Instant end);
    void updateWorkedMinutes(UUID tenant, UUID session, int minutes);
    void markIntervalForwarded(UUID tenant, UUID decision);
    boolean confirmAbsence(UUID tenant, UUID user, UUID shift, UUID branch, UUID approver, UUID decision, Instant now);
    Optional<AttendanceSession> sessionByShift(UUID tenant, UUID user, UUID shift);
    void applyCorrection(UUID tenant, UUID user, AttendanceSession session, Instant start, Instant end, int worked);

    void create(UUID tenant, UUID user, AttendanceSession session,
                Policy policy);
    void update(UUID tenant, UUID user, AttendanceSession session);
    void storeEvent(UUID tenant, UUID user, UUID device, Event event, UUID eventId, Instant captured,
                    Instant received, byte[] fingerprint, AttendanceResult result, String reason);

    record Receipt(UUID device, Event event, byte[] fingerprint, AttendanceResult result) {
        public Receipt { fingerprint=fingerprint==null?null:fingerprint.clone(); }
        @Override public byte[] fingerprint() { return fingerprint==null?null:fingerprint.clone(); }
    }
    record DueSession(UUID user, AttendanceSession session) {}

    record AttendanceResult(UUID sessionId, UUID clientSessionId, String status, String breakPolicy,
                            String outcome, boolean idempotentReplay) {
        public AttendanceResult replay() {
            return new AttendanceResult(sessionId, clientSessionId, status, breakPolicy, outcome, true);
        }
    }
}
