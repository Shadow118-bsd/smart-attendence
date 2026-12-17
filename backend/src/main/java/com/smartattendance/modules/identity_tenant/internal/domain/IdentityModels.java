package com.smartattendance.modules.identity_tenant.internal.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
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
            boolean emergencyGpsOnlyMode, String branchType, LocalTime closingTime,
            Integer maxTempOutCount, Integer maxTempOutMinutes,
            Instant createdAt, Instant updatedAt
    ) {
        public Branch(
                UUID id, UUID tenantId, String name, String address,
                double latitude, double longitude, int geofenceRadiusMeters,
                boolean emergencyGpsOnlyMode, String branchType, LocalTime closingTime,
                Instant createdAt, Instant updatedAt
        ) {
            this(id, tenantId, name, address, latitude, longitude, geofenceRadiusMeters,
                    emergencyGpsOnlyMode, branchType, closingTime, 2, 15, createdAt, updatedAt);
        }
    }

    public record UserAccount(
            UUID id, UUID tenantId, UUID defaultBranchId, String employeeCode,
            String fullName, String email, String passwordHash, String role,
            String employmentType, boolean active,
            boolean branchLocked, String joinStatus, BigDecimal hourlyRate, String jobTitle,
            Instant createdAt, Instant updatedAt
    ) {}

    public record UserDevice(
            UUID id, UUID tenantId, UUID userId, String deviceId, String deviceName,
            String publicKeySpki, String status, Instant boundAt, Instant revokedAt
    ) {}

    public record RefreshTokenRecord(
            UUID id, UUID tenantId, UUID userId, String tokenHash,
            Instant expiresAt, boolean revoked, Instant createdAt
    ) {}

    public record BranchInvite(
            UUID id, UUID tenantId, UUID branchId, String code, UUID createdBy,
            boolean requiresApproval, Instant expiresAt, Instant revokedAt,
            String status, Instant createdAt
    ) {}

    public record MemberJoinLog(
            UUID id, UUID tenantId, UUID userId, UUID branchId, String inviteCode,
            UUID invitedBy, UUID approvedBy, String status, Instant joinedAt,
            Instant unlinkedAt, UUID unlinkedBy, String reason
    ) {}
}
