package com.smartattendance.modules.attendance.internal.application;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow.Adjustment;
import com.smartattendance.modules.attendance.internal.domain.AttendanceFailure;
import com.smartattendance.modules.biometrics.contracts.BiometricFailure;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.Actor;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.AuditEntry;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.smartattendance.modules.attendance.internal.domain.AttendanceFailure.Code.*;

public class AttendanceCorrections implements AttendanceCorrectionPort {
    private final CorrectionsLedger ledger;
    private final AttendanceLedger sessions;
    private final Optional<BiometricPlatformPort> platform;
    private final Optional<AttendanceContextPort> context;
    private final Optional<AttendanceCorrectionWorkflow> workflow;
    private final Clock clock;

    public AttendanceCorrections(CorrectionsLedger ledger, AttendanceLedger sessions, Optional<BiometricPlatformPort> platform,
                                 Optional<AttendanceContextPort> context, Optional<AttendanceCorrectionWorkflow> workflow, Clock clock) {
        this.ledger = ledger;
        this.sessions = sessions;
        this.platform = platform;
        this.context = context;
        this.workflow = workflow;
        this.clock = clock;
    }

    // FR-005. A rostered shift can be corrected even when no attendance session was received.
    @Transactional
    public Submission submit(Principal principal, UUID device, UUID requestId, Request request) {
        validate(request);
        if (principal == null) {
            throw new BiometricFailure(BiometricFailure.Code.AUTHENTICATION_REQUIRED);
        }
        BiometricPlatformPort identity = platform.orElseThrow(AttendanceCorrections::unavailable);
        Actor actor = identity.authenticatedActor(principal)
                .orElseThrow(() -> new BiometricFailure(BiometricFailure.Code.AUTHENTICATION_REQUIRED));
        UUID tenant = actor.tenantId();
        UUID user = actor.userId();
        if (identity.activeDeviceKey(tenant, user, device).isEmpty()) {
            throw new BiometricFailure(BiometricFailure.Code.DEVICE_MISMATCH);
        }
        sessions.lock(tenant, user);
        CorrectionsLedger.Entry existing = ledger.byRequest(tenant, user, requestId).orElse(null);
        if (existing != null) {
            if (!existing.request().equals(request)) {
                throw new AttendanceFailure(IDEMPOTENCY_CONFLICT);
            }
            return new Submission(existing.id(), "PENDING");
        }
        AttendanceContextPort.Shift shift = context.orElseThrow(AttendanceCorrections::unavailable)
                .assignedShift(tenant, user, request.workShiftId()).filter(item -> !item.cancelled())
                .orElseThrow(() -> new AttendanceFailure(SHIFT_NOT_ASSIGNED));
        if (request.sessionId() != null) {
            boolean belongsToShift = sessions.session(tenant, user, request.sessionId(), null)
                    .filter(session -> shift.id().equals(session.shift())).isPresent();
            if (!belongsToShift) {
                throw new AttendanceFailure(SESSION_NOT_FOUND);
            }
        }
        AttendanceCorrectionWorkflow approvals = workflow.orElseThrow(AttendanceCorrections::unavailable);
        if (request.evidenceId() != null ? !approvals.ownsEvidence(tenant, user, request.evidenceId())
                : !allowsNoPhoto(request.kind(), actor, device, shift.endsAt(), approvals)) {
            throw new AttendanceFailure(CORRECTION_EVIDENCE_REQUIRED);
        }
        UUID id = TimeOrderedUuid.create(clock.instant());
        CorrectionsLedger.Entry entry = new CorrectionsLedger.Entry(id, tenant, user, shift.branchId(), request,
                "PENDING", 0);
        ledger.create(requestId, entry);
        approvals.enqueue(entry.adjustment());
        return new Submission(id, "PENDING");
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void decide(UUID tenant, UUID correction, UUID approver, long expectedVersion, boolean approved) {
        CorrectionsLedger.Entry entry = ledger.forDecision(tenant, correction)
                .orElseThrow(() -> new AttendanceFailure(CORRECTION_NOT_FOUND));
        AttendanceCorrectionWorkflow approvals = workflow.orElseThrow(AttendanceCorrections::unavailable);
        if (approver.equals(entry.user()) || !approvals.mayDecide(tenant, approver, entry.branch())) {
            throw new BiometricFailure(BiometricFailure.Code.FORBIDDEN);
        }
        if (entry.version() != expectedVersion || !"PENDING".equals(entry.status())) {
            throw new AttendanceFailure(CORRECTION_VERSION_CONFLICT);
        }
        String status = approved ? "APPROVED" : "REJECTED";
        ledger.decide(tenant, correction, expectedVersion, status);
        if (approved) {
            approvals.applyApprovedAdjustment(entry.adjustment());
        }
        platform.orElseThrow(AttendanceCorrections::unavailable).appendAudit(tenant, new AuditEntry(approver,
                "ATTENDANCE_CORRECTION_" + status, correction, clock.instant(), "SUCCESS",
                Map.of("workShiftId", entry.request().workShiftId().toString())));
    }

    private boolean allowsNoPhoto(Kind kind, Actor actor, UUID device, Instant shiftEnd, AttendanceCorrectionWorkflow approvals) {
        return switch (kind) {
            case EXPIRED_OFFLINE_SYNC -> clock.instant().isAfter(shiftEnd.plus(Duration.ofHours(24)));
            case LOST_PREVIOUS_DEVICE -> approvals.previousDeviceWasReplaced(actor.tenantId(), actor.userId(), device);
            case OTHER -> false;
        };
    }

    private static void validate(Request request) {
        if (request == null || request.workShiftId() == null || request.kind() == null || request.reason() == null
                || request.reason().isBlank() || request.reason().length() > 500 || request.reason().indexOf(0) >= 0
                || (request.requestedCheckIn() == null && request.requestedCheckOut() == null)
                || !validTime(request.requestedCheckIn()) || !validTime(request.requestedCheckOut())
                || (request.requestedCheckIn() != null && request.requestedCheckOut() != null
                    && !request.requestedCheckOut().isAfter(request.requestedCheckIn()))) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
    }

    private static boolean validTime(Instant time) {
        return time == null || time.getNano() % 1_000_000 == 0
                && !time.isBefore(Instant.EPOCH) && time.isBefore(Instant.parse("9999-01-01T00:00:00Z"));
    }

    private static BiometricFailure unavailable() {
        return new BiometricFailure(BiometricFailure.Code.SERVICE_UNAVAILABLE);
    }

    public enum Kind { EXPIRED_OFFLINE_SYNC, LOST_PREVIOUS_DEVICE, OTHER }
    public record Request(UUID workShiftId, UUID sessionId, Instant requestedCheckIn, Instant requestedCheckOut,
                          String reason, Kind kind, UUID evidenceId) {
        @Override public String toString() { return "AttendanceCorrectionRequest[redacted]"; }
    }
    public record Submission(UUID correctionId, String status) {}

    public interface CorrectionsLedger {
        Optional<Entry> byRequest(UUID tenant, UUID user, UUID requestId);
        Optional<Entry> forDecision(UUID tenant, UUID correctionId);
        void create(UUID requestId, Entry entry);
        void decide(UUID tenant, UUID correctionId, long version, String status);

        record Entry(UUID id, UUID tenant, UUID user, UUID branch, Request request, String status, long version) {
            Adjustment adjustment() {
                return new Adjustment(tenant, user, id, request.workShiftId(), request.sessionId(), branch,
                        request.requestedCheckIn(), request.requestedCheckOut());
            }
        }
    }
}
