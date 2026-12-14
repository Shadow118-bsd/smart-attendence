package com.smartattendance.modules.audit_notifications.internal.infrastructure;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationJpaRepository extends JpaRepository<NotificationJpaEntity, UUID> {

    List<NotificationJpaEntity> findByTenantIdAndUserIdOrderByCreatedAtDesc(UUID tenantId, UUID userId, Pageable pageable);

    boolean existsByTenantIdAndUserIdAndDedupeKey(UUID tenantId, UUID userId, String dedupeKey);

    Optional<NotificationJpaEntity> findFirstByTenantIdAndUserIdAndTypeAndReferenceIdOrderByCreatedAtAsc(
            UUID tenantId, UUID userId, String type, String referenceId);

    @Modifying
    @Query("UPDATE NotificationJpaEntity n SET n.readAt = :now WHERE n.tenantId = :tenantId AND n.userId = :userId AND n.readAt IS NULL")
    int markAllRead(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId, @Param("now") Instant now);
}
