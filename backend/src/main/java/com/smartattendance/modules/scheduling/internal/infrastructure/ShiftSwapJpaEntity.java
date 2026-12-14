package com.smartattendance.modules.scheduling.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "shift_swaps")
class ShiftSwapJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "work_shift_id", nullable = false)
    private UUID workShiftId;

    @Column(name = "requester_id", nullable = false)
    private UUID requesterId;

    @Column(name = "target_user_id")
    private UUID targetUserId;

    @Column(name = "reason", nullable = false, columnDefinition = "TEXT")
    private String reason;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ShiftSwapJpaEntity() {}

    ShiftSwapJpaEntity(
            UUID id, UUID tenantId, UUID workShiftId, UUID requesterId,
            UUID targetUserId, String reason, String status, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.workShiftId = workShiftId;
        this.requesterId = requesterId;
        this.targetUserId = targetUserId;
        this.reason = reason;
        this.status = status;
        this.createdAt = createdAt;
    }

    UUID getId() { return id; }
    UUID getTenantId() { return tenantId; }
    UUID getWorkShiftId() { return workShiftId; }
    UUID getRequesterId() { return requesterId; }
    UUID getTargetUserId() { return targetUserId; }
    String getReason() { return reason; }
    String getStatus() { return status; }
    long getVersion() { return version; }
    Instant getCreatedAt() { return createdAt; }

    void setStatus(String status) { this.status = status; }
}
