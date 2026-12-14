package com.smartattendance.modules.audit_notifications.internal.application.port;

import com.smartattendance.modules.audit_notifications.internal.domain.AuditRecord;
import com.smartattendance.modules.audit_notifications.internal.domain.UserNotification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AuditNotificationStorePort {

    void appendAuditRecord(AuditRecord record);

    List<AuditRecord> findRecentAuditRecords(UUID tenantId, int limit);

    void saveNotification(UserNotification notification);

    boolean existsNotificationByDedupeKey(UUID tenantId, UUID userId, String dedupeKey);

    Optional<Instant> findEarliestNotificationTime(UUID tenantId, UUID userId, String type, String referenceId);

    List<UserNotification> findUserNotifications(UUID tenantId, UUID userId, int limit);

    int markAllNotificationsRead(UUID tenantId, UUID userId, Instant readAt);
}
