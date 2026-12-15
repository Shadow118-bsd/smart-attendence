package com.smartattendance.modules.cafe_revenue.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "branch_daily_revenues")
class BranchDailyRevenueJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "revenue_date", nullable = false, updatable = false)
    private LocalDate revenueDate;

    @Column(name = "total_revenue", nullable = false, precision = 16, scale = 2)
    private BigDecimal totalRevenue;

    @Column(name = "order_count", nullable = false)
    private int orderCount;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "alert_3d_sent", nullable = false)
    private boolean alert3dSent;

    @Column(name = "alert_7d_sent", nullable = false)
    private boolean alert7dSent;

    @Column(name = "note", columnDefinition = "text")
    private String note;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private UUID recordedBy;

    @Column(name = "locked_by")
    private UUID lockedBy;

    @Column(name = "locked_at")
    private Instant lockedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected BranchDailyRevenueJpaEntity() {}

    BranchDailyRevenueJpaEntity(
            UUID id, UUID tenantId, UUID branchId, LocalDate revenueDate,
            BigDecimal totalRevenue, int orderCount, String status,
            boolean alert3dSent, boolean alert7dSent, String note,
            UUID recordedBy, UUID lockedBy, Instant lockedAt, Instant createdAt, Instant updatedAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.revenueDate = revenueDate;
        this.totalRevenue = totalRevenue;
        this.orderCount = orderCount;
        this.status = status;
        this.alert3dSent = alert3dSent;
        this.alert7dSent = alert7dSent;
        this.note = note;
        this.recordedBy = recordedBy;
        this.lockedBy = lockedBy;
        this.lockedAt = lockedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getBranchId() { return branchId; }
    LocalDate getRevenueDate() { return revenueDate; }
    BigDecimal getTotalRevenue() { return totalRevenue; }
    int getOrderCount() { return orderCount; }
    String getStatus() { return status; }
    boolean isAlert3dSent() { return alert3dSent; }
    boolean isAlert7dSent() { return alert7dSent; }
    String getNote() { return note; }
    UUID getRecordedBy() { return recordedBy; }
    UUID getLockedBy() { return lockedBy; }
    Instant getLockedAt() { return lockedAt; }
    Instant getCreatedAt() { return createdAt; }
    Instant getUpdatedAt() { return updatedAt; }
    long getVersion() { return version; }

    void updateValues(BigDecimal totalRevenue, int orderCount, String note, Instant now) {
        this.totalRevenue = totalRevenue;
        this.orderCount = orderCount;
        if (note != null) this.note = note;
        this.updatedAt = now;
    }

    void lock(UUID lockedBy, Instant now) {
        this.status = "LOCKED";
        this.lockedBy = lockedBy;
        this.lockedAt = now;
        this.updatedAt = now;
    }

    void markAlerts(boolean alert3dSent, boolean alert7dSent, Instant now) {
        this.alert3dSent = this.alert3dSent || alert3dSent;
        this.alert7dSent = this.alert7dSent || alert7dSent;
        this.updatedAt = now;
    }
}
