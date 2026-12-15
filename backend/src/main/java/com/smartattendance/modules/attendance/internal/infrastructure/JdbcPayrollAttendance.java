package com.smartattendance.modules.attendance.internal.infrastructure;

import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
@Profile("!dev-stub")
public class JdbcPayrollAttendance implements AttendancePayrollPort {
    // Attendance 4.10. Only a documented exception submitted strictly after the normal
    // window is non-blocking. A client-supplied late reason alone cannot change the deadline.
    private static final String BLOCKING = """
            c.status='PENDING' AND NOT coalesce(
                c.created_at > c.notification_visible_at + interval '48 hours'
                AND c.late_submission_reason ~ '[^[:space:]]', false)
            """;
    private final NamedParameterJdbcOperations db;
    private final JdbcAttendanceLedger ledger;

    public JdbcPayrollAttendance(NamedParameterJdbcTemplate db) {
        this.db = db;
        this.ledger = new JdbcAttendanceLedger(db.getJdbcTemplate());
    }
    public void lock(UUID tenant, UUID user) {
        ledger.lock(tenant,user);
    }
    public Map<UUID,Session> sessions(UUID tenant, Set<UUID> shifts) {
        if (shifts.isEmpty()) return Map.of();
        var params = Map.of("t",tenant,"ids",shifts);
        Map<UUID,List<Interval>> intervals = new HashMap<>();
        db.query("""
            WITH events AS (
                SELECT s.id, e.event_type, e.client_timestamp AS a,
                  lead(e.client_timestamp,1,s.check_out_at) OVER
                  (PARTITION BY s.id ORDER BY e.client_timestamp,e.server_received_at,e.id) AS b
                FROM attendance_sessions s JOIN attendance_events e ON e.tenant_id=s.tenant_id AND e.session_id=s.id
                WHERE s.tenant_id=:t AND s.work_shift_id IN (:ids)
                AND e.event_type IN ('BREAK_START','BREAK_END','TEMP_OUT','TEMP_IN','CHECK_OUT'))
            SELECT id,event_type,a,b FROM events WHERE event_type='BREAK_START' AND b>a
            UNION ALL SELECT id,'FIXED',fixed_break_start_at,fixed_break_end_at FROM attendance_sessions
              WHERE tenant_id=:t AND work_shift_id IN (:ids) AND fixed_break_end_at>fixed_break_start_at
            UNION ALL SELECT s.id,'VERIFIED_EXCLUSION',v.started_at,v.ended_at FROM attendance_verified_intervals v
              JOIN attendance_sessions s ON s.id=v.session_id AND s.tenant_id=v.tenant_id
              WHERE s.tenant_id=:t AND s.work_shift_id IN (:ids) AND NOT v.forwarded
            ORDER BY 1,3,4,2
            """,params,rs -> {
                intervals.computeIfAbsent(rs.getObject(1,UUID.class),k -> new ArrayList<>())
                        .add(new Interval(rs.getTimestamp(3).toInstant(),rs.getTimestamp(4).toInstant(),rs.getString(2)));
            });
        Map<UUID,Session> result = new HashMap<>();
        db.query("""
            SELECT s.*, EXISTS(SELECT 1 FROM attendance_corrections c WHERE c.tenant_id=s.tenant_id
              AND c.user_id=s.user_id AND c.work_shift_id=s.work_shift_id AND /*blocking*/) AS pending
            FROM attendance_sessions s WHERE s.tenant_id=:t AND s.work_shift_id IN (:ids)
            """.replace("/*blocking*/",BLOCKING),params,rs -> {
                var id = rs.getObject("id",UUID.class);
                var end = rs.getTimestamp("check_out_at");
                var session = new Session(rs.getObject("user_id",UUID.class),rs.getObject("branch_id",UUID.class),id,
                    rs.getTimestamp("check_in_at").toInstant(),end==null?null:end.toInstant(),rs.getString("status"),
                    rs.getLong("version"),rs.getInt("late_minutes"),rs.getBoolean("pending"),intervals.getOrDefault(id,List.of()));
                if (result.put(rs.getObject("work_shift_id",UUID.class),session)!=null) throw new IllegalStateException();
            });
        // A request to supply both missing marks may exist before a session has ever been created.
        db.query("""
            SELECT DISTINCT work_shift_id,user_id,branch_id FROM attendance_corrections c
            WHERE tenant_id=:t AND work_shift_id IN (:ids) AND session_id IS NULL AND /*blocking*/
            """.replace("/*blocking*/",BLOCKING),params,rs -> {
                UUID shift=rs.getObject(1,UUID.class);
                UUID user=rs.getObject(2,UUID.class);
                var current=result.get(shift);
                if (current!=null && !current.user().equals(user)) throw new IllegalStateException();
                if (current==null) result.put(shift,new Session(user,rs.getObject(3,UUID.class),null,
                        null,null,null,0,0,true,List.of()));
            });
        return result;
    }
}
