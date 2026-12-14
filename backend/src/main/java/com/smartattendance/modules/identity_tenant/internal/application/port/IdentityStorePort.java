package com.smartattendance.modules.identity_tenant.internal.application.port;

import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.*;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface IdentityStorePort {

    Organization saveOrganization(Organization org);
    Optional<Organization> findOrganizationById(UUID tenantId);
    List<UUID> findAllOrganizationIds();
    Organization updateOrganizationMode(UUID tenantId, String nextOrgType, String nextName, Instant now);

    Branch saveBranch(Branch branch);
    Optional<Branch> findBranchById(UUID tenantId, UUID branchId);
    List<Branch> findBranchesByTenant(UUID tenantId);
    long countBranchesByTenant(UUID tenantId);
    Branch updateBranchLocation(UUID tenantId, UUID branchId, double lat, double lon, int radiusMeters, Instant now);

    List<String> findActiveBssidsByBranch(UUID tenantId, UUID branchId);
    Map<UUID, List<String>> findActiveBssidsByBranches(UUID tenantId, Collection<UUID> branchIds);
    List<String> replaceBranchBssids(UUID tenantId, UUID branchId, String branchName, List<String> bssids, Instant now);

    UserAccount saveUser(UserAccount user);
    Optional<UserAccount> findUserByEmail(String email);
    Optional<UserAccount> findUserById(UUID tenantId, UUID userId);
    boolean existsUserByEmailInTenant(UUID tenantId, String email);
    List<UserAccount> findUsersByTenant(UUID tenantId);
    List<UserAccount> findUsersByBranch(UUID tenantId, UUID branchId);
    List<UserAccount> findActiveUsersByBranch(UUID tenantId, UUID branchId);
    List<UserAccount> findUsersByIds(UUID tenantId, Collection<UUID> userIds);
    long countUsersByTenant(UUID tenantId);
    UserAccount updateUserAccess(UUID tenantId, UUID userId, String nextRole, String nextEmpType, UUID nextBranchId, Boolean nextActive, Instant now);
    void updateUserPasswordHash(UUID tenantId, UUID userId, String newHash, Instant now);

    List<UserDevice> findActiveDevices(UUID tenantId, UUID userId);
    List<UserDevice> findAllDevices(UUID tenantId, UUID userId);
    void bindDevice(UserDevice device);
    void updateDevicePublicKey(UUID tenantId, UUID deviceRowId, String publicKeySpki);
    int revokeAllActiveDevices(UUID tenantId, UUID userId, Instant now);

    void saveRefreshToken(RefreshTokenRecord token);
    Optional<RefreshTokenRecord> findRefreshTokenByHash(String tokenHash);
    void revokeRefreshToken(UUID tokenId);
    int revokeAllActiveRefreshTokens(UUID tenantId, UUID userId);
}
