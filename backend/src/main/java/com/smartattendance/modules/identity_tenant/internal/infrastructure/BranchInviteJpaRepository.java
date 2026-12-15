package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface BranchInviteJpaRepository extends JpaRepository<BranchInviteJpaEntity, UUID> {
    Optional<BranchInviteJpaEntity> findByCodeIgnoreCase(String code);
    Optional<BranchInviteJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
    List<BranchInviteJpaEntity> findByTenantIdAndBranchIdOrderByCreatedAtDesc(UUID tenantId, UUID branchId);
    List<BranchInviteJpaEntity> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
