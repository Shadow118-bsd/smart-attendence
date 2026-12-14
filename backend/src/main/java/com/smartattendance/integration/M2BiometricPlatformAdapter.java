package com.smartattendance.integration;

import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.biometrics.contracts.BiometricPlatformPort;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.security.core.Authentication;

import java.security.Principal;
import java.security.interfaces.ECPublicKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Composition-root adapter bridging M3 BiometricPlatformPort to M2 identity_tenant & audit_notifications contracts.
 */
class M2BiometricPlatformAdapter implements BiometricPlatformPort {

    private final TenantIdentityPort identityPort;
    private final AuditNotificationPort auditNotification;

    M2BiometricPlatformAdapter(TenantIdentityPort identityPort, AuditNotificationPort auditNotification) {
        this.identityPort = identityPort;
        this.auditNotification = auditNotification;
    }

    @Override
    public Optional<Actor> authenticatedActor(Principal principal) {
        if (principal instanceof AuthenticatedPrincipal ap) {
            return Optional.of(new Actor(ap.tenantId(), ap.userId()));
        }
        if (principal instanceof Authentication auth && auth.getPrincipal() instanceof AuthenticatedPrincipal ap) {
            return Optional.of(new Actor(ap.tenantId(), ap.userId()));
        }
        return Optional.empty();
    }

    @Override
    public Optional<ECPublicKey> activeDeviceKey(UUID tenantId, UUID userId, UUID deviceId) {
        if (tenantId == null || userId == null || deviceId == null) {
            return Optional.empty();
        }
        return identityPort.findActiveDevicePublicKey(tenantId, userId, deviceId.toString());
    }

    @Override
    public boolean canApproveReenrollment(UUID tenantId, UUID approverId, UUID userId) {
        return identityPort.canApproveForUser(tenantId, approverId, userId);
    }

    @Override
    public void appendAudit(UUID tenantId, AuditEntry entry) {
        String resourceType = (entry.action() != null && entry.action().startsWith("FACE"))
                ? "FACE_PROFILE"
                : "ATTENDANCE";
        Map<String, Object> ctx = new LinkedHashMap<>();
        if (entry.context() != null) {
            ctx.putAll(entry.context());
        }
        auditNotification.recordAuditAt(
                tenantId,
                entry.actor(),
                entry.action(),
                resourceType,
                entry.resource() != null ? entry.resource().toString() : tenantId.toString(),
                entry.timestamp(),
                entry.result(),
                ctx
        );
    }
}
