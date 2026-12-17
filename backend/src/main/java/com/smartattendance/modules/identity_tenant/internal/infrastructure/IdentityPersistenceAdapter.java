package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import com.smartattendance.modules.identity_tenant.internal.application.port.IdentityStorePort;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.*;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
@Profile("!dev-stub")
class IdentityPersistenceAdapter implements IdentityStorePort {

    private final OrganizationJpaRepository orgRepo;
    private final BranchJpaRepository branchRepo;
    private final BranchWifiApJpaRepository wifiApRepo;
    private final UserJpaRepository userRepo;
    private final UserDeviceJpaRepository userDeviceRepo;
    private final RefreshTokenJpaRepository refreshTokenRepo;
    private final BranchInviteJpaRepository inviteRepo;
    private final MemberJoinLogJpaRepository joinLogRepo;

    IdentityPersistenceAdapter(
            OrganizationJpaRepository orgRepo,
            BranchJpaRepository branchRepo,
            BranchWifiApJpaRepository wifiApRepo,
            UserJpaRepository userRepo,
            UserDeviceJpaRepository userDeviceRepo,
            RefreshTokenJpaRepository refreshTokenRepo,
            BranchInviteJpaRepository inviteRepo,
            MemberJoinLogJpaRepository joinLogRepo
    ) {
        this.orgRepo = orgRepo;
        this.branchRepo = branchRepo;
        this.wifiApRepo = wifiApRepo;
        this.userRepo = userRepo;
        this.userDeviceRepo = userDeviceRepo;
        this.refreshTokenRepo = refreshTokenRepo;
        this.inviteRepo = inviteRepo;
        this.joinLogRepo = joinLogRepo;
    }

    @Override
    public Organization saveOrganization(Organization org) {
        return toOrg(orgRepo.save(new OrganizationJpaEntity(
                org.id(), org.name(), org.orgType(), org.timezone(), org.createdAt()
        )));
    }

    @Override
    public Optional<Organization> findOrganizationById(UUID tenantId) {
        return orgRepo.findById(tenantId).map(this::toOrg);
    }

    @Override
    public List<UUID> findAllOrganizationIds() {
        return orgRepo.findAllIds();
    }

    @Override
    public Organization updateOrganizationMode(UUID tenantId, String nextOrgType, String nextName, Instant now) {
        OrganizationJpaEntity entity = orgRepo.findById(tenantId).orElseThrow();
        entity.updateMode(nextOrgType, nextName, now);
        return toOrg(orgRepo.save(entity));
    }

    @Override
    public Branch saveBranch(Branch branch) {
        return toBranch(branchRepo.save(new BranchJpaEntity(
                branch.id(), branch.tenantId(), branch.name(), branch.address(),
                branch.latitude(), branch.longitude(), branch.geofenceRadiusMeters(),
                branch.branchType(), branch.closingTime(), branch.createdAt()
        )));
    }

    @Override
    public Optional<Branch> findBranchById(UUID tenantId, UUID branchId) {
        return branchRepo.findByTenantIdAndId(tenantId, branchId).map(this::toBranch);
    }

    @Override
    public Optional<String> findBranchNameByIdGlobal(UUID branchId) {
        if (branchId == null) return Optional.empty();
        return branchRepo.findById(branchId).map(BranchJpaEntity::getName);
    }

    @Override
    public List<Branch> findBranchesByTenant(UUID tenantId) {
        return branchRepo.findByTenantIdOrderByCreatedAtAsc(tenantId).stream().map(this::toBranch).toList();
    }

    @Override
    public long countBranchesByTenant(UUID tenantId) {
        return branchRepo.countByTenantId(tenantId);
    }

    @Override
    public Branch updateBranchLocation(
            UUID tenantId, UUID branchId, double lat, double lon, int radiusMeters, LocalTime closingTime, Instant now
    ) {
        BranchJpaEntity entity = branchRepo.findByTenantIdAndId(tenantId, branchId).orElseThrow();
        entity.updateLocation(lat, lon, radiusMeters, closingTime, now);
        return toBranch(branchRepo.save(entity));
    }

    @Override
    public Branch updateBranchTempOutPolicy(
            UUID tenantId, UUID branchId, Integer maxTempOutCount, Integer maxTempOutMinutes, Instant now
    ) {
        BranchJpaEntity entity = branchRepo.findByTenantIdAndId(tenantId, branchId).orElseThrow();
        entity.updateTempOutPolicy(maxTempOutCount, maxTempOutMinutes, now);
        return toBranch(branchRepo.save(entity));
    }

    @Override
    public List<String> findActiveBssidsByBranch(UUID tenantId, UUID branchId) {
        return wifiApRepo.findByTenantIdAndBranchIdAndActiveTrue(tenantId, branchId).stream()
                .map(BranchWifiApJpaEntity::getBssid).toList();
    }

    @Override
    public Map<UUID, List<String>> findActiveBssidsByBranches(UUID tenantId, Collection<UUID> branchIds) {
        if (branchIds == null || branchIds.isEmpty()) return Map.of();
        return wifiApRepo.findByTenantIdAndBranchIdInAndActiveTrue(tenantId, branchIds).stream()
                .collect(Collectors.groupingBy(
                        BranchWifiApJpaEntity::getBranchId,
                        Collectors.mapping(BranchWifiApJpaEntity::getBssid, Collectors.toList())
                ));
    }

    @Override
    public List<String> replaceBranchBssids(UUID tenantId, UUID branchId, String branchName, List<String> bssids, Instant now) {
        wifiApRepo.deleteByTenantIdAndBranchId(tenantId, branchId);
        if (bssids == null || bssids.isEmpty()) return List.of();
        List<String> normalized = bssids.stream()
                .filter(b -> b != null && !b.isBlank())
                .map(b -> b.trim().toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
        for (String mac : normalized) {
            wifiApRepo.save(new BranchWifiApJpaEntity(
                    UUID.randomUUID(), tenantId, branchId, branchName + " Wi-Fi", mac, now
            ));
        }
        return normalized;
    }

    @Override
    public UserAccount saveUser(UserAccount user) {
        return toUser(userRepo.save(new UserJpaEntity(
                user.id(), user.tenantId(), user.defaultBranchId(), user.employeeCode(),
                user.fullName(), user.email(), user.passwordHash(), user.role(), user.employmentType(),
                user.active(), user.branchLocked(), user.joinStatus(), user.hourlyRate(), user.jobTitle(),
                user.createdAt()
        )));
    }

    @Override
    public Optional<UserAccount> findUserByEmail(String email) {
        return userRepo.findFirstByEmailIgnoreCase(email).map(this::toUser);
    }

    @Override
    public Optional<UserAccount> findUserById(UUID tenantId, UUID userId) {
        return userRepo.findByTenantIdAndId(tenantId, userId).map(this::toUser);
    }

    @Override
    public boolean existsUserByEmailInTenant(UUID tenantId, String email) {
        return userRepo.existsByTenantIdAndEmailIgnoreCase(tenantId, email);
    }

    @Override
    public List<UserAccount> findUsersByTenant(UUID tenantId) {
        return userRepo.findByTenantIdOrderByEmployeeCodeAsc(tenantId).stream().map(this::toUser).toList();
    }

    @Override
    public List<UserAccount> findUsersByBranch(UUID tenantId, UUID branchId) {
        return userRepo.findByTenantIdAndDefaultBranchIdOrderByEmployeeCodeAsc(tenantId, branchId)
                .stream().map(this::toUser).toList();
    }

    @Override
    public List<UserAccount> findActiveUsersByBranch(UUID tenantId, UUID branchId) {
        return userRepo.findByTenantIdAndDefaultBranchIdAndActiveTrue(tenantId, branchId)
                .stream().map(this::toUser).toList();
    }

    @Override
    public List<UserAccount> findUsersByIds(UUID tenantId, Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) return List.of();
        return userRepo.findByTenantIdAndIdIn(tenantId, userIds).stream().map(this::toUser).toList();
    }

    @Override
    public long countUsersByTenant(UUID tenantId) {
        return userRepo.countByTenantId(tenantId);
    }

    @Override
    public UserAccount updateUserAccess(
            UUID tenantId, UUID userId, String nextRole, String nextEmpType, UUID nextBranchId,
            Boolean nextActive, Boolean nextBranchLocked, BigDecimal nextHourlyRate, String nextJobTitle, Instant now
    ) {
        UserJpaEntity entity = userRepo.findByTenantIdAndId(tenantId, userId).orElseThrow();
        entity.updateAccess(nextRole, nextEmpType, nextBranchId, nextActive, nextBranchLocked, nextHourlyRate, nextJobTitle, now);
        return toUser(userRepo.save(entity));
    }

    @Override
    public UserAccount applyUserJoinState(
            UUID tenantId, UUID userId, UUID targetBranchId, boolean active,
            boolean branchLocked, String joinStatus, BigDecimal hourlyRate, String jobTitle, Instant now
    ) {
        UserJpaEntity entity = userRepo.findByTenantIdAndId(tenantId, userId).orElseThrow();
        entity.applyJoinState(targetBranchId, active, branchLocked, joinStatus, hourlyRate, jobTitle, now);
        return toUser(userRepo.save(entity));
    }

    @Override
    public UserAccount unlinkUserBranch(UUID tenantId, UUID userId, Boolean deactivateUser, Instant now) {
        UserJpaEntity entity = userRepo.findByTenantIdAndId(tenantId, userId).orElseThrow();
        entity.unlinkBranch(deactivateUser, now);
        return toUser(userRepo.save(entity));
    }

    @Override
    public void updateUserPasswordHash(UUID tenantId, UUID userId, String newHash, Instant now) {
        UserJpaEntity entity = userRepo.findByTenantIdAndId(tenantId, userId).orElseThrow();
        entity.changePasswordHash(newHash, now);
        userRepo.save(entity);
    }

    @Override
    public BranchInvite saveBranchInvite(BranchInvite invite) {
        return toInvite(inviteRepo.save(new BranchInviteJpaEntity(
                invite.id(), invite.tenantId(), invite.branchId(), invite.code(), invite.createdBy(),
                invite.requiresApproval(), invite.expiresAt(), invite.status(), invite.createdAt()
        )));
    }

    @Override
    public Optional<BranchInvite> findBranchInviteByCode(String code) {
        if (code == null || code.isBlank()) return Optional.empty();
        return inviteRepo.findByCodeIgnoreCase(code.trim()).map(this::toInvite);
    }

    @Override
    public Optional<BranchInvite> findBranchInviteById(UUID tenantId, UUID inviteId) {
        return inviteRepo.findByTenantIdAndId(tenantId, inviteId).map(this::toInvite);
    }

    @Override
    public List<BranchInvite> findBranchInvitesByTenant(UUID tenantId) {
        return inviteRepo.findByTenantIdOrderByCreatedAtDesc(tenantId).stream().map(this::toInvite).toList();
    }

    @Override
    public List<BranchInvite> findBranchInvitesByBranch(UUID tenantId, UUID branchId) {
        return inviteRepo.findByTenantIdAndBranchIdOrderByCreatedAtDesc(tenantId, branchId)
                .stream().map(this::toInvite).toList();
    }

    @Override
    public BranchInvite revokeBranchInvite(UUID tenantId, UUID inviteId, Instant now) {
        BranchInviteJpaEntity entity = inviteRepo.findByTenantIdAndId(tenantId, inviteId).orElseThrow();
        entity.revoke(now);
        return toInvite(inviteRepo.save(entity));
    }

    @Override
    public void markBranchInviteExpired(UUID inviteId) {
        inviteRepo.findById(inviteId).ifPresent(e -> {
            e.markExpired();
            inviteRepo.save(e);
        });
    }

    @Override
    public MemberJoinLog saveMemberJoinLog(MemberJoinLog log) {
        return toJoinLog(joinLogRepo.save(new MemberJoinLogJpaEntity(
                log.id(), log.tenantId(), log.userId(), log.branchId(), log.inviteCode(),
                log.invitedBy(), log.approvedBy(), log.status(), log.joinedAt(),
                log.unlinkedAt(), log.unlinkedBy(), log.reason()
        )));
    }

    @Override
    public Optional<MemberJoinLog> findMemberJoinLogById(UUID tenantId, UUID logId) {
        return joinLogRepo.findByTenantIdAndId(tenantId, logId).map(this::toJoinLog);
    }

    @Override
    public List<MemberJoinLog> findMemberJoinLogs(UUID tenantId, UUID branchId, String status) {
        List<MemberJoinLogJpaEntity> rows;
        boolean hasStatus = status != null && !status.isBlank();
        if (branchId != null && hasStatus) {
            rows = joinLogRepo.findByTenantIdAndBranchIdAndStatusOrderByJoinedAtDesc(tenantId, branchId, status.trim().toUpperCase(Locale.ROOT));
        } else if (branchId != null) {
            rows = joinLogRepo.findByTenantIdAndBranchIdOrderByJoinedAtDesc(tenantId, branchId);
        } else if (hasStatus) {
            rows = joinLogRepo.findByTenantIdAndStatusOrderByJoinedAtDesc(tenantId, status.trim().toUpperCase(Locale.ROOT));
        } else {
            rows = joinLogRepo.findByTenantIdOrderByJoinedAtDesc(tenantId);
        }
        return rows.stream().map(this::toJoinLog).toList();
    }

    @Override
    public MemberJoinLog decideMemberJoinLog(UUID tenantId, UUID logId, String nextStatus, UUID approverId, String reason) {
        MemberJoinLogJpaEntity entity = joinLogRepo.findByTenantIdAndId(tenantId, logId).orElseThrow();
        entity.decide(nextStatus, approverId, reason);
        return toJoinLog(joinLogRepo.save(entity));
    }

    @Override
    public List<UserDevice> findActiveDevices(UUID tenantId, UUID userId) {
        return userDeviceRepo.findByTenantIdAndUserIdAndStatus(tenantId, userId, "ACTIVE")
                .stream().map(this::toDevice).toList();
    }

    @Override
    public List<UserDevice> findAllDevices(UUID tenantId, UUID userId) {
        return userDeviceRepo.findByTenantIdAndUserIdOrderByBoundAtDesc(tenantId, userId)
                .stream().map(this::toDevice).toList();
    }

    @Override
    public void bindDevice(UserDevice device) {
        userDeviceRepo.save(new UserDeviceJpaEntity(
                device.id(), device.tenantId(), device.userId(), device.deviceId(),
                device.deviceName(), device.publicKeySpki(), device.boundAt()
        ));
    }

    @Override
    public void updateDevicePublicKey(UUID tenantId, UUID deviceRowId, String publicKeySpki) {
        userDeviceRepo.findByTenantIdAndId(tenantId, deviceRowId).ifPresent(d -> {
            d.setPublicKeySpki(publicKeySpki);
            userDeviceRepo.save(d);
        });
    }

    @Override
    public int revokeAllActiveDevices(UUID tenantId, UUID userId, Instant now) {
        List<UserDeviceJpaEntity> active = userDeviceRepo.findByTenantIdAndUserIdAndStatus(tenantId, userId, "ACTIVE");
        for (UserDeviceJpaEntity d : active) d.revoke(now);
        userDeviceRepo.saveAll(active);
        return active.size();
    }

    @Override
    public void saveRefreshToken(RefreshTokenRecord token) {
        refreshTokenRepo.save(new RefreshTokenJpaEntity(
                token.id(), token.tenantId(), token.userId(), token.tokenHash(), token.expiresAt(), token.createdAt()
        ));
    }

    @Override
    public Optional<RefreshTokenRecord> findRefreshTokenByHash(String tokenHash) {
        return refreshTokenRepo.findByTokenHash(tokenHash)
                .map(r -> new RefreshTokenRecord(r.getId(), r.getTenantId(), r.getUserId(), r.getTokenHash(),
                        r.getExpiresAt(), r.isRevoked(), r.getCreatedAt()));
    }

    @Override
    public void revokeRefreshToken(UUID tokenId) {
        refreshTokenRepo.findById(tokenId).ifPresent(r -> {
            r.revoke();
            refreshTokenRepo.save(r);
        });
    }

    @Override
    public int revokeAllActiveRefreshTokens(UUID tenantId, UUID userId) {
        return refreshTokenRepo.revokeAllActiveForUser(tenantId, userId);
    }

    private Organization toOrg(OrganizationJpaEntity e) {
        return new Organization(e.getId(), e.getName(), e.getOrgType(), e.getTimezone(), e.getCreatedAt(), e.getUpdatedAt());
    }

    private Branch toBranch(BranchJpaEntity e) {
        return new Branch(e.getId(), e.getTenantId(), e.getName(), e.getAddress(), e.getLatitude(), e.getLongitude(),
                e.getGeofenceRadiusMeters(), e.isEmergencyGpsOnlyMode(), e.getBranchType(), e.getClosingTime(),
                e.getMaxTempOutCount(), e.getMaxTempOutMinutes(),
                e.getCreatedAt(), e.getUpdatedAt());
    }

    private UserAccount toUser(UserJpaEntity e) {
        return new UserAccount(e.getId(), e.getTenantId(), e.getDefaultBranchId(), e.getEmployeeCode(), e.getFullName(),
                e.getEmail(), e.getPasswordHash(), e.getRole(), e.getEmploymentType(), e.isActive(),
                e.isBranchLocked(), e.getJoinStatus(), e.getHourlyRate(), e.getJobTitle(),
                e.getCreatedAt(), e.getUpdatedAt());
    }

    private BranchInvite toInvite(BranchInviteJpaEntity e) {
        return new BranchInvite(e.getId(), e.getTenantId(), e.getBranchId(), e.getCode(), e.getCreatedBy(),
                e.isRequiresApproval(), e.getExpiresAt(), e.getRevokedAt(), e.getStatus(), e.getCreatedAt());
    }

    private MemberJoinLog toJoinLog(MemberJoinLogJpaEntity e) {
        return new MemberJoinLog(e.getId(), e.getTenantId(), e.getUserId(), e.getBranchId(), e.getInviteCode(),
                e.getInvitedBy(), e.getApprovedBy(), e.getStatus(), e.getJoinedAt(),
                e.getUnlinkedAt(), e.getUnlinkedBy(), e.getReason());
    }

    private UserDevice toDevice(UserDeviceJpaEntity d) {
        return new UserDevice(d.getId(), d.getTenantId(), d.getUserId(), d.getDeviceId(),
                d.getDeviceName(), d.getPublicKeySpki(), d.getStatus(), d.getBoundAt(), d.getRevokedAt());
    }
}
