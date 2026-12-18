package com.smartattendance.modules.attendance.internal.application;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.contracts.AttendanceContextPort.Shift;
import com.smartattendance.modules.attendance.contracts.AttendanceQueryPort;
import com.smartattendance.modules.attendance.internal.domain.AttendanceChecks;
import com.smartattendance.modules.attendance.internal.domain.AttendanceChecks.Gps;
import com.smartattendance.modules.attendance.internal.domain.AttendanceChecks.Wifi;
import com.smartattendance.modules.attendance.internal.domain.AttendanceFailure;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.Event;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.FixedBreak;
import com.smartattendance.modules.biometrics.contracts.BiometricFailure;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.Actor;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort.AuditEntry;
import com.smartattendance.modules.biometrics.contracts.BiometricVerificationPort;
import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.smartattendance.modules.attendance.internal.application.AttendanceLedger.*;
import static com.smartattendance.modules.attendance.internal.domain.AttendanceFailure.Code.*;

public class AttendanceService implements AttendanceQueryPort {
    private final AttendanceLedger ledger;
    private final Optional<BiometricPlatformPort> platform;
    private final Optional<AttendanceContextPort> context;
    private final BiometricVerificationPort verification;
    private final Clock clock;
    private final Duration autoCloseGrace;

    public AttendanceService(AttendanceLedger ledger, Optional<BiometricPlatformPort> platform,
                             Optional<AttendanceContextPort> context, BiometricVerificationPort verification,
                             Clock clock, Duration autoCloseGrace) {
        this.ledger = ledger;
        this.platform = platform;
        this.context = context;
        this.verification = verification;
        this.clock = clock;
        this.autoCloseGrace = autoCloseGrace;
    }

    @Transactional(readOnly = true)
    public SessionSummary activeForDevice(Principal principal, UUID device) {
        Actor actor = authenticatedDevice(principal, device);
        return activeSession(actor.tenantId(), actor.userId()).orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SessionSummary> activeSession(UUID tenant, UUID user) {
        return ledger.active(tenant, user).map(session -> new SessionSummary(session.id(), session.clientSession(),
                session.shift(), session.branch(), session.statusAt(clock.instant()).name(), session.breakPolicy(),
                session.checkIn(), session.heartbeatEnabled(),
                context().branch(tenant, session.branch()).map(AttendanceContextPort.Branch::maxTempOutCount).orElse(null),
                ledger.timing(tenant, user, session.id())));
    }

    @Transactional(readOnly = true)
    public java.util.List<Violation> violations(Principal principal, UUID device) {
        Actor actor = authenticatedDevice(principal, device);
        Instant asOf = clock.instant();
        var result = new java.util.ArrayList<>(ledger.violations(actor.tenantId(), actor.userId(), asOf));
        var roster = context().employeePresenceRoster(actor.tenantId(), actor.userId(), asOf);
        for (var branch : roster.entrySet()) {
            var pairs = branch.getValue().stream().filter(pair -> actor.userId().equals(pair.userId())).toList();
            for (Presence row : presence(actor.tenantId(), branch.getKey(), pairs, asOf)) {
                if (row.sessionStatus() == null) continue;
                String title = switch (row.sessionStatus()) {
                    case "NO_CHECK_IN" -> "Chưa ghi nhận check-in";
                    case "ABSENCE_REVIEW" -> "Cần xác minh vắng mặt";
                    case "ABSENT" -> "Vắng mặt";
                    default -> null;
                };
                if (title != null) result.add(presenceFlag(row, row.sessionStatus(), title));
                if (row.signalLost()) result.add(presenceFlag(row, "SIGNAL_LOST", "Mất tín hiệu"));
                if (row.returnOverdue()) result.add(presenceFlag(row, "RETURN_DUE", "Đến giờ quay lại, chưa ghi nhận trở về"));
            }
        }
        return result;
    }

    private static Violation presenceFlag(Presence row, String code, String title) {
        return new Violation(row.shiftId()+"/"+code, row.shiftId(),code,title,null,
                row.lastHeartbeatAt()==null ? null : row.lastHeartbeatAt().toString(),null,null);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<Presence> presence(UUID tenant, UUID branch, java.util.List<RosterPair> roster, Instant asOf) {
        return roster.isEmpty() ? java.util.List.of() : ledger.presence(tenant, branch, roster, asOf);
    }

    @Transactional
    public AttendanceResult apply(Principal principal, UUID device, Event event, UUID idempotencyKey, Action action) {
        Instant now = clock.instant();
        validate(event, idempotencyKey, action);
        Actor actor = authenticatedDevice(principal, device);
        UUID tenant = actor.tenantId();
        UUID user = actor.userId();
        ledger.lock(tenant, user);
        byte[] fingerprint = fingerprint(action);
        Receipt old = ledger.receipt(tenant, user, action.eventId()).orElse(null);
        if (old != null) {
            if (!device.equals(old.device()) || old.event() != event || old.fingerprint() == null
                    || !MessageDigest.isEqual(old.fingerprint(), fingerprint)) {
                throw new AttendanceFailure(IDEMPOTENCY_CONFLICT);
            }
            verifyFace(actor, device, event, action);
            return old.result().replay();
        }
        AttendanceResult result = event == Event.CHECK_IN
                ? checkIn(actor, device, action, now)
                : continueSession(actor, device, event, action, now);
        ledger.storeEvent(tenant, user, device, event, action.eventId(), action.clientTimestamp(), now,
                fingerprint, result, action.reason());
        if (event != Event.CHECK_IN && !"PENDING_REVIEW".equals(result.outcome())) {
            ledger.updateGeofenceAlert(tenant, result.sessionId(), action.eventId(), action.clientTimestamp())
                    .ifPresent(notice -> context().enqueueGeofenceNotice(tenant, user, notice.branch(), notice.shift(),
                            notice.alertId(), action.clientTimestamp(), notice.confirmed()));
        }
        if ("PENDING_REVIEW".equals(result.outcome())) {
            AttendanceSession session = ledger.session(tenant, user, result.sessionId(), null).orElseThrow();
            context().enqueueLateCheckoutReview(tenant, user, session.branch(), session.id(), action.eventId(), action.clientTimestamp());
        }
        if (event == Event.CHECK_IN || event == Event.CHECK_OUT) {
            platform().appendAudit(tenant, new AuditEntry(user, event.name(), result.sessionId(), now, "SUCCESS",
                    Map.of("eventId", action.eventId().toString(), "outcome", result.outcome())));
        }
        return result;
    }

    private AttendanceResult checkIn(Actor actor, UUID device, Action action, Instant now) {
        UUID tenant = actor.tenantId();
        UUID user = actor.userId();
        Shift shift = context().assignedShift(tenant, user, action.workShiftId()).filter(s -> !s.cancelled())
                .orElseThrow(() -> new AttendanceFailure(SHIFT_NOT_ASSIGNED));
        AttendanceChecks.timely(now, action.clientTimestamp(), shift.endsAt());
        requireBranch(shift.branchId(), action.branchId());
        if (ledger.shiftHasSession(tenant, user, shift.id())) {
            throw new AttendanceFailure(SESSION_ALREADY_OPEN);
        }
        AttendanceSession session = AttendanceSession.open(TimeOrderedUuid.create(now), action.clientSessionId(), shift.id(), shift.branchId(),
                shift.startsAt(), shift.endsAt(), shift.breakPolicy(), fixedBreak(shift), shift.heartbeatEnabled(), action.clientTimestamp());
        if (due(session, now)) {
            session = session.autoClose(now);
        } else {
            AttendanceSession active = ledger.active(tenant, user).orElse(null);
            if (active != null) {
                AttendanceSession locked = ledger.session(tenant, user, active.id(), null).orElseThrow();
                if (locked.status().isOpen()) {
                    locked = withSchedule(actor, locked);
                    if (!due(locked, now)) {
                        throw new AttendanceFailure(SESSION_ALREADY_OPEN);
                    }
                    closeOverdue(tenant, user, locked, now);
                }
            }
        }
        AttendanceContextPort.Branch branchCfg = context().branch(tenant, session.branch()).orElse(null);
        verify(actor, device, Event.CHECK_IN, session.branch(), action);
        AttendanceContextPort.Policy effectivePolicy = shift.policy();
        if (branchCfg != null && branchCfg.maxTempOutMinutes() != null) {
            effectivePolicy = new AttendanceContextPort.Policy(
                    effectivePolicy.heartbeatIntervalMinutes(),
                    effectivePolicy.lateGraceMinutes(),
                    effectivePolicy.earlyLeaveGraceMinutes(),
                    effectivePolicy.maxBreakMinutes(),
                    branchCfg.maxTempOutMinutes(),
                    effectivePolicy.requiredWorkMinutes()
            );
        }
        ledger.create(tenant, user, session, effectivePolicy);
        if (session.autoClosedAt() != null) context().enqueueMissingCheckout(tenant,user,session.branch(),shift.id(),session.id());
        return result(session, "ACCEPTED");
    }

    private AttendanceResult continueSession(Actor actor, UUID device, Event event, Action action, Instant now) {
        UUID tenant = actor.tenantId();
        UUID user = actor.userId();
        AttendanceSession session = ledger.session(tenant, user, action.sessionId(), action.clientSessionId())
                .orElseThrow(() -> new AttendanceFailure(SESSION_NOT_FOUND));
        requireBranch(session.branch(), action.branchId());
        if (action.workShiftId() != null && !action.workShiftId().equals(session.shift())) {
            throw new AttendanceFailure(SHIFT_NOT_ASSIGNED);
        }
        session = withSchedule(actor, session);
        AttendanceChecks.timely(now, action.clientTimestamp(), session.plannedEnd());
        if (action.clientTimestamp().isBefore(session.lastEventAt())) {
            throw new AttendanceFailure(EVENT_OUT_OF_ORDER);
        }
        if (event == Event.CHECK_OUT && session.autoClosedAt() != null
                && (session.status() == AttendanceSession.Status.CHECKED_OUT
                    || context().checkoutRequiresReview(tenant, user, session.shift(), session.id()))) {
            verify(actor, device, event, session.branch(), action);
            return result(session, "PENDING_REVIEW");
        }
        if (event == Event.TEMP_OUT) {
            AttendanceContextPort.Branch branchCfg = context().branch(tenant, session.branch()).orElse(null);
            if (branchCfg != null && branchCfg.maxTempOutCount() != null
                    && ledger.countTempOutEvents(tenant, session.id()) >= branchCfg.maxTempOutCount()) {
                throw new AttendanceFailure(TEMP_OUT_LIMIT_EXCEEDED);
            }
        }
        int nonWorkMinutes = event == Event.CHECK_OUT
                ? ledger.nonWorkMinutes(tenant, session, action.clientTimestamp()) : 0;
        AttendanceSession next = session.transition(event, action.clientTimestamp(),
                Boolean.TRUE.equals(action.insideBranchGeofence()), nonWorkMinutes);
        verify(actor, device, event, session.branch(), action);
        ledger.update(tenant, user, next);
        return result(next, event == Event.CHECK_OUT ? "CHECKED_OUT" : "ACCEPTED");
    }

    @Transactional(timeout = 20)
    public void autoClose(UUID tenant) {
        if (!ledger.tryAutoCloseLock(tenant)) {
            return;
        }
        Instant now = clock.instant();
        for (DueSession due : ledger.dueSessions(tenant, now.minus(autoCloseGrace))) {
            closeOverdue(tenant, due.user(), due.session(), now);
        }
    }

    private void closeOverdue(UUID tenant, UUID user, AttendanceSession session, Instant now) {
        AttendanceSession closed = session.autoClose(now);
        ledger.update(tenant, user, closed);
        context().enqueueMissingCheckout(tenant,user,closed.branch(),closed.shift(),closed.id());
        platform().appendAudit(tenant, new AuditEntry(context().systemActor(tenant), "ATTENDANCE_AUTO_CLOSED",
                closed.id(), now, "SUCCESS", Map.of()));
    }

    private boolean due(AttendanceSession session, Instant now) {
        return !now.isBefore(session.plannedEnd().plus(autoCloseGrace));
    }

    private AttendanceSession withSchedule(Actor actor, AttendanceSession session) {
        if (session.plannedEnd() != null) {
            return session;
        }
        if (session.shift() == null) {
            throw new AttendanceFailure(INVALID_SESSION_TRANSITION);
        }
        Shift shift = context().assignedShift(actor.tenantId(), actor.userId(), session.shift())
                .orElseThrow(() -> new AttendanceFailure(SHIFT_NOT_ASSIGNED));
        return session.withSchedule(shift.startsAt(), shift.endsAt(), shift.breakPolicy(), fixedBreak(shift), shift.heartbeatEnabled());
    }

    private static FixedBreak fixedBreak(Shift shift) {
        return "FIXED_WINDOW".equals(shift.breakPolicy())
                ? new FixedBreak(shift.fixedBreakStartsAt(), shift.fixedBreakEndsAt()) : null;
    }

    private void verify(Actor actor, UUID device, Event event, UUID branch, Action action) {
        if (event.requiresLocation()) {
            AttendanceChecks.branch(context().branch(actor.tenantId(), branch)
                    .orElseThrow(() -> new AttendanceFailure(BRANCH_MISMATCH)), action.location(), action.wifi());
        }
        verifyFace(actor, device, event, action);
    }

    private void verifyFace(Actor actor, UUID device, Event event, Action action) {
        if (event.requiresFace()) {
            verification.verify(new BiometricVerificationPort.Attempt(actor.tenantId(), actor.userId(), device,
                    BiometricVerificationPort.Operation.valueOf(event.name()), action.eventId(),
                    action.clientTimestamp(), action.face()));
        }
    }

    private Actor authenticatedDevice(Principal principal, UUID device) {
        if (principal == null) {
            throw new BiometricFailure(BiometricFailure.Code.AUTHENTICATION_REQUIRED);
        }
        Actor actor = platform().authenticatedActor(principal)
                .orElseThrow(() -> new BiometricFailure(BiometricFailure.Code.AUTHENTICATION_REQUIRED));
        if (device == null || platform().activeDeviceKey(actor.tenantId(), actor.userId(), device).isEmpty()) {
            throw new BiometricFailure(BiometricFailure.Code.DEVICE_MISMATCH);
        }
        return actor;
    }

    private AttendanceContextPort context() {
        return context.orElseThrow(() -> new BiometricFailure(BiometricFailure.Code.SERVICE_UNAVAILABLE));
    }

    private BiometricPlatformPort platform() {
        return platform.orElseThrow(() -> new BiometricFailure(BiometricFailure.Code.SERVICE_UNAVAILABLE));
    }

    private static void requireBranch(UUID expected, UUID given) {
        if (given != null && !expected.equals(given)) {
            throw new AttendanceFailure(BRANCH_MISMATCH);
        }
    }

    private static AttendanceResult result(AttendanceSession session, String outcome) {
        return new AttendanceResult(session.id(), session.clientSession(), session.status().name(), session.breakPolicy(),
                outcome, false);
    }

    private static void validate(Event event, UUID key, Action action) {
        if (action == null || action.eventId() == null || action.clientTimestamp() == null
                || action.clientTimestamp().isBefore(Instant.EPOCH)
                || !action.clientTimestamp().isBefore(Instant.parse("9999-01-01T00:00:00Z"))
                || action.clientTimestamp().getNano() % 1_000_000 != 0
                || (key != null && !key.equals(action.eventId()))
                || (action.reason() != null && (action.reason().length() > 500 || action.reason().indexOf(0) >= 0))
                || (event == Event.TEMP_OUT && (action.reason() == null || action.reason().isBlank()))
                || (event == Event.HEARTBEAT && action.insideBranchGeofence() == null)
                || (event == Event.CHECK_IN && (action.workShiftId() == null || action.clientSessionId() == null
                    || action.branchId() == null || action.sessionId() != null))
                || (event != Event.CHECK_IN && action.sessionId() == null && action.clientSessionId() == null)) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
    }

    private static byte[] fingerprint(Action action) {
        String fields = String.join("\n", String.valueOf(action.sessionId()), String.valueOf(action.clientSessionId()),
                String.valueOf(action.workShiftId()), String.valueOf(action.branchId()), action.clientTimestamp().toString(),
                String.valueOf(action.location()), String.valueOf(action.wifi()), String.valueOf(action.insideBranchGeofence()),
                action.face() == null ? "" : String.valueOf(action.face().signature()),
                action.reason() == null ? "" : "reason:" + action.reason());
        try {
            return MessageDigest.getInstance("SHA-256").digest(fields.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    public record Action(UUID eventId, UUID sessionId, UUID clientSessionId, UUID workShiftId, UUID branchId,
                         Instant clientTimestamp, FaceEvidence face, Gps location, Wifi wifi,
                         Boolean insideBranchGeofence, String reason) {
        @Override public String toString() { return "AttendanceAction[redacted]"; }
    }
}
