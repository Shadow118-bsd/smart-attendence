package com.smartattendance.modules.identity_tenant.internal.application;

import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.internal.application.port.IdentityStorePort;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityAccessPolicy;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.UserAccount;
import com.smartattendance.modules.identity_tenant.internal.presentation.IdentityDtos.DeviceResetRequest;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 1:1 Device Binding reset request & manager approval workflow (BR-001, BR-006).
 */
@Service
@Profile("!dev-stub")
public class DeviceBindingService {

    private final IdentityStorePort store;
    private final AuditNotificationPort auditNotification;
    private final Clock clock;

    public DeviceBindingService(
            IdentityStorePort store,
            AuditNotificationPort auditNotification,
            Clock clock
    ) {
        this.store = store;
        this.auditNotification = auditNotification;
        this.clock = clock;
    }

    @Transactional
    public Map<String, Object> requestReset(AuthenticatedPrincipal principal, DeviceResetRequest req) {
        String reason = (req != null && req.reason() != null && !req.reason().isBlank())
                ? req.reason().trim()
                : "Đổi thiết bị cá nhân";

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "DEVICE_RESET_REQUESTED", "USER_DEVICE",
                principal.userId().toString(), "SUCCESS", Map.of("reason", reason)
        );

        List<UserAccount> approvers = store.findUsersByTenant(principal.tenantId()).stream()
                .filter(UserAccount::active)
                .filter(u -> !u.id().equals(principal.userId()))
                .filter(u -> IdentityAccessPolicy.canApproveBranchDecision(u.role(), u.defaultBranchId(), principal.defaultBranchId()))
                .toList();

        for (UserAccount approver : approvers) {
            auditNotification.sendNotification(
                    principal.tenantId(), approver.id(), "DEVICE_RESET_REQUEST",
                    "Yêu cầu đặt lại thiết bị chấm công",
                    "Nhân sự " + principal.email() + " yêu cầu gỡ liên kết thiết bị cũ. Lý do: " + reason
            );
        }

        return Map.of("status", "PENDING", "reason", reason);
    }

    @Transactional
    public Map<String, Object> approveReset(AuthenticatedPrincipal principal, UUID targetUserId) {
        if (!principal.hasAnyRole("OWNER", "ADMIN", "MANAGER")) {
            throw AppException.forbidden("FORBIDDEN", "Tài khoản không có quyền duyệt đặt lại thiết bị.");
        }
        UserAccount target = store.findUserById(principal.tenantId(), targetUserId)
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy nhân sự."));

        if (!IdentityAccessPolicy.canApproveBranchDecision(principal.role(), principal.defaultBranchId(), target.defaultBranchId())) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền duyệt thiết bị cho nhân sự chi nhánh khác.");
        }

        Instant now = Instant.now(clock);
        int revokedDevices = store.revokeAllActiveDevices(principal.tenantId(), targetUserId, now);
        int revokedTokens = store.revokeAllActiveRefreshTokens(principal.tenantId(), targetUserId);

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "DEVICE_RESET_APPROVED", "USER_DEVICE",
                targetUserId.toString(), "SUCCESS",
                Map.of("revokedDevices", revokedDevices, "revokedSessions", revokedTokens)
        );
        auditNotification.sendNotification(
                principal.tenantId(), targetUserId, "DEVICE_RESET_APPROVED",
                "Thiết bị chấm công đã được đặt lại",
                "Quản lý đã duyệt đặt lại thiết bị. Bạn có thể đăng nhập trên điện thoại mới ngay bây giờ."
        );

        return Map.of(
                "userId", targetUserId.toString(),
                "revokedDevices", revokedDevices,
                "revokedSessions", revokedTokens
        );
    }
}
