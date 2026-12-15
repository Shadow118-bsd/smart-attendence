package com.smartattendance.modules.cafe_revenue.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "revenue_change_logs")
class RevenueChangeLogJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "revenue_id", nullable = false, updatable = false)
    private UUID revenueId;

    @Column(name = "action", nullable = false, length = 32, updatable = false)
    private String action;

    @Column(name = "old_value", precision = 16, scale = 2, updatable = false)
    private BigDecimal oldValue;

    @Column(name = "new_value", precision = 16, scale = 2, updatable = false)
    private BigDecimal newValue;

    @Column(name = "reason", columnDefinition = "text", updatable = false)
    private String reason;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    @Column(name = "approved_by", updatable = false)
    private UUID approvedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RevenueChangeLogJpaEntity() {}

    RevenueChangeLogJpaEntity(
            UUID id, UUID tenantId, UUID revenueId, String action,
            BigDecimal oldValue, BigDecimal newValue, String reason,
            UUID actorId, UUID approvedBy, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.revenueId = revenueId;
        this.action = action;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.reason = reason;
        this.actorId = actorId;
        this.approvedBy = approvedBy;
        this.createdAt = createdAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getRevenueId() { return revenueId; }
    String getAction() { return action; }
    BigDecimal getOldValue() { return oldValue; }
    BigDecimal getNewValue() { return newValue; }
    String getReason() { return reason; }
    UUID getActorId() { return actorId; }
    UUID getApprovedBy() { return approvedBy; }
    Instant getCreatedAt() { return createdAt; }
}
