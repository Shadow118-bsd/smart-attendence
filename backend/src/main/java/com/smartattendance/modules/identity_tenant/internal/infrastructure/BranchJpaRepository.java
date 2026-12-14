package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface BranchJpaRepository extends JpaRepository<BranchJpaEntity, UUID> {
    List<BranchJpaEntity> findByTenantIdOrderByCreatedAtAsc(UUID tenantId);
    Optional<BranchJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
    long countByTenantId(UUID tenantId);
}
