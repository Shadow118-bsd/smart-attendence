package com.smartattendance.modules.identity_tenant.internal.presentation;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public final class IdentityDtos {

    private IdentityDtos() {}

    public record LoginRequest(
            @NotBlank @Email String email,
            @NotBlank String password,
            String clientPlatform,
            @Size(max = 1024) String devicePublicKey
    ) {}

    public record RefreshRequest(@NotBlank String refreshToken) {}

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 128) String newPassword
    ) {}

    public record OnboardingRequest(
            @NotBlank @Size(max = 150) String organizationName,
            @NotBlank String orgType,
            @Size(max = 150) String branchName,
            String branchType,
            @NotBlank @Size(max = 150) String ownerName,
            @NotBlank @Email String ownerEmail,
            @NotBlank @Size(min = 6, max = 128) String ownerPassword,
            Boolean seedDemoData,
            String closingTime
    ) {}

    public record OrgModeRequest(
            @NotBlank String orgType,
            @Size(max = 150) String organizationName
    ) {}

    public record CreateBranchRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 300) String address,
            double latitude,
            double longitude,
            int geofenceRadiusMeters,
            String branchType,
            @Size(max = 50) List<String> approvedBssids,
            String closingTime
    ) {}

    public record BranchLocationWifiRequest(
            double latitude,
            double longitude,
            int geofenceRadiusMeters,
            @Size(max = 50) List<String> approvedBssids,
            String closingTime
    ) {}

    public record BranchTempOutPolicyRequest(
            Integer maxTempOutCount,
            Integer maxTempOutMinutes
    ) {}

    public record CreateUserRequest(
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email String email,
            @Size(min = 6, max = 128) String password,
            String role,
            String employmentType,
            String defaultBranchId,
            @DecimalMin("0") BigDecimal hourlyRate,
            @Size(max = 100) String jobTitle,
            Boolean branchLocked
    ) {}

    public record UpdateUserAccessRequest(
            String role,
            String employmentType,
            String defaultBranchId,
            Boolean active,
            Boolean branchLocked,
            @DecimalMin("0") BigDecimal hourlyRate,
            @Size(max = 100) String jobTitle
    ) {}

    public record UpdatePayRateRequest(
            String employmentType,
            @DecimalMin("0") BigDecimal hourlyRate
    ) {}

    public record DeviceResetRequest(String reason) {}

    public record CreateBranchInviteRequest(
            Boolean requiresApproval
    ) {}

    public record JoinByCodeRequest(
            @NotBlank @Size(max = 24) String inviteCode,
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 128) String password,
            @Size(max = 100) String jobTitle
    ) {}

    public record DecideJoinRequest(
            @NotBlank String decision,
            @Size(max = 500) String reason,
            @DecimalMin("0") BigDecimal hourlyRate,
            @Size(max = 100) String jobTitle
    ) {}

    public record UnlinkBranchRequest(
            @NotBlank @Size(max = 500) String reason,
            Boolean deactivateUser
    ) {}

    public record UserDto(
            String id, String employeeCode, String fullName, String email, String role, String employmentType
    ) {}

    public record ManagedUserDto(
            String id, String employeeCode, String fullName, String email, String role,
            String employmentType, String defaultBranchId, String defaultBranchName, boolean active,
            boolean branchLocked, String joinStatus, BigDecimal hourlyRate, String jobTitle,
            String displayNameWithTitle
    ) {}

    public record BranchDto(
            String id, String name, String address, double latitude, double longitude,
            int geofenceRadiusMeters, List<String> approvedBssids, String branchType, String closingTime,
            Integer maxTempOutCount, Integer maxTempOutMinutes
    ) {}

    public record LoginData(
            String accessToken, String refreshToken, UserDto user, List<BranchDto> assignedBranches, String orgType
    ) {}

    public record RefreshData(String accessToken, String refreshToken) {}

    public record OrganizationModeDto(String orgType, String organizationName, int activeBranchCount) {}

    public record UserProfileDetailDto(
            String id, String employeeCode, String fullName, String email, String role, String roleLabel,
            String employmentType, String orgType, String department, String workplaceName,
            String contractType, String payrollModeLabel, String joinDate, boolean faceEnrolled,
            String trustedDeviceName, double remainingLeaveDays, int linkedWifiCount, int geofenceRadiusMeters,
            BigDecimal hourlyRate, String jobTitle, String displayNameWithTitle, boolean branchLocked
    ) {}

    public record DirectoryEmployeeDto(
            String id, String initials, String fullName, String employeeCode, String roleTitle,
            String department, String workplace, String presenceStatus, String presenceLabel, String phoneNumber
    ) {}

    public record BranchInviteDto(
            String id, String branchId, String branchName, String code,
            String createdBy, String createdByName, boolean requiresApproval,
            String status, String expiresAt, String createdAt
    ) {}

    public record JoinByCodeResponseDto(
            String joinLogId, String joinStatus, String branchId, String branchName,
            String organizationName, String orgType, String message,
            String accessToken, String refreshToken, UserDto user, List<BranchDto> assignedBranches
    ) {}

    public record MemberJoinLogDto(
            String id, String userId, String fullName, String email, String jobTitle,
            String displayNameWithTitle, String branchId, String branchName,
            String inviteCode, String invitedBy, String invitedByName,
            String approvedBy, String approvedByName, String status,
            String joinedAt, String unlinkedAt, String unlinkedByName, String reason
    ) {}
}
