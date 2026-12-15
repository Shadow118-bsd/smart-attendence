package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "member_join_logs")
public class MemberJoinLogJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @Column(name = "invite_code", length = 24)
    private String inviteCode;

    @Column(name = "invited_by")
    private UUID invitedBy;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    @Column(name = "unlinked_at")
    private Instant unlinkedAt;

    @Column(name = "unlinked_by")
    private UUID unlinkedBy;

    @Column(name = "reason", columnDefinition = "text")
    private String reason;

    protected MemberJoinLogJpaEntity() {}

    public MemberJoinLogJpaEntity(
            UUID id, UUID tenantId, UUID userId, UUID branchId, String inviteCode,
            UUID invitedBy, UUID approvedBy, String status, Instant joinedAt,
            Instant unlinkedAt, UUID unlinkedBy, String reason
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.userId = userId;
        this.branchId = branchId;
        this.inviteCode = inviteCode;
        this.invitedBy = invitedBy;
        this.approvedBy = approvedBy;
        this.status = status;
        this.joinedAt = joinedAt;
        this.unlinkedAt = unlinkedAt;
        this.unlinkedBy = unlinkedBy;
        this.reason = reason;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getUserId() { return userId; }
    public UUID getBranchId() { return branchId; }
    public String getInviteCode() { return inviteCode; }
    public UUID getInvitedBy() { return invitedBy; }
    public UUID getApprovedBy() { return approvedBy; }
    public String getStatus() { return status; }
    public Instant getJoinedAt() { return joinedAt; }
    public Instant getUnlinkedAt() { return unlinkedAt; }
    public UUID getUnlinkedBy() { return unlinkedBy; }
    public String getReason() { return reason; }

    public void decide(String nextStatus, UUID approverId, String reason) {
        this.status = nextStatus;
        this.approvedBy = approverId;
        if (reason != null && !reason.isBlank()) {
            this.reason = reason.trim();
        }
    }
}
