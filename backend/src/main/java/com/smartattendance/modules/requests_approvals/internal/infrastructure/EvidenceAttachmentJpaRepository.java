package com.smartattendance.modules.requests_approvals.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface EvidenceAttachmentJpaRepository extends JpaRepository<EvidenceAttachmentJpaEntity, UUID> {
    Optional<EvidenceAttachmentJpaEntity> findByTenantIdAndUserIdAndId(UUID tenantId, UUID userId, UUID id);
}
