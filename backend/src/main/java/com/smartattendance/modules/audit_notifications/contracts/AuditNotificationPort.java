package com.smartattendance.modules.audit_notifications.contracts;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Public contract for immutable 6-field Audit Trail (BR-006) and deduplicated notifications.
 */
public interface AuditNotificationPort {

    void recordAudit(
            UUID tenantId,
            UUID actorId,
            String action,
            String resourceType,
            String resourceId,
            String result,
            Map<String, Object> context
    );

    void recordAuditAt(
            UUID tenantId,
            UUID actorId,
            String action,
            String resourceType,
            String resourceId,
            Instant timestamp,
            String result,
            Map<String, Object> context
    );

    void sendNotification(
            UUID tenantId,
            UUID userId,
            String type,
            String title,
            String body
    );

    void sendDeduplicatedNotification(
            UUID tenantId,
            UUID userId,
            String type,
            String title,
            String body,
            String referenceId,
            String dedupeKey
    );

    Optional<Instant> findFirstNotificationTime(UUID tenantId, UUID userId, String type, String referenceId);
}
