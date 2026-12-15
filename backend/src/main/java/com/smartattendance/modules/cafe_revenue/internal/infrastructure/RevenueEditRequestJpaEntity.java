package com.smartattendance.modules.cafe_revenue.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "revenue_edit_requests")
class RevenueEditRequestJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "revenue_id", nullable = false, updatable = false)
    private UUID revenueId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private UUID requestedBy;

    @Column(name = "proposed_revenue", nullable = false, precision = 16, scale = 2)
    private BigDecimal proposedRevenue;

    @Column(name = "proposed_order_count", nullable = false)
    private int proposedOrderCount;

    @Column(name = "reason", nullable = false, columnDefinition = "text")
    private String reason;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decision_note", columnDefinition = "text")
    private String decisionNote;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RevenueEditRequestJpaEntity() {}

    RevenueEditRequestJpaEntity(
            UUID id, UUID tenantId, UUID revenueId, UUID branchId, UUID requestedBy,
            BigDecimal proposedRevenue, int proposedOrderCount, String reason,
            String status, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.revenueId = revenueId;
        this.branchId = branchId;
        this.requestedBy = requestedBy;
        this.proposedRevenue = proposedRevenue;
        this.proposedOrderCount = proposedOrderCount;
        this.reason = reason;
        this.status = status;
        this.createdAt = createdAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getRevenueId() { return revenueId; }
    UUID getBranchId() { return branchId; }
    UUID getRequestedBy() { return requestedBy; }
    BigDecimal getProposedRevenue() { return proposedRevenue; }
    int getProposedOrderCount() { return proposedOrderCount; }
    String getReason() { return reason; }
    String getStatus() { return status; }
    UUID getDecidedBy() { return decidedBy; }
    String getDecisionNote() { return decisionNote; }
    Instant getDecidedAt() { return decidedAt; }
    long getVersion() { return version; }
    Instant getCreatedAt() { return createdAt; }

    void decide(String nextStatus, UUID decidedBy, String decisionNote, Instant now) {
        this.status = nextStatus;
        this.decidedBy = decidedBy;
        this.decisionNote = decisionNote;
        this.decidedAt = now;
    }
}
