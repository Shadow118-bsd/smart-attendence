package com.smartattendance.modules.requests_approvals.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "evidence_attachments")
class EvidenceAttachmentJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "media_type", nullable = false, length = 20, updatable = false)
    private String mediaType;

    @Column(name = "file_name", nullable = false, length = 200, updatable = false)
    private String fileName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected EvidenceAttachmentJpaEntity() {}

    EvidenceAttachmentJpaEntity(
            UUID id, UUID tenantId, UUID userId, String mediaType, String fileName, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.mediaType = mediaType;
        this.fileName = fileName;
        this.createdAt = createdAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getUserId() { return userId; }
    String getMediaType() { return mediaType; }
    String getFileName() { return fileName; }
    Instant getCreatedAt() { return createdAt; }
}
