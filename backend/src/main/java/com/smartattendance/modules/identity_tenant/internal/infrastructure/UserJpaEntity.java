package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class UserJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "default_branch_id")
    private UUID defaultBranchId;

    @Column(name = "employee_code", nullable = false, length = 50)
    private String employeeCode;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "email", nullable = false, length = 150)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "role", nullable = false, length = 30)
    private String role;

    @Column(name = "employment_type", nullable = false, length = 20)
    private String employmentType;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "branch_locked", nullable = false)
    private boolean branchLocked;

    @Column(name = "join_status", nullable = false, length = 20)
    private String joinStatus;

    @Column(name = "hourly_rate", precision = 14, scale = 2)
    private BigDecimal hourlyRate;

    @Column(name = "job_title", length = 100)
    private String jobTitle;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserJpaEntity() {}

    public UserJpaEntity(
            UUID id, UUID tenantId, UUID defaultBranchId, String employeeCode,
            String fullName, String email, String passwordHash, String role,
            String employmentType, boolean active, boolean branchLocked,
            String joinStatus, BigDecimal hourlyRate, String jobTitle, Instant now
    ) {
        this.id = id;
        this.tenantId = tenantId;
        this.defaultBranchId = defaultBranchId;
        this.employeeCode = employeeCode;
        this.fullName = fullName;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.employmentType = employmentType;
        this.active = active;
        this.branchLocked = branchLocked;
        this.joinStatus = (joinStatus == null || joinStatus.isBlank()) ? "APPROVED" : joinStatus;
        this.hourlyRate = hourlyRate;
        this.jobTitle = jobTitle;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() { return id; }
    public UUID getTenantId() { return tenantId; }
    public UUID getDefaultBranchId() { return defaultBranchId; }
    public String getEmployeeCode() { return employeeCode; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getRole() { return role; }
    public String getEmploymentType() { return employmentType; }
    public boolean isActive() { return active; }
    public boolean isBranchLocked() { return branchLocked; }
    public String getJoinStatus() { return joinStatus; }
    public BigDecimal getHourlyRate() { return hourlyRate; }
    public String getJobTitle() { return jobTitle; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void updateAccess(
            String nextRole,
            String nextEmploymentType,
            UUID nextDefaultBranchId,
            Boolean nextActive,
            Boolean nextBranchLocked,
            BigDecimal nextHourlyRate,
            String nextJobTitle,
            Instant now
    ) {
        if (nextRole != null && !nextRole.isBlank()) this.role = nextRole;
        if (nextEmploymentType != null && !nextEmploymentType.isBlank()) this.employmentType = nextEmploymentType;
        if (nextDefaultBranchId != null) this.defaultBranchId = nextDefaultBranchId;
        if (nextActive != null) this.active = nextActive;
        if (nextBranchLocked != null) this.branchLocked = nextBranchLocked;
        if (nextHourlyRate != null) this.hourlyRate = nextHourlyRate;
        if (nextJobTitle != null) this.jobTitle = nextJobTitle.isBlank() ? null : nextJobTitle.trim();
        this.updatedAt = now;
    }

    public void applyJoinState(
            UUID targetBranchId,
            boolean nextActive,
            boolean nextBranchLocked,
            String nextJoinStatus,
            BigDecimal nextHourlyRate,
            String nextJobTitle,
            Instant now
    ) {
        this.defaultBranchId = targetBranchId;
        this.active = nextActive;
        this.branchLocked = nextBranchLocked;
        this.joinStatus = nextJoinStatus;
        if (nextHourlyRate != null) this.hourlyRate = nextHourlyRate;
        if (nextJobTitle != null && !nextJobTitle.isBlank()) this.jobTitle = nextJobTitle.trim();
        this.updatedAt = now;
    }

    public void unlinkBranch(Boolean deactivateUser, Instant now) {
        this.branchLocked = false;
        this.defaultBranchId = null;
        if (Boolean.TRUE.equals(deactivateUser)) {
            this.active = false;
        }
        this.updatedAt = now;
    }

    public void changePasswordHash(String newHash, Instant now) {
        this.passwordHash = newHash;
        this.updatedAt = now;
    }
}
