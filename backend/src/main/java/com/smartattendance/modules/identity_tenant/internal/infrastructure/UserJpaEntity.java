package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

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

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserJpaEntity() {}

    public UserJpaEntity(
            UUID id, UUID tenantId, UUID defaultBranchId, String employeeCode,
            String fullName, String email, String passwordHash, String role,
            String employmentType, Instant now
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
        this.active = true;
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
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void updateAccess(String nextRole, String nextEmploymentType, UUID nextDefaultBranchId, Boolean nextActive, Instant now) {
        if (nextRole != null && !nextRole.isBlank()) this.role = nextRole;
        if (nextEmploymentType != null && !nextEmploymentType.isBlank()) this.employmentType = nextEmploymentType;
        if (nextDefaultBranchId != null) this.defaultBranchId = nextDefaultBranchId;
        if (nextActive != null) this.active = nextActive;
        this.updatedAt = now;
    }

    public void changePasswordHash(String newHash, Instant now) {
        this.passwordHash = newHash;
        this.updatedAt = now;
    }
}
