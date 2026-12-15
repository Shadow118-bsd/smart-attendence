package com.smartattendance.modules.cafe_revenue.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface RevenueEditRequestJpaRepository extends JpaRepository<RevenueEditRequestJpaEntity, UUID> {
    Optional<RevenueEditRequestJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
    List<RevenueEditRequestJpaEntity> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
    List<RevenueEditRequestJpaEntity> findByTenantIdAndStatusOrderByCreatedAtDesc(UUID tenantId, String status);
}
