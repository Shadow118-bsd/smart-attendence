package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface UserDeviceJpaRepository extends JpaRepository<UserDeviceJpaEntity, UUID> {
    List<UserDeviceJpaEntity> findByTenantIdAndUserIdAndStatus(UUID tenantId, UUID userId, String status);
    List<UserDeviceJpaEntity> findByTenantIdAndUserIdOrderByBoundAtDesc(UUID tenantId, UUID userId);
    Optional<UserDeviceJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
}
