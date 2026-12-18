package com.smartattendance.modules.attendance.internal.infrastructure;

import com.smartattendance.modules.attendance.internal.application.AttendanceLedger;
import com.smartattendance.modules.attendance.contracts.AttendanceContextPort.Policy;
import com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.*;
import java.util.Set;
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
    public List<Presence> presence(UUID tenant, UUID branch, List<RosterPair> roster, Instant asOf) {
        UUID[] users = roster.stream().map(RosterPair::userId).toArray(UUID[]::new);
        UUID[] shifts = roster.stream().map(RosterPair::shiftId).toArray(UUID[]::new);
        return jdbc.query("""
                SELECT p.user_id,p.shift_id,s.id,s.status,s.fixed_break_start_at,s.fixed_break_end_at,
                    h.last_heartbeat,coalesce(a.id, ga.id) AS alert_id,c.decision_id,p.ordinality,
                    ga.started_at AS alert_started_at, ga.last_outside_at AS alert_last_outside_at,
                    ga.ended_at AS alert_ended_at, (vi.decision_id IS NOT NULL) AS alert_verified,
                    s.status='TEMPORARILY_AWAY' AND ?>=o.left_at + make_interval(mins=>s.max_temp_out_minutes) AS overdue,
                    s.heartbeat_enabled AND s.status IN ('PRESENT','OUT_OF_BOUNDS','ON_BREAK')
                    AND NOT (s.status = 'ON_BREAK' AND s.break_policy = 'FLEXIBLE_DURATION')
                    AND NOT coalesce(? BETWEEN s.fixed_break_start_at AND s.fixed_break_end_at - interval '1 microsecond',false)
                    AND ? >= greatest(coalesce(h.last_heartbeat,s.check_in_at),
                        CASE WHEN s.fixed_break_end_at <= ? THEN s.fixed_break_end_at END, r.resumed)
                        + make_interval(mins => 2 * s.heartbeat_interval_minutes) AS signal_lost
                FROM unnest(?::uuid[],?::uuid[]) WITH ORDINALITY AS p(user_id,shift_id,ordinality)
                LEFT JOIN attendance_sessions s ON s.tenant_id = ? AND s.branch_id = ?
                    AND s.user_id = p.user_id AND s.work_shift_id = p.shift_id
                LEFT JOIN attendance_absence_confirmations c ON c.user_id=p.user_id AND c.work_shift_id=p.shift_id
                    AND c.tenant_id=? AND c.branch_id=?
                LEFT JOIN LATERAL (SELECT max(client_timestamp) AS left_at FROM attendance_events
                    WHERE tenant_id=s.tenant_id AND session_id=s.id AND event_type='TEMP_OUT') o ON true
                LEFT JOIN LATERAL (SELECT max(client_timestamp) AS last_heartbeat FROM attendance_events
                    WHERE session_id = s.id AND tenant_id = s.tenant_id AND event_type = 'HEARTBEAT') h ON true
                LEFT JOIN LATERAL (SELECT max(client_timestamp) AS resumed FROM attendance_events
                    WHERE session_id = s.id AND tenant_id = s.tenant_id AND event_type IN ('BREAK_END','TEMP_IN')) r ON true
                LEFT JOIN attendance_geofence_alerts a ON a.tenant_id = s.tenant_id AND a.session_id = s.id
                    AND a.ended_at IS NULL AND a.signal_count >= 2
                    AND s.status IN ('PRESENT','OUT_OF_BOUNDS')
                    AND (s.fixed_break_start_at IS NULL OR a.last_outside_at >= s.fixed_break_start_at OR ? < s.fixed_break_start_at)
                LEFT JOIN LATERAL (
                    SELECT g.id, g.started_at, g.last_outside_at, g.ended_at
                    FROM attendance_geofence_alerts g
                    WHERE g.tenant_id = s.tenant_id AND g.session_id = s.id AND g.signal_count >= 2
                    ORDER BY g.started_at DESC LIMIT 1
                ) ga ON true
                LEFT JOIN attendance_verified_intervals vi ON vi.tenant_id = s.tenant_id AND vi.alert_id = ga.id
                """, (rs, row) -> {
                    String status = rs.getString("status");
                    RosterPair pair = roster.get(rs.getInt("ordinality")-1);
                    if (status == null && pair.eligible() && pair.startsAt()!=null && !asOf.isBefore(pair.startsAt())) {
                        status = "NO_CHECK_IN";
                        if (pair.endsAt()!=null && asOf.isAfter(pair.endsAt().plus(java.time.Duration.ofHours(24)))) {
                            status = rs.getObject("decision_id")==null ? "ABSENCE_REVIEW" : "ABSENT";
                        }
                    }
                    Instant start = instant(rs, "fixed_break_start_at");
                    Instant end = instant(rs, "fixed_break_end_at");
                    if (start != null && Set.of("PRESENT","OUT_OF_BOUNDS","ON_BREAK").contains(status)) {
                        if (!asOf.isBefore(start) && asOf.isBefore(end)) status = "ON_BREAK";
                        else if ("ON_BREAK".equals(status)) status = "PRESENT";
                    }
                    return new Presence(uuid(rs,"user_id"), uuid(rs,"shift_id"), uuid(rs,"id"), status,
                            instant(rs,"last_heartbeat"), rs.getBoolean("signal_lost"), uuid(rs,"alert_id"),
                            rs.getBoolean("overdue"), instant(rs,"alert_started_at"),
                            instant(rs,"alert_last_outside_at"), instant(rs,"alert_ended_at"),
                            rs.getBoolean("alert_verified"));
                }, timestamp(asOf),timestamp(asOf), timestamp(asOf), timestamp(asOf), users, shifts, tenant, branch,tenant,branch,
                timestamp(asOf));
    }

    @Override
    public List<Violation> violations(UUID tenant, UUID user, Instant asOf) {
        return jdbc.query("""
                WITH mine AS (SELECT * FROM attendance_sessions WHERE tenant_id=? AND user_id=?),
                timeline AS (
                    SELECT e.*,lead(client_timestamp) OVER events AS next_at,lead(event_type) OVER events AS next_type
                    FROM attendance_events e JOIN mine s ON s.id=e.session_id WHERE e.tenant_id=s.tenant_id
                    AND e.event_type IN ('BREAK_START','BREAK_END','TEMP_OUT','TEMP_IN','CHECK_OUT')
                    WINDOW events AS (PARTITION BY session_id ORDER BY client_timestamp,server_received_at,e.id)
                ), totals AS (
                    SELECT e.session_id,sum(extract(epoch FROM (coalesce(e.next_at,s.check_out_at,
                        least(s.auto_closed_at,?::timestamptz))-e.client_timestamp)))/60 AS break_minutes
                    FROM timeline e JOIN mine s ON s.id=e.session_id WHERE e.event_type='BREAK_START' GROUP BY e.session_id
                ), flags AS (
                    SELECT s.id,s.work_shift_id,s.check_in_at,v.code,v.title,v.minutes,NULL::text AS window
                    FROM mine s LEFT JOIN totals t ON t.session_id=s.id
                    CROSS JOIN LATERAL (VALUES
                        ('LATE','Đi muộn',CASE WHEN s.check_in_at > s.scheduled_start_at +
                             make_interval(mins=>s.late_grace_minutes) THEN s.late_minutes END),
                        ('EARLY_LEAVE','Về sớm',CASE WHEN s.check_out_at IS NOT NULL AND
                            (s.required_work_minutes IS NULL AND s.check_out_at < s.scheduled_end_at -
                              make_interval(mins=>s.early_leave_grace_minutes) OR s.worked_minutes < s.required_work_minutes)
                            THEN coalesce(s.required_work_minutes-s.worked_minutes,s.early_leave_minutes) END),
                        ('BREAK_OVERRUN','Nghỉ quá giờ',CASE WHEN s.break_policy='FLEXIBLE_DURATION' AND
                            t.break_minutes>s.max_break_minutes THEN floor(t.break_minutes-s.max_break_minutes)::int END),
                        ('MISSING_CHECKOUT','Thiếu giờ ra',CASE WHEN s.status='PENDING_CORRECTION' THEN 0 END)
                    ) AS v(code,title,minutes) WHERE minutes IS NOT NULL
                    UNION ALL SELECT a.id,s.work_shift_id,s.check_in_at,'OUT_OF_BOUNDS','Vượt vùng',NULL,
                        concat(a.started_at,' – ',a.last_outside_at)
                        FROM mine s JOIN attendance_geofence_alerts a ON s.id=a.session_id AND s.tenant_id=a.tenant_id
                        WHERE a.signal_count>=2
                    UNION ALL SELECT e.event_id,s.work_shift_id,s.check_in_at,'TEMP_OUT_OVERRUN','Ra ngoài quá giờ',
                        floor(extract(epoch FROM (e.next_at-e.client_timestamp))/60)::int-s.max_temp_out_minutes,NULL
                        FROM mine s JOIN timeline e ON s.id=e.session_id WHERE e.event_type='TEMP_OUT' AND e.next_type='TEMP_IN'
                        AND e.next_at>e.client_timestamp+make_interval(mins=>s.max_temp_out_minutes)
                )
                SELECT f.*,greatest(0,ceil(extract(epoch FROM (n.first_visible_at + interval '48 hours' - ?))/3600))
                    AS remaining_hours,n.first_visible_at
                FROM flags f LEFT JOIN attendance_correction_notices n ON n.tenant_id=? AND n.user_id=?
                    AND n.work_shift_id=f.work_shift_id AND f.code='MISSING_CHECKOUT'
                ORDER BY check_in_at DESC,code,id
                """, (rs,row) -> new Violation(rs.getString("id")+"/"+rs.getString("code"),uuid(rs,"work_shift_id"),
                        rs.getString("code"),rs.getString("title"),instant(rs,"check_in_at").toString(),
                        rs.getString("window"),rs.getObject("minutes",Integer.class),
                        rs.getTimestamp("first_visible_at")==null ? null : rs.getInt("remaining_hours")),
                tenant,user,timestamp(asOf),timestamp(asOf),tenant,user);
    }

    @Override
    public boolean shiftHasSession(UUID tenant, UUID user, UUID shift) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM attendance_sessions WHERE tenant_id = ? AND user_id = ? AND work_shift_id = ?)
                """, Boolean.class, tenant, user, shift));
    }

    // Implements: FR-004. Heartbeats must not split a break into multiple intervals.
    @Override
    public SessionTiming timing(UUID tenant, UUID user, UUID sessionId) {
        return jdbc.queryForObject("""
                SELECT s.fixed_break_start_at, s.fixed_break_end_at, s.max_break_minutes,
                       s.max_temp_out_minutes, s.heartbeat_interval_minutes,
                       (SELECT max(client_timestamp) FROM attendance_events
                        WHERE tenant_id=s.tenant_id AND session_id=s.id AND event_type='HEARTBEAT') AS last_beat,
                       t.*
                FROM attendance_sessions s
                CROSS JOIN LATERAL (
                    SELECT coalesce(floor(sum(extract(epoch FROM next_at-client_timestamp))
                               FILTER (WHERE event_type='BREAK_START' AND next_type='BREAK_END')),0) AS elapsed,
                           max(client_timestamp) FILTER (WHERE event_type='BREAK_START' AND next_at IS NULL) AS resting,
                           count(*) FILTER (WHERE event_type='TEMP_OUT') AS trips,
                           max(client_timestamp) FILTER (WHERE event_type='TEMP_OUT' AND next_at IS NULL) AS away
                    FROM (
                        SELECT event_type,client_timestamp,lead(client_timestamp) OVER w AS next_at,
                               lead(event_type) OVER w AS next_type
                        FROM attendance_events WHERE tenant_id=s.tenant_id AND session_id=s.id
                        AND event_type IN ('BREAK_START','BREAK_END','TEMP_OUT','TEMP_IN')
                        WINDOW w AS (ORDER BY client_timestamp,id)
                    ) actions
                ) t WHERE s.tenant_id=? AND s.user_id=? AND s.id=?
                """, (rs, row) -> new SessionTiming(instant(rs,"fixed_break_start_at"),
                instant(rs,"fixed_break_end_at"), rs.getObject("max_break_minutes", Integer.class),
                rs.getLong("elapsed"), instant(rs,"resting"), rs.getObject("max_temp_out_minutes", Integer.class),
                rs.getInt("trips"), instant(rs,"away"), rs.getInt("heartbeat_interval_minutes"),
                instant(rs,"last_beat")), tenant, user, sessionId);
    }

    @Override
    public int countTempOutEvents(UUID tenant, UUID sessionId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM attendance_events
                WHERE tenant_id = ? AND session_id = ? AND event_type = 'TEMP_OUT'
                """, Integer.class, tenant, sessionId);
        return count == null ? 0 : count;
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
    public Optional<GeofenceNotice> updateGeofenceAlert(UUID tenant, UUID session, UUID eventId, Instant capturedAt) {
        Timestamp captured = timestamp(capturedAt);
        // Close the previous episode on return, break, temp-out or checkout, including a scheduled break
        // crossed while offline. Use the historical event state, not the response status after auto-close.
        jdbc.update("""
                UPDATE attendance_geofence_alerts a SET ended_at =
                    CASE WHEN a.last_outside_at < s.fixed_break_start_at AND s.fixed_break_start_at <= ?
                         THEN s.fixed_break_start_at ELSE ? END
                FROM attendance_sessions s, attendance_events e
                WHERE a.session_id = s.id AND a.tenant_id = ? AND a.session_id = ? AND a.ended_at IS NULL
                  AND e.tenant_id = a.tenant_id AND e.event_id = ?
                  AND (e.event_state IS DISTINCT FROM 'OUT_OF_BOUNDS'
                       OR (a.last_outside_at < s.fixed_break_start_at AND s.fixed_break_start_at <= ?))
                """, captured, captured, tenant, session, eventId, captured);
        return jdbc.query("""
                WITH episode AS (
                    INSERT INTO attendance_geofence_alerts(tenant_id,id,session_id,started_at,last_outside_at)
                    SELECT tenant_id,event_id,session_id,client_timestamp,client_timestamp FROM attendance_events
                    WHERE tenant_id = ? AND event_id = ? AND event_type = 'HEARTBEAT' AND event_state = 'OUT_OF_BOUNDS'
                    ON CONFLICT (tenant_id,session_id) WHERE ended_at IS NULL DO UPDATE
                    SET last_outside_at = excluded.last_outside_at, signal_count = attendance_geofence_alerts.signal_count + 1
                    RETURNING id,session_id,signal_count
                )
                SELECT s.branch_id,s.work_shift_id,a.id,a.signal_count FROM episode a
                JOIN attendance_sessions s ON s.id = a.session_id WHERE a.signal_count <= 2
                """, (rs, row) -> new GeofenceNotice(uuid(rs, "branch_id"), uuid(rs, "work_shift_id"),
                        uuid(rs, "id"), rs.getLong("signal_count") == 2), tenant, eventId).stream().findFirst();
    }

    @Override
    public Optional<AttendanceSession> sessionByShift(UUID tenant, UUID user, UUID shift) {
        return jdbc.query("SELECT * FROM attendance_sessions WHERE tenant_id=? AND user_id=? AND work_shift_id=? FOR UPDATE",
                JdbcAttendanceLedger::mapSession, tenant, user, shift).stream().findFirst();
    }

    @Override
    public void applyCorrection(UUID tenant, UUID user, AttendanceSession session, Instant start, Instant end, int worked) {
        jdbc.update("""
                UPDATE attendance_sessions SET check_in_at=?,check_out_at=?,worked_minutes=?,status='CHECKED_OUT',
                  late_minutes=greatest(0,floor(extract(epoch FROM (?::timestamptz-scheduled_start_at))/60)),
                  early_leave_minutes=greatest(0,floor(extract(epoch FROM (scheduled_end_at-?::timestamptz))/60)),
                  version=version+1 WHERE tenant_id=? AND user_id=? AND id=?
                """, timestamp(start),timestamp(end),worked,timestamp(start),timestamp(end),tenant,user,session.id());
    }

    @Override
    public boolean confirmAbsence(UUID tenant, UUID user, UUID shift, UUID branch, UUID approver, UUID decision, Instant now) {
        int inserted = jdbc.update("""
                INSERT INTO attendance_absence_confirmations(tenant_id,user_id,work_shift_id,branch_id,approver_id,
                decision_id,confirmed_at) VALUES (?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
                """,tenant,user,shift,branch,approver,decision,timestamp(now));
        if (inserted == 1) return true;
        Boolean replay = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM attendance_absence_confirmations WHERE tenant_id=? AND user_id=?
                AND work_shift_id=? AND branch_id=? AND approver_id=? AND decision_id=?)
                """,Boolean.class,tenant,user,shift,branch,approver,decision);
        if (!Boolean.TRUE.equals(replay)) throw new AttendanceFailure(IDEMPOTENCY_CONFLICT);
        return false;
    }

    @Override
    public Optional<AlertTarget> confirmedAlert(UUID tenant, UUID alert) {
        return jdbc.query("""
                SELECT s.user_id,s.branch_id,s.id FROM attendance_geofence_alerts a
                JOIN attendance_sessions s ON s.tenant_id = a.tenant_id AND s.id = a.session_id
                WHERE a.tenant_id = ? AND a.id = ? AND a.signal_count >= 2
                """, (rs, row) -> new AlertTarget(uuid(rs,"user_id"),uuid(rs,"branch_id"),uuid(rs,"id")),
                tenant, alert).stream().findFirst();
    }

    @Override
    public boolean recordInterval(UUID tenant, UUID decision, UUID alert, UUID approver, UUID session,
                                  Instant start, Instant end) {
        int inserted = jdbc.update("""
                INSERT INTO attendance_verified_intervals
                (tenant_id,decision_id,alert_id,approver_id,session_id,started_at,ended_at)
                VALUES (?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
                """, tenant, decision, alert, approver, session, timestamp(start), timestamp(end));
        if (inserted == 1) return true;
        Boolean same = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM attendance_verified_intervals
                WHERE tenant_id=? AND decision_id=? AND alert_id=? AND approver_id=? AND started_at=? AND ended_at=?)
                """, Boolean.class, tenant, decision, alert, approver, timestamp(start), timestamp(end));
        if (!Boolean.TRUE.equals(same)) throw new AttendanceFailure(IDEMPOTENCY_CONFLICT);
        return false;
    }

    @Override
    public void markIntervalForwarded(UUID tenant, UUID decision) {
        jdbc.update("UPDATE attendance_verified_intervals SET forwarded=true WHERE tenant_id=? AND decision_id=?",
                tenant,decision);
    }

    @Override
    public void updateWorkedMinutes(UUID tenant, UUID session, int minutes) {
        jdbc.update("UPDATE attendance_sessions SET worked_minutes=?, version=version+1 WHERE tenant_id=? AND id=?",
                minutes, tenant, session);
    }

    @Override
    public int nonWorkMinutes(UUID tenant, AttendanceSession session, Instant checkOut, Instant checkIn) {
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
                    SELECT greatest(started_at, ?) AS started_at, ended_at FROM states
                    WHERE result_status = 'TEMPORARILY_AWAY'
                    OR (result_status = 'ON_BREAK' AND ?::boolean)
                    UNION ALL SELECT started_at, ended_at FROM fixed_break
                    UNION ALL SELECT greatest(started_at, ?), least(ended_at, ?)
                        FROM attendance_verified_intervals WHERE tenant_id=? AND session_id=? AND NOT forwarded
                ), merged AS (
                    SELECT unnest(range_agg(tstzrange(started_at, ended_at))) AS span
                    FROM intervals WHERE started_at < ended_at
                )
                SELECT COALESCE(floor(sum(extract(epoch FROM (upper(span) - lower(span)))) / 60), 0)::integer FROM merged
                """, Integer.class, timestamp(checkOut), tenant, session.id(), timestamp(checkOut),
                timestamp(checkIn), fixedBreak == null ? null : timestamp(fixedBreak.start()), timestamp(checkOut),
                fixedBreak == null ? null : timestamp(fixedBreak.end()), fixedBreak != null, timestamp(checkIn), fixedBreak == null,
                timestamp(checkIn), timestamp(checkOut), tenant, session.id());
        return minutes == null ? 0 : minutes;
    }

    @Override
    public void create(UUID tenant, UUID user, AttendanceSession s, Policy policy) {
        try {
            jdbc.update("""
                    INSERT INTO attendance_sessions (id, tenant_id, user_id, client_session_id, work_shift_id, branch_id,
                       scheduled_start_at, scheduled_end_at, break_policy, status, check_in_at, last_event_at, auto_closed_at,
                       late_minutes, version, fixed_break_start_at, fixed_break_end_at, heartbeat_enabled, status_before_auto_close,
                       heartbeat_interval_minutes, late_grace_minutes, early_leave_grace_minutes, max_break_minutes,
                       max_temp_out_minutes, required_work_minutes)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, s.id(), tenant, user, s.clientSession(), s.shift(), s.branch(), timestamp(s.plannedStart()),
                    timestamp(s.plannedEnd()), s.breakPolicy(), s.status().name(), timestamp(s.checkIn()), timestamp(s.lastEventAt()),
                    timestamp(s.autoClosedAt()), s.lateMinutes(), s.version(),
                    s.fixedBreak() == null ? null : timestamp(s.fixedBreak().start()),
                    s.fixedBreak() == null ? null : timestamp(s.fixedBreak().end()), s.heartbeatEnabled(),
                    s.statusBeforeAutoClose() == null ? null : s.statusBeforeAutoClose().name(),
                    policy.heartbeatIntervalMinutes(), policy.lateGraceMinutes(), policy.earlyLeaveGraceMinutes(),
                    policy.maxBreakMinutes(), policy.maxTempOutMinutes(), policy.requiredWorkMinutes());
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
