package com.smartattendance.modules.cafe_revenue.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface RevenueChangeLogJpaRepository extends JpaRepository<RevenueChangeLogJpaEntity, UUID> {
    List<RevenueChangeLogJpaEntity> findByTenantIdAndRevenueIdOrderByCreatedAtDesc(UUID tenantId, UUID revenueId);
}
