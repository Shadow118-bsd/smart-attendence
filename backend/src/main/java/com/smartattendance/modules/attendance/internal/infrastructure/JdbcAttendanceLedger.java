package com.smartattendance.modules.attendance.internal.infrastructure;

import com.smartattendance.modules.attendance.internal.application.AttendanceLedger;
import com.smartattendance.modules.attendance.internal.domain.AttendanceFailure;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.Event;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.FixedBreak;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.Status;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.smartattendance.modules.attendance.internal.domain.AttendanceFailure.Code.*;

final class JdbcAttendanceLedger implements AttendanceLedger {
    private static final String OPEN = "('PRESENT','ON_BREAK','TEMPORARILY_AWAY','OUT_OF_BOUNDS')";
    private final JdbcTemplate jdbc;

    JdbcAttendanceLedger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void lock(UUID tenant, UUID user) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "attendance/" + tenant + "/" + user);
    }

    @Override
    public Optional<AttendanceSession> active(UUID tenant, UUID user) {
        return jdbc.query("SELECT * FROM attendance_sessions WHERE tenant_id = ? AND user_id = ? AND status IN "
                + OPEN + " ORDER BY check_in_at DESC LIMIT 1", JdbcAttendanceLedger::mapSession, tenant, user).stream().findFirst();
    }

    @Override
    public Optional<AttendanceSession> session(UUID tenant, UUID user, UUID sessionId, UUID clientSessionId) {
        return jdbc.query("""
                SELECT * FROM attendance_sessions WHERE tenant_id = ? AND user_id = ?
                AND (?::uuid IS NULL OR id = ?) AND (?::uuid IS NULL OR client_session_id = ?) FOR UPDATE
                """, JdbcAttendanceLedger::mapSession, tenant, user, sessionId, sessionId,
                clientSessionId, clientSessionId).stream().findFirst();
    }

    @Override
    public boolean shiftHasSession(UUID tenant, UUID user, UUID shift) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM attendance_sessions WHERE tenant_id = ? AND user_id = ? AND work_shift_id = ?)
                """, Boolean.class, tenant, user, shift));
    }

    @Override
    public Optional<Receipt> receipt(UUID tenant, UUID user, UUID eventId) {
        return jdbc.query("""
                SELECT e.event_type, e.device_id, e.request_fingerprint, e.outcome, e.result_status,
                       e.session_id, s.client_session_id, s.break_policy
                FROM attendance_events e
                JOIN attendance_sessions s ON s.tenant_id = e.tenant_id AND s.id = e.session_id
                WHERE e.tenant_id = ? AND s.user_id = ? AND e.event_id = ?
                """, (rs, row) -> new Receipt(uuid(rs, "device_id"), Event.valueOf(rs.getString("event_type")),
                rs.getBytes("request_fingerprint"), new AttendanceResult(uuid(rs, "session_id"),
                uuid(rs, "client_session_id"), rs.getString("result_status"), rs.getString("break_policy"),
                rs.getString("outcome"), false)), tenant, user, eventId).stream().findFirst();
    }

    @Override
    public boolean tryAutoCloseLock(UUID tenant) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(hashtextextended(?, 0))",
                Boolean.class, "attendance/auto-close/" + tenant));
    }

    @Override
    public List<DueSession> dueSessions(UUID tenant, Instant cutoff) {
        // SKIP LOCKED lets multiple replicas divide work without closing a session being checked out.
        return jdbc.query("SELECT * FROM attendance_sessions WHERE tenant_id = ? AND scheduled_end_at <= ? AND status IN "
                        + OPEN + " ORDER BY scheduled_end_at, id LIMIT 50 FOR UPDATE SKIP LOCKED",
                (rs, row) -> new DueSession(uuid(rs, "user_id"), mapSession(rs, row)), tenant, timestamp(cutoff));
    }

    @Override
    public int nonWorkMinutes(UUID tenant, AttendanceSession session, Instant checkOut) {
        FixedBreak fixedBreak = session.fixedBreak();
        Integer minutes = jdbc.queryForObject("""
                WITH states AS (
                    SELECT client_timestamp AS started_at, coalesce(event_state, result_status) AS result_status,
                           lead(client_timestamp, 1, ?::timestamptz)
                               OVER (ORDER BY client_timestamp, server_received_at, id) AS ended_at
                    FROM attendance_events WHERE tenant_id = ? AND session_id = ? AND client_timestamp <= ?
                    AND result_status IS NOT NULL
                ), fixed_break AS (
                    SELECT greatest(?::timestamptz, ?::timestamptz) AS started_at,
                           least(?::timestamptz, ?::timestamptz) AS ended_at
                    WHERE ?::boolean
                ), intervals AS (
                    SELECT started_at, ended_at FROM states
                    WHERE result_status IN ('TEMPORARILY_AWAY', 'OUT_OF_BOUNDS')
                    OR (result_status = 'ON_BREAK' AND ?::boolean)
                    UNION ALL SELECT started_at, ended_at FROM fixed_break
                ), merged AS (
                    SELECT unnest(range_agg(tstzrange(started_at, ended_at))) AS span
                    FROM intervals WHERE started_at < ended_at
                )
                SELECT COALESCE(floor(sum(extract(epoch FROM (upper(span) - lower(span)))) / 60), 0)::integer FROM merged
                """, Integer.class, timestamp(checkOut), tenant, session.id(), timestamp(checkOut),
                timestamp(session.checkIn()), fixedBreak == null ? null : timestamp(fixedBreak.start()), timestamp(checkOut),
                fixedBreak == null ? null : timestamp(fixedBreak.end()), fixedBreak != null, fixedBreak == null);
        return minutes == null ? 0 : minutes;
    }

    @Override
    public void create(UUID tenant, UUID user, AttendanceSession s) {
        try {
            jdbc.update("""
                    INSERT INTO attendance_sessions (id, tenant_id, user_id, client_session_id, work_shift_id, branch_id,
                       scheduled_start_at, scheduled_end_at, break_policy, status, check_in_at, last_event_at, auto_closed_at,
                       late_minutes, version, fixed_break_start_at, fixed_break_end_at, heartbeat_enabled, status_before_auto_close)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, s.id(), tenant, user, s.clientSession(), s.shift(), s.branch(), timestamp(s.plannedStart()),
                    timestamp(s.plannedEnd()), s.breakPolicy(), s.status().name(), timestamp(s.checkIn()), timestamp(s.lastEventAt()),
                    timestamp(s.autoClosedAt()), s.lateMinutes(), s.version(),
                    s.fixedBreak() == null ? null : timestamp(s.fixedBreak().start()),
                    s.fixedBreak() == null ? null : timestamp(s.fixedBreak().end()), s.heartbeatEnabled(),
                    s.statusBeforeAutoClose() == null ? null : s.statusBeforeAutoClose().name());
        } catch (DuplicateKeyException conflict) {
            throw new AttendanceFailure(IDEMPOTENCY_CONFLICT);
        }
    }

    @Override
    public void update(UUID tenant, UUID user, AttendanceSession s) {
        int changed = jdbc.update("""
                UPDATE attendance_sessions SET status = ?, last_event_at = ?, check_out_at = ?, auto_closed_at = ?,
                    worked_minutes = ?, early_leave_minutes = ?, version = ?, status_before_auto_close = ?,
                    scheduled_start_at = ?, scheduled_end_at = ?, break_policy = ?,
                    fixed_break_start_at = ?, fixed_break_end_at = ?, heartbeat_enabled = ?
                WHERE tenant_id = ? AND user_id = ? AND id = ? AND version = ?
                """, s.status().name(), timestamp(s.lastEventAt()), timestamp(s.checkOut()), timestamp(s.autoClosedAt()),
                s.workedMinutes(), s.earlyLeaveMinutes(), s.version(),
                s.statusBeforeAutoClose() == null ? null : s.statusBeforeAutoClose().name(), timestamp(s.plannedStart()),
                timestamp(s.plannedEnd()), s.breakPolicy(), s.fixedBreak() == null ? null : timestamp(s.fixedBreak().start()),
                s.fixedBreak() == null ? null : timestamp(s.fixedBreak().end()), s.heartbeatEnabled(),
                tenant, user, s.id(), s.version() - 1);
        if (changed != 1) {
            throw new AttendanceFailure(INVALID_SESSION_TRANSITION);
        }
    }

    @Override
    public void storeEvent(UUID tenant, UUID user, UUID device, Event event, UUID eventId, Instant captured,
                           Instant received, byte[] fingerprint, AttendanceResult result, String reason) {
        long seconds = java.time.Duration.between(captured, received).toSeconds();
        int delaySeconds = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, seconds));
        try {
            jdbc.update("""
                    INSERT INTO attendance_events (id, tenant_id, session_id, event_id, event_type,
                        client_timestamp, server_received_at, clock_skew_seconds, evidence_json,
                        device_id, request_fingerprint, result_status, outcome, event_state)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, jsonb_strip_nulls(jsonb_build_object('reason', ?::text)), ?, ?, ?, ?,
                        (SELECT CASE WHEN status = 'PENDING_CORRECTION' THEN status_before_auto_close ELSE status END
                         FROM attendance_sessions WHERE tenant_id = ? AND user_id = ? AND id = ?))
                    """, TimeOrderedUuid.create(received), tenant, result.sessionId(), eventId, event.name(), timestamp(captured),
                    timestamp(received), delaySeconds,
                    event == Event.TEMP_OUT ? reason : null, device, fingerprint, result.status(), result.outcome(),
                    tenant, user, result.sessionId());
        } catch (DuplicateKeyException conflict) {
            throw new AttendanceFailure(IDEMPOTENCY_CONFLICT);
        }
    }

    private static AttendanceSession mapSession(ResultSet rs, int row) throws SQLException {
        Instant lastEventAt = instant(rs, "last_event_at");
        Instant checkIn = instant(rs, "check_in_at");
        Instant breakStart = instant(rs, "fixed_break_start_at");
        String priorStatus = rs.getString("status_before_auto_close");
        return new AttendanceSession(uuid(rs, "id"), uuid(rs, "client_session_id"), uuid(rs, "work_shift_id"),
                uuid(rs, "branch_id"), instant(rs, "scheduled_start_at"), instant(rs, "scheduled_end_at"),
                rs.getString("break_policy"), breakStart == null ? null : new FixedBreak(breakStart, instant(rs, "fixed_break_end_at")),
                rs.getBoolean("heartbeat_enabled"), Status.valueOf(rs.getString("status")), checkIn,
                instant(rs, "check_out_at"), lastEventAt == null ? checkIn : lastEventAt, instant(rs, "auto_closed_at"),
                priorStatus == null ? null : Status.valueOf(priorStatus), rs.getInt("worked_minutes"),
                rs.getInt("early_leave_minutes"), rs.getInt("late_minutes"),
                rs.getLong("version"));
    }

    private static UUID uuid(ResultSet rs, String field) throws SQLException {
        return rs.getObject(field, UUID.class);
    }

    private static Instant instant(ResultSet rs, String field) throws SQLException {
        Timestamp value = rs.getTimestamp(field);
        return value == null ? null : value.toInstant();
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
