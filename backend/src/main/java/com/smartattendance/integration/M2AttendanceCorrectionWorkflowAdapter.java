package com.smartattendance.integration;

import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionWorkflow;
import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort;
import com.smartattendance.modules.requests_approvals.contracts.RequestApprovalPort;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Composition-root adapter bridging M3 AttendanceCorrectionWorkflow to M2 identity_tenant,
 * requests_approvals, audit_notifications, and M3 PayrollQueryPort locked-period checks.
 */
class M2AttendanceCorrectionWorkflowAdapter implements AttendanceCorrectionWorkflow {

    private final TenantIdentityPort identityPort;
    private final RequestApprovalPort requestApprovalPort;
    private final AuditNotificationPort auditNotification;
    private final ObjectProvider<PayrollQueryPort> payrollQueryProvider;

    M2AttendanceCorrectionWorkflowAdapter(
            TenantIdentityPort identityPort,
            RequestApprovalPort requestApprovalPort,
            AuditNotificationPort auditNotification,
            ObjectProvider<PayrollQueryPort> payrollQueryProvider
    ) {
        this.identityPort = identityPort;
        this.requestApprovalPort = requestApprovalPort;
        this.auditNotification = auditNotification;
        this.payrollQueryProvider = payrollQueryProvider;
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
        if (!isPayrollLocked(adjustment.tenant(), adjustment.user(), adjustment.shift())) {
            return false;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", "Điều chỉnh công cho kỳ lương đã khóa");
        payload.put("reason", "Kỳ lương của ca làm việc đã bị khóa; chuyển yêu cầu điều chỉnh sang quy trình xét duyệt kỳ khóa.");
        payload.put("correctionId", adjustment.correction().toString());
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

        boolean created = requestApprovalPort.enqueueSystemRequest(
                adjustment.tenant(),
                adjustment.user(),
                "LOCKED_PERIOD_ADJUSTMENT",
                adjustment.correction(),
                "LOCKED_ADJ:" + adjustment.correction(),
                payload
        );
        if (created && adjustment.branch() != null) {
            notifyApproversLockedPeriod(adjustment.tenant(), adjustment.user(), adjustment.branch(), adjustment.correction());
        }
        return true;
    }

    @Override
    public boolean forwardIntervalIfPeriodLocked(
            UUID tenant, UUID user, UUID shift, UUID session, UUID decisionId,
            UUID alert, UUID approver, Instant start, Instant end
    ) {
        if (!isPayrollLocked(tenant, user, shift)) {
            return false;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("summary", "Điều chỉnh khoảng thời gian công ở kỳ lương đã khóa");
        payload.put("reason", "Kỳ lương đã chốt nên khoảng thời gian đã duyệt được chuyển sang quy trình điều chỉnh kỳ khóa.");
        payload.put("workShiftId", shift.toString());
        if (session != null) payload.put("sessionId", session.toString());
        if (decisionId != null) payload.put("decisionId", decisionId.toString());
        if (alert != null) payload.put("alertId", alert.toString());
        if (approver != null) payload.put("approverId", approver.toString());
        if (start != null) payload.put("verifiedStart", start.toString());
        if (end != null) payload.put("verifiedEnd", end.toString());

        UUID refId = decisionId != null ? decisionId : (alert != null ? alert : shift);
        requestApprovalPort.enqueueSystemRequest(
                tenant,
                user,
                "LOCKED_PERIOD_ADJUSTMENT",
                refId,
                "LOCKED_INTERVAL:" + refId,
                payload
        );
        return true;
    }

    private boolean isPayrollLocked(UUID tenant, UUID user, UUID shift) {
        PayrollQueryPort payrollQuery = payrollQueryProvider != null ? payrollQueryProvider.getIfAvailable() : null;
        return payrollQuery != null && tenant != null && user != null && shift != null
                && payrollQuery.locked(tenant, user, shift);
    }

    private void notifyApproversLockedPeriod(UUID tenant, UUID user, UUID branch, UUID refId) {
        for (UserIdentityDto approver : identityPort.findActiveBranchApprovers(tenant, branch)) {
            if (!approver.id().equals(user)) {
                auditNotification.sendDeduplicatedNotification(
                        tenant,
                        approver.id(),
                        "LOCKED_PERIOD_ADJUSTMENT",
                        "Yêu cầu điều chỉnh công kỳ lương đã khóa",
                        "Một giải trình chấm công thuộc kỳ lương đã khóa cần được xem xét điều chỉnh bổ sung.",
                        refId.toString(),
                        "LOCKED_ADJ_MGR:" + refId + ":" + approver.id()
                );
            }
        }
    }
}
