package com.smartattendance.modules.attendance.internal.application;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionPort;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow.Adjustment;
import com.smartattendance.modules.attendance.internal.domain.AttendanceFailure;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession;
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
import java.util.List;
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
        for (UUID evidence : request.additionalEvidenceIds()) {
            if (!approvals.ownsEvidence(tenant, user, evidence)) {
                throw new AttendanceFailure(CORRECTION_EVIDENCE_REQUIRED);
            }
        }
        if (request.evidenceId() != null ? !approvals.ownsPhoto(tenant, user, request.evidenceId())
                : !allowsNoPhoto(request.kind(), actor, device, shift.endsAt(), approvals)) {
            throw new AttendanceFailure(CORRECTION_EVIDENCE_REQUIRED);
        }
        Instant submittedAt = clock.instant();
        Instant visibleAt = ledger.noticeTime(tenant,user,shift.id()).orElseGet(() ->
                approvals.firstCorrectionNoticeVisibleAt(tenant, user, shift.id()).orElse(null));
        if (visibleAt != null) {
            noticeVisible(tenant,user,shift.id(),visibleAt);
            visibleAt = ledger.noticeTime(tenant,user,shift.id()).orElseThrow();
        }
        if (visibleAt != null && submittedAt.isAfter(visibleAt.plus(Duration.ofHours(48)))
                && (request.lateSubmissionReason() == null || request.lateSubmissionReason().isBlank())) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
        UUID id = TimeOrderedUuid.create(submittedAt);
        CorrectionsLedger.Entry entry = new CorrectionsLedger.Entry(id, tenant, user, shift.branchId(), request,
                "PENDING", 0, false, null, null, visibleAt, submittedAt, null);
        ledger.create(requestId, entry, visibleAt);
        approvals.enqueue(entry.adjustment());
        return new Submission(id, "PENDING");
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void decide(UUID tenant, UUID correction, UUID approver, long expectedVersion, boolean approved) {
        decide(tenant, correction, approver, expectedVersion, approved, null);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void decide(UUID tenant, UUID correction, UUID approver, long expectedVersion, boolean approved, String reason) {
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
        if (!approved && entry.request().lateSubmissionReason() != null && (reason == null || reason.isBlank())) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
        ledger.decide(tenant, correction, expectedVersion, status, reason);
        if (approved) {
            applyApproved(entry, approvals);
        }
        platform.orElseThrow(AttendanceCorrections::unavailable).appendAudit(tenant, new AuditEntry(approver,
                "ATTENDANCE_CORRECTION_" + status, correction, clock.instant(), "SUCCESS",
                Map.of("workShiftId", entry.request().workShiftId().toString())));
    }

    private void applyApproved(CorrectionsLedger.Entry entry, AttendanceCorrectionWorkflow approvals) {
        var request = entry.request();
        sessions.lock(entry.tenant(), entry.user());
        var existing = sessions.sessionByShift(entry.tenant(), entry.user(), request.workShiftId());
        Instant start = entry.suppliedIn() != null ? entry.suppliedIn() : request.requestedCheckIn();
        Instant end = entry.suppliedOut() != null ? entry.suppliedOut() : request.requestedCheckOut();
        if (start == null) start = existing.map(AttendanceSession::checkIn).orElse(null);
        if (end == null) end = existing.map(AttendanceSession::checkOut).orElse(null);
        if (start == null || end == null || !end.isAfter(start) || entry.supplementRequested()) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
        Adjustment verified = new Adjustment(entry.tenant(),entry.user(),entry.id(),request.workShiftId(),
                existing.map(AttendanceSession::id).orElse(null),entry.branch(),start,end);
        if (approvals.forwardIfPeriodLocked(verified)) return;
        var session = existing.orElse(null);
        if (session == null) {
            var shift = context.orElseThrow(AttendanceCorrections::unavailable)
                    .assignedShift(entry.tenant(),entry.user(),request.workShiftId())
                    .filter(s -> !s.cancelled() && entry.branch().equals(s.branchId()))
                    .orElseThrow(() -> new AttendanceFailure(SHIFT_NOT_ASSIGNED));
            var fixed = "FIXED_WINDOW".equals(shift.breakPolicy())
                    ? new AttendanceSession.FixedBreak(shift.fixedBreakStartsAt(),shift.fixedBreakEndsAt()) : null;
            session = new AttendanceSession(TimeOrderedUuid.create(clock.instant()),null,shift.id(),shift.branchId(),
                    shift.startsAt(),shift.endsAt(),shift.breakPolicy(),fixed,shift.heartbeatEnabled(),
                    AttendanceSession.Status.CHECKED_OUT,start,end,end,null,null,0,0,0,0);
            sessions.create(entry.tenant(),entry.user(),session,shift.policy());
        }
        Instant regularStart = session.regularStart(start);
        int worked = Math.toIntExact(Duration.between(regularStart,end).toMinutes())
                - sessions.nonWorkMinutes(entry.tenant(),session,end,regularStart);
        sessions.applyCorrection(entry.tenant(),entry.user(),session,start,end,Math.max(0,worked));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requestSupplement(UUID tenant, UUID correction, UUID approver, long expectedVersion) {
        var entry = ledger.forDecision(tenant,correction).orElseThrow(() -> new AttendanceFailure(CORRECTION_NOT_FOUND));
        if (approver.equals(entry.user()) || !workflow.orElseThrow(AttendanceCorrections::unavailable)
                .mayDecide(tenant,approver,entry.branch())) throw new BiometricFailure(BiometricFailure.Code.FORBIDDEN);
        ledger.supplement(tenant,correction,expectedVersion,true,null,null);
    }

    @Transactional
    public void supply(Principal principal, UUID device, UUID correction, Supplement supplement) {
        var identity = platform.orElseThrow(AttendanceCorrections::unavailable);
        if (principal == null) throw new BiometricFailure(BiometricFailure.Code.AUTHENTICATION_REQUIRED);
        var actor = identity.authenticatedActor(principal)
                .orElseThrow(() -> new BiometricFailure(BiometricFailure.Code.AUTHENTICATION_REQUIRED));
        if (identity.activeDeviceKey(actor.tenantId(),actor.userId(),device).isEmpty()) {
            throw new BiometricFailure(BiometricFailure.Code.DEVICE_MISMATCH);
        }
        var entry = ledger.forDecision(actor.tenantId(),correction).filter(e -> e.user().equals(actor.userId()))
                .orElseThrow(() -> new AttendanceFailure(CORRECTION_NOT_FOUND));
        if (supplement == null || !validTime(supplement.checkIn()) || !validTime(supplement.checkOut())
                || (supplement.checkIn() == null && supplement.checkOut() == null)
                || (supplement.checkIn() != null && entry.request().requestedCheckIn() != null)
                || (supplement.checkOut() != null && entry.request().requestedCheckOut() != null)) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
        ledger.supplement(actor.tenantId(),correction,supplement.expectedVersion(),false,supplement.checkIn(),supplement.checkOut());
    }

    public record Supplement(long expectedVersion, Instant checkIn, Instant checkOut) {}

    @Override
    @Transactional
    public void noticeVisible(UUID tenant, UUID user, UUID shift, Instant visibleAt) {
        if (visibleAt == null || visibleAt.isAfter(clock.instant())) throw new AttendanceFailure(INVALID_REQUEST);
        ledger.saveNotice(tenant,user,shift,visibleAt);
    }

    @Override
    @Transactional(readOnly = true)
    public Review review(UUID tenant, UUID correction, UUID approver) {
        var entry = ledger.details(tenant,correction).orElseThrow(() -> new AttendanceFailure(CORRECTION_NOT_FOUND));
        if (!workflow.orElseThrow(AttendanceCorrections::unavailable).mayDecide(tenant,approver,entry.branch())) {
            throw new BiometricFailure(BiometricFailure.Code.FORBIDDEN);
        }
        return review(entry);
    }

    @Transactional(readOnly = true)
    public Review ownReview(Principal principal, UUID device, UUID correction) {
        var identity = platform.orElseThrow(AttendanceCorrections::unavailable);
        if (principal == null) throw new BiometricFailure(BiometricFailure.Code.AUTHENTICATION_REQUIRED);
        var actor = identity.authenticatedActor(principal)
                .orElseThrow(() -> new BiometricFailure(BiometricFailure.Code.AUTHENTICATION_REQUIRED));
        if (identity.activeDeviceKey(actor.tenantId(),actor.userId(),device).isEmpty()) {
            throw new BiometricFailure(BiometricFailure.Code.DEVICE_MISMATCH);
        }
        return review(ledger.details(actor.tenantId(),correction).filter(e -> e.user().equals(actor.userId()))
                .orElseThrow(() -> new AttendanceFailure(CORRECTION_NOT_FOUND)));
    }

    private Review review(CorrectionsLedger.Entry entry) {
        var request = entry.request();
        var times = ledger.recordedTimes(entry.tenant(),entry.user(),request.workShiftId());
        var evidence = new java.util.ArrayList<UUID>();
        if (request.evidenceId()!=null) evidence.add(request.evidenceId());
        evidence.addAll(request.additionalEvidenceIds());
        return new Review(entry.id(),request.workShiftId(),entry.status(),entry.version(),entry.supplementRequested(),
                times.map(RecordedTimes::start).orElse(null),times.map(RecordedTimes::end).orElse(null),
                entry.suppliedIn()!=null ? entry.suppliedIn() : request.requestedCheckIn(),
                entry.suppliedOut()!=null ? entry.suppliedOut() : request.requestedCheckOut(),
                request.reason(),request.lateSubmissionReason(),List.copyOf(evidence),entry.noticeVisibleAt(),
                entry.submittedAt(),entry.decisionReason());
    }

    public record RecordedTimes(Instant start, Instant end) {}

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirmAbsence(UUID tenant, UUID user, UUID shift, UUID approver, UUID decision) {
        sessions.lock(tenant,user);
        var roster = context.orElseThrow(AttendanceCorrections::unavailable);
        var assignment = roster.assignedShift(tenant,user,shift).filter(s -> !s.cancelled())
                .orElseThrow(() -> new AttendanceFailure(SHIFT_NOT_ASSIGNED));
        if (user.equals(approver) || !workflow.orElseThrow(AttendanceCorrections::unavailable)
                .mayDecide(tenant,approver,assignment.branchId())) throw new BiometricFailure(BiometricFailure.Code.FORBIDDEN);
        Instant now = clock.instant();
        if (!now.isAfter(assignment.endsAt().plus(Duration.ofHours(24))) || !roster.eligibleForAbsence(tenant,user,shift)
                || sessions.sessionByShift(tenant,user,shift).isPresent()) throw new AttendanceFailure(INVALID_REQUEST);
        if (sessions.confirmAbsence(tenant,user,shift,assignment.branchId(),approver,decision,now)) {
            platform.orElseThrow(AttendanceCorrections::unavailable).appendAudit(tenant, new AuditEntry(approver,
                    "ATTENDANCE_ABSENCE_CONFIRMED",shift,now,"SUCCESS",Map.of("decisionId",decision.toString())));
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyVerifiedInterval(UUID tenant, UUID decision, UUID alert, UUID approver, Instant start, Instant end) {
        if (start == null || end == null || !validTime(start) || !validTime(end) || !end.isAfter(start)) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
        var target = sessions.confirmedAlert(tenant, alert).orElseThrow(() -> new AttendanceFailure(CORRECTION_NOT_FOUND));
        var approvals = workflow.orElseThrow(AttendanceCorrections::unavailable);
        if (target.user().equals(approver) || !approvals.mayDecide(tenant, approver, target.branch())) {
            throw new BiometricFailure(BiometricFailure.Code.FORBIDDEN);
        }
        sessions.lock(tenant, target.user());
        var session = sessions.session(tenant, target.user(), target.session(), null).orElseThrow();
        if (session.checkOut() == null || start.isBefore(session.checkIn()) || end.isAfter(session.checkOut())) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
        if (!sessions.recordInterval(tenant, decision, alert, approver, session.id(), start, end)) return;
        boolean forwarded = approvals.forwardIntervalIfPeriodLocked(tenant, target.user(), session.shift(), session.id(),
                decision, alert, approver, start, end);
        if (forwarded) {
            sessions.markIntervalForwarded(tenant, decision);
            platform.orElseThrow(AttendanceCorrections::unavailable).appendAudit(tenant,new AuditEntry(approver,
                    "ATTENDANCE_LOCKED_INTERVAL_FORWARDED",session.id(),clock.instant(),"SUCCESS",
                    Map.of("decisionId",decision.toString(),"alertId",alert.toString())));
            return;
        }
        int nonWork = sessions.nonWorkMinutes(tenant, session, session.checkOut());
        int total = Math.toIntExact(Duration.between(session.regularStart(session.checkIn()), session.checkOut()).toMinutes());
        sessions.updateWorkedMinutes(tenant, session.id(), Math.max(0, total - nonWork));
        platform.orElseThrow(AttendanceCorrections::unavailable).appendAudit(tenant, new AuditEntry(approver,
                "ATTENDANCE_INTERVAL_APPROVED", session.id(), clock.instant(), "SUCCESS",
                Map.of("alertId", alert.toString(), "decisionId", decision.toString())));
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
                || (request.lateSubmissionReason() != null && (request.lateSubmissionReason().length() > 500
                    || request.lateSubmissionReason().indexOf(0) >= 0))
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
                          String reason, Kind kind, UUID evidenceId, List<UUID> additionalEvidenceIds,
                          String lateSubmissionReason) {
        public Request {
            if (additionalEvidenceIds == null) {
                additionalEvidenceIds = List.of();
            } else {
                if (additionalEvidenceIds.stream().anyMatch(java.util.Objects::isNull)) {
                    throw new AttendanceFailure(INVALID_REQUEST);
                }
                additionalEvidenceIds = additionalEvidenceIds.stream().filter(id -> !id.equals(evidenceId))
                        .distinct().sorted().toList();
            }
        }
        @Override public List<UUID> additionalEvidenceIds() { return List.copyOf(additionalEvidenceIds); }
        @Override public String toString() { return "AttendanceCorrectionRequest[redacted]"; }
    }
    public record Submission(UUID correctionId, String status) {}

    public interface CorrectionsLedger {
        Optional<Entry> byRequest(UUID tenant, UUID user, UUID requestId);
        Optional<Entry> forDecision(UUID tenant, UUID correctionId);
        Optional<Entry> details(UUID tenant, UUID correctionId);
        Optional<RecordedTimes> recordedTimes(UUID tenant, UUID user, UUID shift);
        Optional<Instant> noticeTime(UUID tenant, UUID user, UUID shift);
        void saveNotice(UUID tenant, UUID user, UUID shift, Instant visibleAt);
        void create(UUID requestId, Entry entry, Instant visibleAt);
        void decide(UUID tenant, UUID correctionId, long version, String status, String reason);
        void supplement(UUID tenant, UUID correctionId, long version, boolean requested, Instant start, Instant end);

        record Entry(UUID id, UUID tenant, UUID user, UUID branch, Request request, String status, long version,
                     boolean supplementRequested, Instant suppliedIn, Instant suppliedOut, Instant noticeVisibleAt,
                     Instant submittedAt, String decisionReason) {
            Adjustment adjustment() {
                return new Adjustment(tenant, user, id, request.workShiftId(), request.sessionId(), branch,
                        request.requestedCheckIn(), request.requestedCheckOut());
            }
        }
    }
}
