package com.smartattendance.modules.audit_notifications.internal.infrastructure;

import com.smartattendance.modules.audit_notifications.internal.application.port.AuditNotificationStorePort;
import com.smartattendance.modules.audit_notifications.internal.domain.AuditRecord;
import com.smartattendance.modules.audit_notifications.internal.domain.UserNotification;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@Profile("!dev-stub")
public class AuditNotificationPersistenceAdapter implements AuditNotificationStorePort {

    private final AuditLogJpaRepository auditLogRepo;
    private final NotificationJpaRepository notificationRepo;

    public AuditNotificationPersistenceAdapter(
            AuditLogJpaRepository auditLogRepo,
            NotificationJpaRepository notificationRepo
    ) {
        this.auditLogRepo = auditLogRepo;
        this.notificationRepo = notificationRepo;
    }

    @Override
    public void appendAuditRecord(AuditRecord record) {
        auditLogRepo.save(new AuditLogJpaEntity(
                record.id(), record.tenantId(), record.actorId(), record.action(),
                record.resourceType(), record.resourceId(), record.result(), record.context(), record.createdAt()
        ));
    }

    @Override
    public List<AuditRecord> findRecentAuditRecords(UUID tenantId, int limit) {
        return auditLogRepo.findByTenantIdOrderByCreatedAtDesc(tenantId, PageRequest.of(0, limit))
                .stream()
                .map(e -> new AuditRecord(
                        e.getId(), e.getTenantId(), e.getActorId(), e.getAction(),
                        e.getResourceType(), e.getResourceId(), e.getResult(), e.getContextJson(), e.getCreatedAt()
                ))
                .toList();
    }

    @Override
    public void saveNotification(UserNotification n) {
        notificationRepo.save(new NotificationJpaEntity(
                n.id(), n.tenantId(), n.userId(), n.type(), n.title(), n.body(),
                n.referenceId(), n.dedupeKey(), n.createdAt()
        ));
    }

    @Override
    public boolean existsNotificationByDedupeKey(UUID tenantId, UUID userId, String dedupeKey) {
        return notificationRepo.existsByTenantIdAndUserIdAndDedupeKey(tenantId, userId, dedupeKey);
    }

    @Override
    public Optional<Instant> findEarliestNotificationTime(UUID tenantId, UUID userId, String type, String referenceId) {
        return notificationRepo
                .findFirstByTenantIdAndUserIdAndTypeAndReferenceIdOrderByCreatedAtAsc(tenantId, userId, type, referenceId)
                .map(NotificationJpaEntity::getCreatedAt);
    }

    @Override
    public List<UserNotification> findUserNotifications(UUID tenantId, UUID userId, int limit) {
        return notificationRepo.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId, PageRequest.of(0, limit))
                .stream()
                .map(n -> new UserNotification(
                        n.getId(), n.getTenantId(), n.getUserId(), n.getType(), n.getTitle(), n.getBody(),
                        n.getReferenceId(), n.getDedupeKey(), n.getReadAt(), n.getCreatedAt()
                ))
                .toList();
    }

    @Override
    public int markAllNotificationsRead(UUID tenantId, UUID userId, Instant readAt) {
        return notificationRepo.markAllRead(tenantId, userId, readAt);
    }
}
