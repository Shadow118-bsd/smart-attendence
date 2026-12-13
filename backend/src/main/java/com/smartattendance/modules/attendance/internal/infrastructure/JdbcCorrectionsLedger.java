package com.smartattendance.modules.attendance.internal.infrastructure;

import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.CorrectionsLedger;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.Kind;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.Request;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.RecordedTimes;
import com.smartattendance.modules.attendance.internal.domain.AttendanceFailure;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.Arrays;
import java.util.UUID;

final class JdbcCorrectionsLedger implements CorrectionsLedger {
    private final JdbcTemplate jdbc;
    private static final String SELECT_ENTRY = """
            SELECT c.*, ARRAY(SELECT e.evidence_id FROM attendance_correction_evidence e
                WHERE e.tenant_id = c.tenant_id AND e.correction_id = c.id
                AND e.evidence_id IS DISTINCT FROM c.evidence_id) AS additional_ids
            FROM attendance_corrections c
            """;

    JdbcCorrectionsLedger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Entry> byRequest(UUID tenant, UUID user, UUID requestId) {
        return jdbc.query(SELECT_ENTRY + """
                WHERE tenant_id = ? AND user_id = ? AND request_id = ?
                """, JdbcCorrectionsLedger::map, tenant, user, requestId).stream().findFirst();
    }

    @Override
    public Optional<Entry> forDecision(UUID tenant, UUID correctionId) {
        return jdbc.query(SELECT_ENTRY + """
                WHERE tenant_id = ? AND id = ? AND work_shift_id IS NOT NULL
                FOR UPDATE
                """, JdbcCorrectionsLedger::map, tenant, correctionId).stream().findFirst();
    }

    @Override
    public Optional<Instant> noticeTime(UUID tenant, UUID user, UUID shift) {
        return jdbc.query("SELECT first_visible_at FROM attendance_correction_notices WHERE tenant_id=? AND user_id=? AND work_shift_id=?",
                (rs,row) -> instant(rs,"first_visible_at"),tenant,user,shift).stream().findFirst();
    }

    @Override
    public void saveNotice(UUID tenant, UUID user, UUID shift, Instant visibleAt) {
        jdbc.update("""
                INSERT INTO attendance_correction_notices(tenant_id,user_id,work_shift_id,first_visible_at)
                VALUES (?,?,?,?) ON CONFLICT DO NOTHING
                """,tenant,user,shift,timestamp(visibleAt));
    }

    @Override
    public Optional<Entry> details(UUID tenant, UUID correctionId) {
        return jdbc.query(SELECT_ENTRY + " WHERE tenant_id=? AND id=? AND work_shift_id IS NOT NULL",
                JdbcCorrectionsLedger::map,tenant,correctionId).stream().findFirst();
    }

    @Override
    public Optional<RecordedTimes> recordedTimes(UUID tenant, UUID user, UUID shift) {
        return jdbc.query("SELECT check_in_at,check_out_at FROM attendance_sessions WHERE tenant_id=? AND user_id=? AND work_shift_id=?",
                (rs,row) -> new RecordedTimes(instant(rs,"check_in_at"),instant(rs,"check_out_at")),
                tenant,user,shift).stream().findFirst();
    }

    @Override
    public void create(UUID requestId, Entry entry, Instant visibleAt) {
        Request request = entry.request();
        jdbc.update("""
                INSERT INTO attendance_corrections (id, tenant_id, user_id, session_id, work_shift_id, branch_id,
                    requested_check_in, requested_check_out, reason, reason_kind, evidence_id, status, request_id,
                    notification_visible_at, late_submission_reason, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?)
                """, entry.id(), entry.tenant(), entry.user(), request.sessionId(), request.workShiftId(), entry.branch(),
                timestamp(request.requestedCheckIn()), timestamp(request.requestedCheckOut()), request.reason(),
                request.kind().name(), request.evidenceId(), requestId, timestamp(visibleAt), request.lateSubmissionReason(),
                timestamp(entry.submittedAt()));
        for (UUID evidence : request.additionalEvidenceIds()) {
            jdbc.update("INSERT INTO attendance_correction_evidence (tenant_id, correction_id, evidence_id) VALUES (?,?,?)",
                    entry.tenant(), entry.id(), evidence);
        }
    }

    @Override
    public void decide(UUID tenant, UUID correctionId, long version, String status, String reason) {
        int rows = jdbc.update("""
                UPDATE attendance_corrections SET status = ?, decision_reason = ?, version = version + 1
                WHERE tenant_id = ? AND id = ? AND version = ? AND status = 'PENDING'
                """, status, reason, tenant, correctionId, version);
        if (rows != 1) {
            throw new AttendanceFailure(AttendanceFailure.Code.CORRECTION_VERSION_CONFLICT);
        }
    }

    @Override
    public void supplement(UUID tenant, UUID correctionId, long version, boolean requested, Instant start, Instant end) {
        int rows = jdbc.update("""
                UPDATE attendance_corrections SET supplement_requested=?,supplied_check_in=coalesce(?,supplied_check_in),
                    supplied_check_out=coalesce(?,supplied_check_out),version=version+1
                WHERE tenant_id=? AND id=? AND version=? AND status='PENDING' AND supplement_requested<>?
                """, requested, timestamp(start), timestamp(end), tenant, correctionId, version, requested);
        if (rows != 1) throw new AttendanceFailure(AttendanceFailure.Code.CORRECTION_VERSION_CONFLICT);
    }

    private static Entry map(ResultSet rs, int row) throws SQLException {
        Request request = new Request(rs.getObject("work_shift_id", UUID.class), rs.getObject("session_id", UUID.class),
                instant(rs, "requested_check_in"), instant(rs, "requested_check_out"), rs.getString("reason"),
                Kind.valueOf(rs.getString("reason_kind")), rs.getObject("evidence_id", UUID.class),
                Arrays.asList((UUID[]) rs.getArray("additional_ids").getArray()), rs.getString("late_submission_reason"));
        return new Entry(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getObject("branch_id", UUID.class),
                request, rs.getString("status"), rs.getLong("version"), rs.getBoolean("supplement_requested"),
                instant(rs,"supplied_check_in"),instant(rs,"supplied_check_out"),instant(rs,"notification_visible_at"),
                instant(rs,"created_at"),rs.getString("decision_reason"));
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(ResultSet rs, String field) throws SQLException {
        Timestamp value = rs.getTimestamp(field);
        return value == null ? null : value.toInstant();
    }
}
