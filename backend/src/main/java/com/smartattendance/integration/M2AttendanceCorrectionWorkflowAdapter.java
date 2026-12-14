package com.smartattendance.integration;

import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow;
import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.requests_approvals.contracts.RequestApprovalPort;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Composition-root adapter bridging M3 AttendanceCorrectionWorkflow to M2 identity_tenant,
 * requests_approvals, and audit_notifications contracts.
 */
class M2AttendanceCorrectionWorkflowAdapter implements AttendanceCorrectionWorkflow {

    private final TenantIdentityPort identityPort;
    private final RequestApprovalPort requestApprovalPort;
    private final AuditNotificationPort auditNotification;

    M2AttendanceCorrectionWorkflowAdapter(
            TenantIdentityPort identityPort,
            RequestApprovalPort requestApprovalPort,
            AuditNotificationPort auditNotification
    ) {
        this.identityPort = identityPort;
        this.requestApprovalPort = requestApprovalPort;
        this.auditNotification = auditNotification;
    }

    @Override
    public boolean previousDeviceWasReplaced(UUID tenant, UUID user, UUID currentDevice) {
        if (tenant == null || user == null || currentDevice == null) {
            return false;
        }
        return identityPort.wasPreviousDeviceReplaced(tenant, user, currentDevice.toString());
    }

    @Override
    public boolean ownsEvidence(UUID tenant, UUID user, UUID evidenceId) {
        return requestApprovalPort.ownsEvidence(tenant, user, evidenceId);
    }

    @Override
    public boolean ownsPhoto(UUID tenant, UUID user, UUID evidenceId) {
        return requestApprovalPort.ownsPhoto(tenant, user, evidenceId);
    }

    @Override
    public Optional<Instant> firstCorrectionNoticeVisibleAt(UUID tenant, UUID user, UUID shift) {
        if (tenant == null || user == null || shift == null) {
            return Optional.empty();
        }
        return auditNotification.findFirstNotificationTime(tenant, user, "MISSING_CHECKOUT", shift.toString());
    }

    @Override
    public void enqueue(Adjustment adjustment) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", "Đơn giải trình chấm công");
        payload.put("reason", "Yêu cầu bổ sung hoặc điều chỉnh giờ chấm công cho ca đã xếp.");
        payload.put("workShiftId", adjustment.shift().toString());
        if (adjustment.session() != null) {
            payload.put("sessionId", adjustment.session().toString());
        }
        if (adjustment.branch() != null) {
            payload.put("branchId", adjustment.branch().toString());
        }
        if (adjustment.requestedCheckIn() != null) {
            payload.put("requestedCheckIn", adjustment.requestedCheckIn().toString());
        }
        if (adjustment.requestedCheckOut() != null) {
            payload.put("requestedCheckOut", adjustment.requestedCheckOut().toString());
        }
        payload.put("correctionVersion", 0L);

        boolean created = requestApprovalPort.enqueueSystemRequest(
                adjustment.tenant(),
                adjustment.user(),
                "CORRECTION",
                adjustment.correction(),
                "CORRECTION:" + adjustment.correction(),
                payload
        );
        if (created && adjustment.branch() != null) {
            for (UserIdentityDto approver : identityPort.findActiveBranchApprovers(adjustment.tenant(), adjustment.branch())) {
                if (!approver.id().equals(adjustment.user())) {
                    auditNotification.sendDeduplicatedNotification(
                            adjustment.tenant(),
                            approver.id(),
                            "APPROVAL_PENDING",
                            "Đơn giải trình công mới",
                            "Một nhân sự tại chi nhánh vừa gửi đơn giải trình chấm công chờ phê duyệt.",
                            adjustment.correction().toString(),
                            "CORRECTION_MGR:" + adjustment.correction() + ":" + approver.id()
                    );
                }
            }
        }
    }

    @Override
    public boolean mayDecide(UUID tenant, UUID approver, UUID branch) {
        return identityPort.canApproveInBranch(tenant, approver, branch);
    }

    @Override
    public boolean forwardIfPeriodLocked(Adjustment adjustment) {
        return false;
    }

    @Override
    public boolean forwardIntervalIfPeriodLocked(
            UUID tenant, UUID user, UUID shift, UUID session, UUID decisionId,
            UUID alert, UUID approver, Instant start, Instant end
    ) {
        return false;
    }
}
