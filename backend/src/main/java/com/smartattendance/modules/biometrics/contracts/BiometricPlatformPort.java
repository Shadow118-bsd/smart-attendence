package com.smartattendance.modules.biometrics.contracts;

import java.security.Principal;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Inbound integration required from the identity and audit owners. */
public interface BiometricPlatformPort {
    Optional<Actor> authenticatedActor(Principal authenticatedPrincipal);

    /** Return the trusted P-256 key of the active binding only. Use the shared write transaction
     * when available to serialize with a device revocation. */
    Optional<ECPublicKey> activeDeviceKey(UUID tenantId, UUID userId, UUID deviceId);

    /** Allow OWNER/ADMIN in the tenant or MANAGER in the target user's assigned branch. */
    boolean canApproveReenrollment(UUID tenantId, UUID approverId, UUID userId);

    /** Append in the caller's database transaction. An audit failure must abort the write. */
    void appendAudit(UUID tenantId, AuditEntry entry);

    record Actor(UUID tenantId, UUID userId) {}

    record AuditEntry(UUID actor, String action, UUID resource, Instant timestamp,
                      String result, Map<String, String> context) {
        public AuditEntry { context=Map.copyOf(context); }
    }
}
