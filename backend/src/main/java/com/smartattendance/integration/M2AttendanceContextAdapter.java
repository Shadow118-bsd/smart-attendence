package com.smartattendance.integration;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import com.smartattendance.modules.attendance.contracts.AttendanceQueryPort;
import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort;
import com.smartattendance.modules.requests_approvals.contracts.RequestApprovalPort;
import com.smartattendance.modules.scheduling.contracts.RosterPairDto;
import com.smartattendance.modules.scheduling.contracts.ShiftSchedulePort;
import com.smartattendance.modules.scheduling.contracts.WorkShiftContractDto;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Composition-root adapter bridging M3 AttendanceContextPort to M2 scheduling, identity_tenant,
 * requests_approvals, and audit_notifications contracts.
 */
class M2AttendanceContextAdapter implements AttendanceContextPort {

    private final TenantIdentityPort identityPort;
    private final ShiftSchedulePort shiftSchedulePort;
    private final RequestApprovalPort requestApprovalPort;
    private final AuditNotificationPort auditNotification;
    private final ObjectProvider<PayrollQueryPort> payrollQueryProvider;

    M2AttendanceContextAdapter(
            TenantIdentityPort identityPort,
            ShiftSchedulePort shiftSchedulePort,
            RequestApprovalPort requestApprovalPort,
            AuditNotificationPort auditNotification,
            ObjectProvider<PayrollQueryPort> payrollQueryProvider
    ) {
        this.identityPort = identityPort;
        this.shiftSchedulePort = shiftSchedulePort;
        this.requestApprovalPort = requestApprovalPort;
        this.auditNotification = auditNotification;
        this.payrollQueryProvider = payrollQueryProvider;
    }

    @Override
    public Optional<Shift> assignedShift(UUID tenant, UUID user, UUID workShiftId) {
        return shiftSchedulePort.findAssignedShiftForAttendance(tenant, user, workShiftId)
                .map(s -> new Shift(
                        s.id(),
                        s.branchId(),
                        s.startsAt(),
                        s.endsAt(),
                        s.breakPolicy(),
                        s.fixedBreakStartsAt(),
                        s.fixedBreakEndsAt(),
                        s.heartbeatEnabled(),
                        s.cancelled(),
                        new Policy(
                                s.heartbeatIntervalMinutes(),
                                s.lateGraceMinutes(),
                                s.earlyLeaveGraceMinutes(),
                                s.maxBreakMinutes(),
                                s.maxTempOutMinutes(),
                                s.requiredWorkMinutes()
                        )
                ));
    }

    @Override
    public Optional<Branch> branch(UUID tenant, UUID branchId) {
        return identityPort.findBranchById(tenant, branchId)
                .map(b -> new Branch(
                        b.latitude(),
                        b.longitude(),
                        b.geofenceRadiusMeters(),
                        new LinkedHashSet<>(b.approvedBssids() != null ? b.approvedBssids() : List.of()),
                        b.maxTempOutCount(),
                        b.maxTempOutMinutes()
                ));
    }

    @Override
    public boolean checkoutRequiresReview(UUID tenant, UUID user, UUID workShiftId, UUID sessionId) {
        if (requestApprovalPort.hasApprovedCorrectionForShift(tenant, user, workShiftId, sessionId)) {
            return true;
        }
        PayrollQueryPort payrollQuery = payrollQueryProvider != null ? payrollQueryProvider.getIfAvailable() : null;
        return payrollQuery != null && workShiftId != null && payrollQuery.locked(tenant, user, workShiftId);
    }

    @Override
    public void enqueueLateCheckoutReview(
            UUID tenant, UUID user, UUID branch, UUID session, UUID event, Instant capturedAt
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", "Xem xét giờ ra ca đồng bộ trễ hạn");
        payload.put("reason", "Hệ thống nhận được lượt check-out sau khi bảng công đã được điều chỉnh.");
        payload.put("branchId", branch.toString());
        payload.put("sessionId", session.toString());
        payload.put("eventId", event.toString());
        payload.put("capturedAt", capturedAt.toString());

        boolean created = requestApprovalPort.enqueueSystemRequest(
                tenant, user, "LATE_CHECKOUT_REVIEW", event, "LATE_CHECKOUT:" + event, payload
        );
        if (created) {
            for (UserIdentityDto approver : identityPort.findActiveBranchApprovers(tenant, branch)) {
                auditNotification.sendDeduplicatedNotification(
                        tenant, approver.id(), "LATE_CHECKOUT_REVIEW",
                        "Cần xem xét giờ ra ca đồng bộ trễ",
                        "Một lượt ra ca gửi bổ sung cần quản lý kiểm tra trước khi tính công.",
                        session.toString(),
                        "LATE_CHECKOUT_NOTICE:" + event + ":" + approver.id()
                );
            }
        }
    }

    @Override
    public List<UUID> tenantsForAutoClose() {
        return identityPort.findAllTenantIds();
    }

    @Override
    public void enqueueMissingCheckout(UUID tenant, UUID user, UUID branch, UUID shift, UUID session) {
        String ref = shift != null ? shift.toString() : session.toString();
        auditNotification.sendDeduplicatedNotification(
                tenant, user, "MISSING_CHECKOUT",
                "Ca làm việc thiếu giờ ra ca",
                "Hệ thống đã tự đóng phiên chấm công do quá giờ kết thúc ca. Vui lòng gửi giải trình nếu cần điều chỉnh.",
                ref,
                "MISSING_CHECKOUT:" + session
        );

        UserIdentityDto subject = identityPort.findUserById(tenant, user).orElse(null);
        String subjectLabel = subject != null ? subject.displayNameWithTitle() : "Nhân sự";
        boolean subjectIsManager = subject != null && "MANAGER".equalsIgnoreCase(subject.role());

        // 1-level-up escalation:
        // EMPLOYEE -> Branch MANAGER(s) (fallback OWNER/ADMIN if branch has no manager)
        // MANAGER  -> OWNER/ADMIN
        List<UserIdentityDto> escalationTargets;
        if (subjectIsManager) {
            escalationTargets = identityPort.findActiveUsersByRoles(tenant, List.of("OWNER", "ADMIN"));
        } else {
            List<UserIdentityDto> branchManagers = identityPort.findActiveManagersInBranch(tenant, branch);
            escalationTargets = !branchManagers.isEmpty()
                    ? branchManagers
                    : identityPort.findActiveUsersByRoles(tenant, List.of("OWNER", "ADMIN"));
        }

        String title = subjectIsManager
                ? "Quản lý chi nhánh thiếu giờ ra ca"
                : "Nhân sự thiếu giờ ra ca";
        String body = subjectIsManager
                ? subjectLabel + " quên check-out ca làm việc tại chi nhánh. Vui lòng kiểm tra và duyệt bổ sung."
                : subjectLabel + " có ca làm việc tự đóng do thiếu lượt check-out.";

        for (UserIdentityDto approver : escalationTargets) {
            if (!approver.id().equals(user)) {
                auditNotification.sendDeduplicatedNotification(
                        tenant, approver.id(), "MISSING_CHECKOUT_ALERT",
                        title,
                        body,
                        ref,
                        "MISSING_CHECKOUT_MGR:" + session + ":" + approver.id()
                );
            }
        }
    }

    @Override
    public boolean eligibleForAbsence(UUID tenant, UUID user, UUID shift) {
        Optional<WorkShiftContractDto> optShift = shiftSchedulePort.findShiftById(tenant, shift);
        if (optShift.isEmpty()) return false;
        WorkShiftContractDto s = optShift.get();
        if (!s.userId().equals(user) || "CANCELLED".equalsIgnoreCase(s.status())) {
            return false;
        }
        return !requestApprovalPort.hasApprovedLeaveForShift(tenant, user, shift, s.scheduledStartAt(), s.scheduledEndAt());
    }

    @Override
    public Map<UUID, List<AttendanceQueryPort.RosterPair>> employeePresenceRoster(UUID tenant, UUID user, Instant asOf) {
        List<RosterPairDto> shifts = shiftSchedulePort.findEmployeeShiftsInWindow(
                tenant, user, asOf.minus(24, ChronoUnit.HOURS), asOf.plus(24, ChronoUnit.HOURS)
        );
        Map<UUID, List<AttendanceQueryPort.RosterPair>> grouped = new LinkedHashMap<>();
        for (RosterPairDto s : shifts) {
            boolean eligible = !s.cancelled()
                    && !requestApprovalPort.hasApprovedLeaveForShift(tenant, user, s.shiftId(), s.startsAt(), s.endsAt());
            grouped.computeIfAbsent(s.branchId(), k -> new ArrayList<>())
                    .add(new AttendanceQueryPort.RosterPair(s.userId(), s.shiftId(), s.startsAt(), s.endsAt(), eligible));
        }
        return grouped;
    }

    @Override
    public void enqueueGeofenceNotice(
            UUID tenant, UUID user, UUID branch, UUID shift, UUID alertId, Instant capturedAt, boolean confirmed
    ) {
        String ref = shift != null ? shift.toString() : alertId.toString();
        String title = confirmed
                ? "Cảnh báo rời khỏi khu vực làm việc"
                : "Phát hiện tín hiệu ngoài phạm vi chi nhánh";
        String body = confirmed
                ? "Hệ thống xác nhận bạn đã rời phạm vi chi nhánh trong giờ làm việc."
                : "Tín hiệu vị trí hiện đang nằm ngoài phạm vi chi nhánh. Vui lòng kiểm tra lại.";

        auditNotification.sendDeduplicatedNotification(
                tenant, user, "GEOFENCE_ALERT", title, body, ref,
                "GEOFENCE:" + alertId + ":" + confirmed
        );

        if (confirmed) {
            for (UserIdentityDto approver : identityPort.findActiveBranchApprovers(tenant, branch)) {
                if (!approver.id().equals(user)) {
                    auditNotification.sendDeduplicatedNotification(
                            tenant, approver.id(), "GEOFENCE_ALERT",
                            "Cảnh báo nhân sự rời khu vực chi nhánh",
                            "Phát hiện nhân sự ra khỏi phạm vi chi nhánh trong ca làm việc đang hoạt động.",
                            ref,
                            "GEOFENCE_MGR:" + alertId + ":" + approver.id()
                    );
                }
            }
        }
    }

    @Override
    public UUID systemActor(UUID tenant) {
        return identityPort.findSystemActorId(tenant).orElse(tenant);
    }
}
