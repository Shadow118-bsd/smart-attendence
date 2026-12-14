package com.smartattendance.modules.audit_notifications.internal.application;

import com.smartattendance.modules.audit_notifications.contracts.AuditLogEntryDto;
import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.audit_notifications.contracts.NotificationDto;
import com.smartattendance.modules.audit_notifications.internal.application.port.AuditNotificationStorePort;
import com.smartattendance.modules.audit_notifications.internal.domain.AuditRecord;
import com.smartattendance.modules.audit_notifications.internal.domain.UserNotification;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Implements: BR-006 (Immutable 6-Field Audit Trail), REQ-LOG-02, REQ-LOG-03, M3 deduplicated notices.
 */
@Service
@Profile("!dev-stub")
public class AuditNotificationService implements AuditNotificationPort {

    private static final int MAX_AUDIT_LIMIT = 200;
    private static final int MAX_NOTIFICATION_LIMIT = 100;
    private static final DateTimeFormatter TIME_LABEL_FMT = DateTimeFormatter.ofPattern("HH:mm • dd/MM")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final AuditNotificationStorePort storePort;
    private final Clock clock;

    public AuditNotificationService(AuditNotificationStorePort storePort, Clock clock) {
        this.storePort = storePort;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void recordAudit(
            UUID tenantId, UUID actorId, String action, String resourceType,
            String resourceId, String result, Map<String, Object> context
    ) {
        recordAuditAt(tenantId, actorId, action, resourceType, resourceId, Instant.now(clock), result, context);
    }

    @Override
    @Transactional
    public void recordAuditAt(
            UUID tenantId, UUID actorId, String action, String resourceType,
            String resourceId, Instant timestamp, String result, Map<String, Object> context
    ) {
        Instant ts = timestamp != null ? timestamp : Instant.now(clock);
        AuditRecord record = AuditRecord.create(
                TimeOrderedUuid.create(ts), tenantId, actorId, action, resourceType, resourceId, result, context, ts
        );
        storePort.appendAuditRecord(record);
    }

    @Override
    @Transactional
    public void sendNotification(UUID tenantId, UUID userId, String type, String title, String body) {
        Instant now = Instant.now(clock);
        UserNotification n = UserNotification.create(
                TimeOrderedUuid.create(now), tenantId, userId, type, title, body, null, null, now
        );
        storePort.saveNotification(n);
    }

    @Override
    @Transactional
    public void sendDeduplicatedNotification(
            UUID tenantId, UUID userId, String type, String title, String body,
            String referenceId, String dedupeKey
    ) {
        if (dedupeKey != null && !dedupeKey.isBlank()
                && storePort.existsNotificationByDedupeKey(tenantId, userId, dedupeKey)) {
            return;
        }
        Instant now = Instant.now(clock);
        UserNotification n = UserNotification.create(
                TimeOrderedUuid.create(now), tenantId, userId, type, title, body, referenceId, dedupeKey, now
        );
        storePort.saveNotification(n);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Instant> findFirstNotificationTime(UUID tenantId, UUID userId, String type, String referenceId) {
        return storePort.findEarliestNotificationTime(tenantId, userId, type, referenceId);
    }

    @Transactional(readOnly = true)
    public List<AuditLogEntryDto> listRecentAuditLogs(UUID tenantId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_AUDIT_LIMIT));
        return storePort.findRecentAuditRecords(tenantId, safeLimit).stream()
                .map(e -> new AuditLogEntryDto(
                        e.id(), e.actorId(), e.action(), e.resourceType(),
                        e.resourceId(), e.result(), e.context(), e.createdAt()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<NotificationDto> listUserNotifications(UUID tenantId, UUID userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_NOTIFICATION_LIMIT));
        return storePort.findUserNotifications(tenantId, userId, safeLimit).stream()
                .map(n -> new NotificationDto(
                        n.id().toString(), n.type(), n.title(), n.body(),
                        TIME_LABEL_FMT.format(n.createdAt()), n.readAt() == null,
                        n.referenceId() != null ? n.referenceId() : n.id().toString()
                ))
                .toList();
    }

    @Transactional
    public int markAllNotificationsRead(UUID tenantId, UUID userId) {
        return storePort.markAllNotificationsRead(tenantId, userId, Instant.now(clock));
    }
}
