package com.smartattendance.modules.scheduling.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ShiftTemplateJpaRepository extends JpaRepository<ShiftTemplateJpaEntity, UUID> {
    Optional<ShiftTemplateJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
    List<ShiftTemplateJpaEntity> findByTenantIdOrderByCreatedAtAsc(UUID tenantId);
    List<ShiftTemplateJpaEntity> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);
}
