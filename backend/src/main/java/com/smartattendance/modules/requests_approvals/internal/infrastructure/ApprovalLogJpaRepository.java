package com.smartattendance.modules.requests_approvals.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface ApprovalLogJpaRepository extends JpaRepository<ApprovalLogJpaEntity, UUID> {
    List<ApprovalLogJpaEntity> findByTenantIdAndRequestIdInOrderByDecidedAtDesc(UUID tenantId, Collection<UUID> requestIds);
}
