package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface UserJpaRepository extends JpaRepository<UserJpaEntity, UUID> {
    Optional<UserJpaEntity> findFirstByEmailIgnoreCase(String email);
    Optional<UserJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
    boolean existsByTenantIdAndEmailIgnoreCase(UUID tenantId, String email);
    List<UserJpaEntity> findByTenantIdOrderByEmployeeCodeAsc(UUID tenantId);
    List<UserJpaEntity> findByTenantIdAndDefaultBranchIdOrderByEmployeeCodeAsc(UUID tenantId, UUID defaultBranchId);
    List<UserJpaEntity> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);
    List<UserJpaEntity> findByTenantIdAndDefaultBranchIdAndActiveTrue(UUID tenantId, UUID defaultBranchId);
    long countByTenantId(UUID tenantId);
}
