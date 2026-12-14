package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

interface OrganizationJpaRepository extends JpaRepository<OrganizationJpaEntity, UUID> {
    @Query("SELECT o.id FROM OrganizationJpaEntity o ORDER BY o.createdAt ASC")
    List<UUID> findAllIds();
}
