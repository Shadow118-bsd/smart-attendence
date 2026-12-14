package com.smartattendance.modules.scheduling.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface ShiftSwapJpaRepository extends JpaRepository<ShiftSwapJpaEntity, UUID> {
    Optional<ShiftSwapJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
}
