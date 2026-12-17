package com.smartattendance.modules.identity_tenant.internal.application;

import com.smartattendance.modules.identity_tenant.contracts.BranchSummaryDto;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.identity_tenant.internal.application.port.IdentityStorePort;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityAccessPolicy;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.Branch;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.Organization;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.UserAccount;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.UserDevice;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.interfaces.ECPublicKey;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Profile("!dev-stub")
@Transactional(readOnly = true)
public class TenantIdentityPortAdapter implements TenantIdentityPort {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final IdentityStorePort storePort;

    public TenantIdentityPortAdapter(IdentityStorePort storePort) {
        this.storePort = storePort;
    }

    @Override
    public Optional<UserIdentityDto> findUserById(UUID tenantId, UUID userId) {
        return storePort.findUserById(tenantId, userId).map(this::toUserIdentity);
    }

    @Override
    public Map<UUID, UserIdentityDto> findUsersByIds(UUID tenantId, Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) return Map.of();
        return storePort.findUsersByIds(tenantId, userIds).stream()
                .collect(Collectors.toMap(UserAccount::id, this::toUserIdentity));
    }

    @Override
    public List<UserIdentityDto> findActiveUsersByTenant(UUID tenantId) {
        return storePort.findUsersByTenant(tenantId).stream()
                .filter(UserAccount::active)
                .map(this::toUserIdentity)
                .toList();
    }

    @Override
    public List<UserIdentityDto> findActiveUsersByBranch(UUID tenantId, UUID branchId) {
        return storePort.findActiveUsersByBranch(tenantId, branchId).stream()
                .map(this::toUserIdentity).toList();
    }

    @Override
    public List<UserIdentityDto> findActiveUsersByRoles(UUID tenantId, Collection<String> roles) {
        if (roles == null || roles.isEmpty()) return List.of();
        Set<String> normalized = roles.stream()
                .filter(r -> r != null && !r.isBlank())
                .map(r -> r.trim().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
        if (normalized.isEmpty()) return List.of();
        return storePort.findUsersByTenant(tenantId).stream()
                .filter(UserAccount::active)
                .filter(u -> u.role() != null && normalized.contains(u.role().toUpperCase(Locale.ROOT)))
                .map(this::toUserIdentity)
                .toList();
    }

    @Override
    public List<UserIdentityDto> findActiveManagersInBranch(UUID tenantId, UUID branchId) {
        if (branchId == null) return List.of();
        return storePort.findActiveUsersByBranch(tenantId, branchId).stream()
                .filter(u -> "MANAGER".equalsIgnoreCase(u.role()))
                .map(this::toUserIdentity)
                .toList();
    }

    @Override
    public ZoneId findOrganizationZone(UUID tenantId) {
        return storePort.findOrganizationById(tenantId)
                .map(org -> {
                    if (org.timezone() == null || org.timezone().isBlank()) return DEFAULT_ZONE;
                    try {
                        return ZoneId.of(org.timezone().trim());
                    } catch (Exception ignored) {
                        return DEFAULT_ZONE;
                    }
                })
                .orElse(DEFAULT_ZONE);
    }

    @Override
    public String findOrganizationType(UUID tenantId) {
        return storePort.findOrganizationById(tenantId)
                .map(Organization::orgType)
                .orElse("HYBRID");
    }

    @Override
    public List<UserIdentityDto> findActiveBranchApprovers(UUID tenantId, UUID branchId) {
        return storePort.findUsersByTenant(tenantId).stream()
                .filter(UserAccount::active)
                .filter(u -> IdentityAccessPolicy.canApproveBranchDecision(u.role(), u.defaultBranchId(), branchId))
                .map(this::toUserIdentity)
                .toList();
    }

    @Override
    public Optional<BranchSummaryDto> findBranchById(UUID tenantId, UUID branchId) {
        return storePort.findBranchById(tenantId, branchId).map(b ->
                toBranchSummary(b, storePort.findActiveBssidsByBranch(tenantId, branchId)));
    }

    @Override
    public List<BranchSummaryDto> findBranchesByTenant(UUID tenantId) {
        List<Branch> branches = storePort.findBranchesByTenant(tenantId);
        if (branches.isEmpty()) return List.of();
        Map<UUID, List<String>> bssids = storePort.findActiveBssidsByBranches(
                tenantId, branches.stream().map(Branch::id).toList()
        );
        return branches.stream()
                .map(b -> toBranchSummary(b, bssids.getOrDefault(b.id(), List.of())))
                .toList();
    }

    @Override
    public List<UUID> findAllTenantIds() {
        return storePort.findAllOrganizationIds();
    }

    @Override
    public Optional<UUID> findSystemActorId(UUID tenantId) {
        List<UserAccount> users = storePort.findUsersByTenant(tenantId);
        return users.stream()
                .filter(u -> u.active() && "OWNER".equalsIgnoreCase(u.role()))
                .map(UserAccount::id)
                .findFirst()
                .or(() -> users.stream()
                        .filter(u -> u.active() && "ADMIN".equalsIgnoreCase(u.role()))
                        .map(UserAccount::id)
                        .findFirst())
                .or(() -> users.stream().filter(UserAccount::active).map(UserAccount::id).findFirst());
    }

    @Override
    public Optional<String> findActiveDeviceId(UUID tenantId, UUID userId) {
        return storePort.findActiveDevices(tenantId, userId).stream()
                .findFirst().map(UserDevice::deviceId);
    }

    @Override
    public Optional<ECPublicKey> findActiveDevicePublicKey(UUID tenantId, UUID userId, String deviceId) {
        if (deviceId == null || deviceId.isBlank()) return Optional.empty();
        return storePort.findActiveDevices(tenantId, userId).stream()
                .filter(d -> deviceId.equals(d.deviceId()))
                .findFirst()
                .flatMap(d -> IdentityAccessPolicy.parseEcP256PublicKey(d.publicKeySpki()));
    }

    @Override
    public boolean wasPreviousDeviceReplaced(UUID tenantId, UUID userId, String currentDeviceId) {
        if (currentDeviceId == null || currentDeviceId.isBlank()) return false;
        List<UserDevice> all = storePort.findAllDevices(tenantId, userId);
        boolean currentActive = all.stream()
                .anyMatch(d -> "ACTIVE".equals(d.status()) && currentDeviceId.equals(d.deviceId()));
        boolean hasRevokedOther = all.stream()
                .anyMatch(d -> "REVOKED".equals(d.status()) && !currentDeviceId.equals(d.deviceId()));
        return currentActive && hasRevokedOther;
    }

    @Override
    public boolean canAccessBranch(UUID tenantId, String role, UUID defaultBranchId, UUID targetBranchId) {
        if (targetBranchId == null || storePort.findBranchById(tenantId, targetBranchId).isEmpty()) return false;
        return IdentityAccessPolicy.canManagerAccessBranch(role, defaultBranchId, targetBranchId);
    }

    @Override
    public boolean canApproveForUser(UUID tenantId, UUID approverId, UUID targetUserId) {
        if (approverId == null || targetUserId == null || approverId.equals(targetUserId)) return false;
        UserAccount approver = storePort.findUserById(tenantId, approverId).filter(UserAccount::active).orElse(null);
        UserAccount target = storePort.findUserById(tenantId, targetUserId).orElse(null);
        if (approver == null || target == null) return false;
        return IdentityAccessPolicy.canApproveBranchDecision(approver.role(), approver.defaultBranchId(), target.defaultBranchId());
    }

    @Override
    public boolean canApproveInBranch(UUID tenantId, UUID approverId, UUID branchId) {
        if (approverId == null || branchId == null) return false;
        if (storePort.findBranchById(tenantId, branchId).isEmpty()) return false;
        UserAccount approver = storePort.findUserById(tenantId, approverId).filter(UserAccount::active).orElse(null);
        if (approver == null) return false;
        return IdentityAccessPolicy.canApproveBranchDecision(approver.role(), approver.defaultBranchId(), branchId);
    }

    private UserIdentityDto toUserIdentity(UserAccount u) {
        return new UserIdentityDto(
                u.id(), u.tenantId(), u.employeeCode(), u.fullName(),
                u.email(), u.role(), u.employmentType(), u.defaultBranchId(), u.active(),
                u.branchLocked(), u.joinStatus(), u.hourlyRate(), u.jobTitle()
        );
    }

    private BranchSummaryDto toBranchSummary(Branch b, List<String> bssids) {
        return new BranchSummaryDto(
                b.id(), b.tenantId(), b.name(), b.address(), b.branchType(),
                b.latitude(), b.longitude(), b.geofenceRadiusMeters(), b.emergencyGpsOnlyMode(),
                b.closingTime(), bssids, b.maxTempOutCount(), b.maxTempOutMinutes()
        );
    }
}
