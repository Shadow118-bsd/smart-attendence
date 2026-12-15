package com.smartattendance.modules.identity_tenant.contracts;

import java.security.interfaces.ECPublicKey;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Public contract exposed by identity_tenant to scheduling, requests_approvals,
 * cafe_revenue, and M2-M3 integration adapters.
 */
public interface TenantIdentityPort {

    Optional<UserIdentityDto> findUserById(UUID tenantId, UUID userId);

    Map<UUID, UserIdentityDto> findUsersByIds(UUID tenantId, Collection<UUID> userIds);

    List<UserIdentityDto> findActiveUsersByTenant(UUID tenantId);

    List<UserIdentityDto> findActiveUsersByBranch(UUID tenantId, UUID branchId);

    List<UserIdentityDto> findActiveUsersByRoles(UUID tenantId, Collection<String> roles);

    List<UserIdentityDto> findActiveManagersInBranch(UUID tenantId, UUID branchId);

    ZoneId findOrganizationZone(UUID tenantId);

    String findOrganizationType(UUID tenantId);

    List<UserIdentityDto> findActiveBranchApprovers(UUID tenantId, UUID branchId);

    Optional<BranchSummaryDto> findBranchById(UUID tenantId, UUID branchId);

    List<BranchSummaryDto> findBranchesByTenant(UUID tenantId);

    List<UUID> findAllTenantIds();

    Optional<UUID> findSystemActorId(UUID tenantId);

    Optional<String> findActiveDeviceId(UUID tenantId, UUID userId);

    Optional<ECPublicKey> findActiveDevicePublicKey(UUID tenantId, UUID userId, String deviceId);

    boolean wasPreviousDeviceReplaced(UUID tenantId, UUID userId, String currentDeviceId);

    boolean canAccessBranch(UUID tenantId, String role, UUID defaultBranchId, UUID targetBranchId);

    boolean canApproveForUser(UUID tenantId, UUID approverId, UUID targetUserId);

    boolean canApproveInBranch(UUID tenantId, UUID approverId, UUID branchId);
}
