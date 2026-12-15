package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface MemberJoinLogJpaRepository extends JpaRepository<MemberJoinLogJpaEntity, UUID> {
    Optional<MemberJoinLogJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
    List<MemberJoinLogJpaEntity> findByTenantIdOrderByJoinedAtDesc(UUID tenantId);
    List<MemberJoinLogJpaEntity> findByTenantIdAndBranchIdOrderByJoinedAtDesc(UUID tenantId, UUID branchId);
    List<MemberJoinLogJpaEntity> findByTenantIdAndStatusOrderByJoinedAtDesc(UUID tenantId, String status);
    List<MemberJoinLogJpaEntity> findByTenantIdAndBranchIdAndStatusOrderByJoinedAtDesc(UUID tenantId, UUID branchId, String status);
}
