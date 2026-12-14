package com.smartattendance.modules.identity_tenant.internal.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Pure Java domain models for identity_tenant (0% Spring / JPA dependencies).
 */
public final class IdentityModels {

    private IdentityModels() {}

    public record Organization(
            UUID id, String name, String orgType, String timezone, Instant createdAt, Instant updatedAt
    ) {}

    public record Branch(
            UUID id, UUID tenantId, String name, String address,
            double latitude, double longitude, int geofenceRadiusMeters,
            boolean emergencyGpsOnlyMode, String branchType, Instant createdAt, Instant updatedAt
    ) {}

    public record UserAccount(
            UUID id, UUID tenantId, UUID defaultBranchId, String employeeCode,
            String fullName, String email, String passwordHash, String role,
            String employmentType, boolean active, Instant createdAt, Instant updatedAt
    ) {}

    public record UserDevice(
            UUID id, UUID tenantId, UUID userId, String deviceId, String deviceName,
            String publicKeySpki, String status, Instant boundAt, Instant revokedAt
    ) {}

    public record RefreshTokenRecord(
            UUID id, UUID tenantId, UUID userId, String tokenHash,
            Instant expiresAt, boolean revoked, Instant createdAt
    ) {}
}
