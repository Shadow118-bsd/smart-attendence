package com.smartattendance.modules.attendance.internal.infrastructure;

import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.CorrectionsLedger;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.Kind;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections.Request;
import com.smartattendance.modules.attendance.internal.domain.AttendanceFailure;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

final class JdbcCorrectionsLedger implements CorrectionsLedger {
    private final JdbcTemplate jdbc;

    JdbcCorrectionsLedger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Entry> byRequest(UUID tenant, UUID user, UUID requestId) {
        return jdbc.query("""
                SELECT * FROM attendance_corrections WHERE tenant_id = ? AND user_id = ? AND request_id = ?
                """, JdbcCorrectionsLedger::map, tenant, user, requestId).stream().findFirst();
    }

    @Override
    public Optional<Entry> forDecision(UUID tenant, UUID correctionId) {
        return jdbc.query("""
                SELECT * FROM attendance_corrections WHERE tenant_id = ? AND id = ? AND work_shift_id IS NOT NULL
                FOR UPDATE
                """, JdbcCorrectionsLedger::map, tenant, correctionId).stream().findFirst();
    }

    @Override
    public void create(UUID requestId, Entry entry) {
        Request request = entry.request();
        jdbc.update("""
                INSERT INTO attendance_corrections (id, tenant_id, user_id, session_id, work_shift_id, branch_id,
                    requested_check_in, requested_check_out, reason, reason_kind, evidence_id, status, request_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?)
                """, entry.id(), entry.tenant(), entry.user(), request.sessionId(), request.workShiftId(), entry.branch(),
                timestamp(request.requestedCheckIn()), timestamp(request.requestedCheckOut()), request.reason(),
                request.kind().name(), request.evidenceId(), requestId);
    }

    @Override
    public void decide(UUID tenant, UUID correctionId, long version, String status) {
        int rows = jdbc.update("""
                UPDATE attendance_corrections SET status = ?, version = version + 1
                WHERE tenant_id = ? AND id = ? AND version = ? AND status = 'PENDING'
                """, status, tenant, correctionId, version);
        if (rows != 1) {
            throw new AttendanceFailure(AttendanceFailure.Code.CORRECTION_VERSION_CONFLICT);
        }
    }

    private static Entry map(ResultSet rs, int row) throws SQLException {
        Request request = new Request(rs.getObject("work_shift_id", UUID.class), rs.getObject("session_id", UUID.class),
                instant(rs, "requested_check_in"), instant(rs, "requested_check_out"), rs.getString("reason"),
                Kind.valueOf(rs.getString("reason_kind")), rs.getObject("evidence_id", UUID.class));
        return new Entry(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getObject("branch_id", UUID.class),
                request, rs.getString("status"), rs.getLong("version"));
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(ResultSet rs, String field) throws SQLException {
        Timestamp value = rs.getTimestamp(field);
        return value == null ? null : value.toInstant();
    }
}
