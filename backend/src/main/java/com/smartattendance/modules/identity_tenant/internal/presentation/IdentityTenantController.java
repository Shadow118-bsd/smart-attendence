package com.smartattendance.modules.identity_tenant.internal.presentation;

import com.smartattendance.modules.identity_tenant.internal.application.AuthService;
import com.smartattendance.modules.identity_tenant.internal.application.BranchInviteService;
import com.smartattendance.modules.identity_tenant.internal.application.DeviceBindingService;
import com.smartattendance.modules.identity_tenant.internal.application.OrganizationBranchService;
import com.smartattendance.modules.identity_tenant.internal.application.UserManagementService;
import com.smartattendance.modules.identity_tenant.internal.presentation.IdentityDtos.*;
import com.smartattendance.shared.ApiEnvelope;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Profile("!dev-stub")
public class IdentityTenantController {

    private final AuthService authService;
    private final OrganizationBranchService orgBranchService;
    private final UserManagementService userService;
    private final DeviceBindingService deviceService;
    private final BranchInviteService inviteService;

    public IdentityTenantController(
            AuthService authService,
            OrganizationBranchService orgBranchService,
            UserManagementService userService,
            DeviceBindingService deviceService,
            BranchInviteService inviteService
    ) {
        this.authService = authService;
        this.orgBranchService = orgBranchService;
        this.userService = userService;
        this.deviceService = deviceService;
        this.inviteService = inviteService;
    }

    @PostMapping("/organizations/onboarding")
    public ResponseEntity<ApiEnvelope<LoginData>> onboard(@Valid @RequestBody OnboardingRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(orgBranchService.onboard(req), "live"));
    }

    @PostMapping("/auth/login")
    public ResponseEntity<ApiEnvelope<LoginData>> login(
            @Valid @RequestBody LoginRequest req,
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(authService.login(req, deviceId), "live"));
    }

    @PostMapping("/auth/join-by-code")
    public ResponseEntity<ApiEnvelope<JoinByCodeResponseDto>> joinByCode(
            @Valid @RequestBody JoinByCodeRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(inviteService.joinByCode(req), "live"));
    }

    @PostMapping("/auth/refresh")
    public ResponseEntity<ApiEnvelope<RefreshData>> refresh(@Valid @RequestBody RefreshRequest req) {
        return ResponseEntity.ok(ApiEnvelope.ok(authService.refresh(req), "live"));
    }

    @PostMapping("/auth/logout")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> logout(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestBody(required = false) RefreshRequest req
    ) {
        authService.logout(principal, req != null ? req.refreshToken() : null);
        return ResponseEntity.ok(ApiEnvelope.ok(Map.of("loggedOut", true), "live"));
    }

    @PostMapping("/auth/change-password")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> changePassword(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest req
    ) {
        authService.changePassword(principal, req);
        return ResponseEntity.ok(ApiEnvelope.ok(Map.of("changed", true), "live"));
    }

    @GetMapping("/organizations/mode")
    public ResponseEntity<ApiEnvelope<OrganizationModeDto>> getOrgMode(
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(orgBranchService.getOrgMode(principal), "live"));
    }

    @PutMapping("/organizations/mode")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<ApiEnvelope<OrganizationModeDto>> updateOrgMode(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody OrgModeRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(orgBranchService.updateOrgMode(principal, req), "live"));
    }

    @GetMapping("/branches")
    public ResponseEntity<ApiEnvelope<List<BranchDto>>> listBranches(
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(orgBranchService.listBranches(principal), "live"));
    }

    @PostMapping("/branches")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    public ResponseEntity<ApiEnvelope<BranchDto>> createBranch(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody CreateBranchRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(orgBranchService.createBranch(principal, req), "live"));
    }

    @PutMapping("/branches/{branchId}/location-wifi")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','MANAGER')")
    public ResponseEntity<ApiEnvelope<BranchDto>> updateBranchLocationWifi(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID branchId,
            @Valid @RequestBody BranchLocationWifiRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                orgBranchService.updateBranchLocationWifi(principal, branchId, req), "live"
        ));
    }

    @PutMapping("/branches/{branchId}/temp-out-policy")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    public ResponseEntity<ApiEnvelope<BranchDto>> updateBranchTempOutPolicy(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID branchId,
            @Valid @RequestBody BranchTempOutPolicyRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                orgBranchService.updateBranchTempOutPolicy(principal, branchId, req), "live"
        ));
    }

    @PostMapping("/branches/{branchId}/invites")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<BranchInviteDto>> createBranchInvite(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID branchId,
            @RequestBody(required = false) CreateBranchInviteRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(inviteService.createInvite(principal, branchId, req), "live"));
    }

    @GetMapping("/branches/invites")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<List<BranchInviteDto>>> listBranchInvites(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) UUID branchId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(inviteService.listInvites(principal, branchId), "live"));
    }

    @PostMapping("/branches/invites/{inviteId}/revoke")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<BranchInviteDto>> revokeBranchInvite(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID inviteId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(inviteService.revokeInvite(principal, inviteId), "live"));
    }

    @GetMapping("/branches/join-requests")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<List<MemberJoinLogDto>>> listJoinRequests(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(inviteService.listJoinRequests(principal, branchId, status), "live"));
    }

    @PostMapping("/branches/join-requests/{joinLogId}/decision")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<MemberJoinLogDto>> decideJoinRequest(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID joinLogId,
            @Valid @RequestBody DecideJoinRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(inviteService.decideJoinRequest(principal, joinLogId, req), "live"));
    }

    @PostMapping("/users/{userId}/unlink-branch")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<MemberJoinLogDto>> unlinkBranchMember(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID userId,
            @Valid @RequestBody UnlinkBranchRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(inviteService.unlinkBranchMember(principal, userId, req), "live"));
    }

    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','ACCOUNTANT','MANAGER')")
    public ResponseEntity<ApiEnvelope<List<ManagedUserDto>>> listUsers(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) Integer limit
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                userService.listUsers(principal, role, branchId, limit), "live"
        ));
    }

    @PostMapping("/users")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR')")
    public ResponseEntity<ApiEnvelope<ManagedUserDto>> createUser(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody CreateUserRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(userService.createUser(principal, req), "live"));
    }

    @PutMapping("/users/{userId}/access")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR')")
    public ResponseEntity<ApiEnvelope<ManagedUserDto>> updateUserAccess(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserAccessRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                userService.updateUserAccess(principal, userId, req), "live"
        ));
    }

    @PutMapping("/users/{userId}/pay-rate")
    @PreAuthorize("hasAnyRole('OWNER','HR','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<ManagedUserDto>> updateUserPayRate(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdatePayRateRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                userService.updatePayRate(principal, userId, req), "live"
        ));
    }

    @GetMapping({"/users/me", "/users/me/profile"})
    public ResponseEntity<ApiEnvelope<UserProfileDetailDto>> getMyProfile(
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(userService.getProfile(principal), "live"));
    }

    @GetMapping("/directory/employees")
    public ResponseEntity<ApiEnvelope<List<DirectoryEmployeeDto>>> listDirectory(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Integer limit
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                userService.listDirectory(principal, query, limit), "live"
        ));
    }

    @PostMapping("/devices/reset-request")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> requestDeviceReset(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestBody(required = false) DeviceResetRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(deviceService.requestReset(principal, req), "live"));
    }

    @PostMapping("/devices/{userId}/approve-reset")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','MANAGER')")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> approveDeviceReset(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID userId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(deviceService.approveReset(principal, userId), "live"));
    }
}
