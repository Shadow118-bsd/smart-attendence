package com.smartattendance.modules.scheduling.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "work_shifts")
class WorkShiftJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "shift_template_id")
    private UUID shiftTemplateId;

    @Column(name = "split_group_id")
    private UUID splitGroupId;

    @Column(name = "assigned_position", length = 64)
    private String assignedPosition;

    @Column(name = "scheduled_start_at", nullable = false)
    private Instant scheduledStartAt;

    @Column(name = "scheduled_end_at", nullable = false)
    private Instant scheduledEndAt;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WorkShiftJpaEntity() {}

    WorkShiftJpaEntity(
            UUID id, UUID tenantId, UUID branchId, UUID userId, UUID shiftTemplateId,
            UUID splitGroupId, String assignedPosition,
            Instant scheduledStartAt, Instant scheduledEndAt, String status, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.userId = userId;
        this.shiftTemplateId = shiftTemplateId;
        this.splitGroupId = splitGroupId;
        this.assignedPosition = assignedPosition;
        this.scheduledStartAt = scheduledStartAt;
        this.scheduledEndAt = scheduledEndAt;
        this.status = status;
        this.createdAt = createdAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getBranchId() { return branchId; }
    UUID getUserId() { return userId; }
    UUID getShiftTemplateId() { return shiftTemplateId; }
    UUID getSplitGroupId() { return splitGroupId; }
    String getAssignedPosition() { return assignedPosition; }
    Instant getScheduledStartAt() { return scheduledStartAt; }
    Instant getScheduledEndAt() { return scheduledEndAt; }
    String getStatus() { return status; }
    long getVersion() { return version; }
    Instant getCreatedAt() { return createdAt; }

    void setUserId(UUID userId) { this.userId = userId; }
    void setStatus(String status) { this.status = status; }
}
