package com.smartattendance.modules.requests_approvals.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "approval_logs")
class ApprovalLogJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;

    @Column(name = "approver_id", nullable = false, updatable = false)
    private UUID approverId;

    @Column(name = "decision", nullable = false, length = 20, updatable = false)
    private String decision;

    @Column(name = "comment", columnDefinition = "TEXT", updatable = false)
    private String comment;

    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;

    protected ApprovalLogJpaEntity() {}

    ApprovalLogJpaEntity(
            UUID id, UUID tenantId, UUID requestId, UUID approverId,
            String decision, String comment, Instant decidedAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.requestId = requestId;
        this.approverId = approverId;
        this.decision = decision;
        this.comment = comment;
        this.decidedAt = decidedAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getRequestId() { return requestId; }
    UUID getApproverId() { return approverId; }
    String getDecision() { return decision; }
    String getComment() { return comment; }
    Instant getDecidedAt() { return decidedAt; }
}
