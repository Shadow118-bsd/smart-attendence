package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "branch_invites")
public class BranchInviteJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @Column(name = "code", nullable = false, length = 24, unique = true)
    private String code;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "requires_approval", nullable = false)
    private boolean requiresApproval;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected BranchInviteJpaEntity() {}

    public BranchInviteJpaEntity(
            UUID id, UUID tenantId, UUID branchId, String code, UUID createdBy,
            boolean requiresApproval, Instant expiresAt, String status, Instant createdAt
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.code = code;
        this.createdBy = createdBy;
        this.requiresApproval = requiresApproval;
        this.expiresAt = expiresAt;
        this.status = status;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getBranchId() { return branchId; }
    public String getCode() { return code; }
    public UUID getCreatedBy() { return createdBy; }
    public boolean isRequiresApproval() { return requiresApproval; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }

    public void revoke(Instant now) {
        this.status = "REVOKED";
        this.revokedAt = now;
    }

    public void markExpired() {
        if ("ACTIVE".equals(this.status)) {
            this.status = "EXPIRED";
        }
    }
}
