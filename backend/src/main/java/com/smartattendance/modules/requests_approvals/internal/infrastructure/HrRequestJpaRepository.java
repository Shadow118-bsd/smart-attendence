package com.smartattendance.modules.requests_approvals.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface HrRequestJpaRepository extends JpaRepository<HrRequestJpaEntity, UUID> {
    Optional<HrRequestJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
    boolean existsByTenantIdAndDedupeKey(UUID tenantId, String dedupeKey);
    List<HrRequestJpaEntity> findByTenantIdAndUserIdOrderByCreatedAtDesc(UUID tenantId, UUID userId);
    List<HrRequestJpaEntity> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String status);
    List<HrRequestJpaEntity> findByTenantIdAndStatusAndCreatedAtBetweenOrderByCreatedAtAsc(
            UUID tenantId, String status, Instant from, Instant to
    );
    List<HrRequestJpaEntity> findByTenantIdAndUserIdAndRequestTypeAndStatus(
            UUID tenantId, UUID userId, String requestType, String status
    );
    List<HrRequestJpaEntity> findByTenantIdAndStatusAndRequestTypeInOrderByCreatedAtDesc(
            UUID tenantId, String status, java.util.Collection<String> requestTypes
    );
}
