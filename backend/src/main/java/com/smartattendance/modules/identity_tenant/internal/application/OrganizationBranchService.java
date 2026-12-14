package com.smartattendance.modules.identity_tenant.internal.application;

import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.internal.application.port.IdentityStorePort;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityAccessPolicy;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.*;
import com.smartattendance.modules.identity_tenant.internal.presentation.IdentityDtos.*;
import com.smartattendance.shared.TimeOrderedUuid;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import com.smartattendance.shared.security.JwtTokenProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Organization onboarding, org mode configuration, and branch GPS/Wi-Fi management (FR-001, FR-002).
 */
@Service
@Profile("!dev-stub")
public class OrganizationBranchService {

    private static final int MIN_GEOFENCE_METERS = 20;
    private static final int MAX_GEOFENCE_METERS = 1000;

    private final IdentityStorePort store;
    private final AuditNotificationPort auditNotification;
    private final AuthService authService;
    private final JwtTokenProvider jwtTokenProvider;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public OrganizationBranchService(
            IdentityStorePort store,
            AuditNotificationPort auditNotification,
            AuthService authService,
            JwtTokenProvider jwtTokenProvider,
            PasswordEncoder passwordEncoder,
            Clock clock
    ) {
        this.store = store;
        this.auditNotification = auditNotification;
        this.authService = authService;
        this.jwtTokenProvider = jwtTokenProvider;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional
    public LoginData onboard(OnboardingRequest req) {
        Instant now = Instant.now(clock);
        String orgType = IdentityAccessPolicy.normalizeOrgType(req.orgType());
        if (orgType == null) {
            throw AppException.badRequest("VALIDATION_ERROR", "Loại tổ chức phải là OFFICE, CAFE hoặc HYBRID.");
        }
        String ownerEmail = req.ownerEmail().trim().toLowerCase(Locale.ROOT);
        if (store.findUserByEmail(ownerEmail).isPresent()) {
            throw AppException.conflict("EMAIL_ALREADY_EXISTS", "Email này đã được đăng ký trong hệ thống.");
        }

        UUID tenantId = TimeOrderedUuid.create(now);
        Organization org = store.saveOrganization(new Organization(
                tenantId, req.organizationName().trim(), orgType, "Asia/Ho_Chi_Minh", now, now
        ));

        String defaultBranchType = IdentityAccessPolicy.normalizeBranchType(
                req.branchType(), "CAFE".equals(orgType) ? "CAFE" : "OFFICE"
        );
        String branchName = (req.branchName() == null || req.branchName().isBlank())
                ? "Chi nhánh chính"
                : req.branchName().trim();
        UUID branchId = TimeOrderedUuid.create(now);
        Branch branch = store.saveBranch(new Branch(
                branchId, tenantId, branchName, null, 10.7769, 106.7009, 100, false, defaultBranchType, now, now
        ));

        UUID ownerId = TimeOrderedUuid.create(now);
        UserAccount owner = store.saveUser(new UserAccount(
                ownerId, tenantId, branchId, "OWN-001", req.ownerName().trim(), ownerEmail,
                passwordEncoder.encode(req.ownerPassword()), "OWNER", "MONTHLY_FIXED", true, now, now
        ));

        auditNotification.recordAudit(
                tenantId, ownerId, "ORG_ONBOARDED", "ORGANIZATION", tenantId.toString(),
                "SUCCESS", Map.of("orgType", org.orgType(), "branchId", branch.id().toString())
        );

        String accessToken = jwtTokenProvider.createAccessToken(AuthService.toPrincipal(owner));
        String refreshToken = authService.issueRefreshToken(tenantId, ownerId, now);
        BranchDto branchDto = new BranchDto(
                branch.id().toString(), branch.name(), branch.latitude(), branch.longitude(),
                branch.geofenceRadiusMeters(), List.of(), branch.branchType()
        );
        return new LoginData(accessToken, refreshToken, AuthService.toUserDto(owner), List.of(branchDto), org.orgType());
    }

    @Transactional(readOnly = true)
    public OrganizationModeDto getOrgMode(AuthenticatedPrincipal principal) {
        Organization org = store.findOrganizationById(principal.tenantId())
                .orElseThrow(() -> AppException.notFound("ORG_NOT_FOUND", "Không tìm thấy tổ chức."));
        int branchCount = (int) store.countBranchesByTenant(principal.tenantId());
        return new OrganizationModeDto(org.orgType(), org.name(), branchCount);
    }

    @Transactional
    public OrganizationModeDto updateOrgMode(AuthenticatedPrincipal principal, OrgModeRequest req) {
        if (!IdentityAccessPolicy.isOrgAdmin(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ chủ doanh nghiệp hoặc quản trị viên mới có thể thay đổi mô hình tổ chức.");
        }
        String nextOrgType = IdentityAccessPolicy.normalizeOrgType(req.orgType());
        if (nextOrgType == null) {
            throw AppException.badRequest("VALIDATION_ERROR", "Loại tổ chức phải là OFFICE, CAFE hoặc HYBRID.");
        }
        Instant now = Instant.now(clock);
        Organization updated = store.updateOrganizationMode(principal.tenantId(), nextOrgType, req.organizationName(), now);
        int branchCount = (int) store.countBranchesByTenant(principal.tenantId());
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "ORG_MODE_UPDATED", "ORGANIZATION",
                principal.tenantId().toString(), "SUCCESS", Map.of("orgType", updated.orgType())
        );
        return new OrganizationModeDto(updated.orgType(), updated.name(), branchCount);
    }

    @Transactional(readOnly = true)
    public List<BranchDto> listBranches(AuthenticatedPrincipal principal) {
        List<Branch> all = store.findBranchesByTenant(principal.tenantId());
        List<Branch> visible = IdentityAccessPolicy.isTenantWide(principal.role())
                ? all
                : all.stream().filter(b -> b.id().equals(principal.defaultBranchId())).toList();
        Map<UUID, List<String>> bssids = store.findActiveBssidsByBranches(
                principal.tenantId(), visible.stream().map(Branch::id).toList()
        );
        return visible.stream()
                .map(b -> new BranchDto(
                        b.id().toString(), b.name(), b.latitude(), b.longitude(),
                        b.geofenceRadiusMeters(), bssids.getOrDefault(b.id(), List.of()), b.branchType()
                ))
                .toList();
    }

    @Transactional
    public BranchDto createBranch(AuthenticatedPrincipal principal, CreateBranchRequest req) {
        if (!IdentityAccessPolicy.isOrgAdmin(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ chủ doanh nghiệp hoặc quản trị viên mới có thể tạo chi nhánh.");
        }
        validateCoordinatesAndRadius(req.latitude(), req.longitude(), req.geofenceRadiusMeters());
        Instant now = Instant.now(clock);
        String orgType = store.findOrganizationById(principal.tenantId()).map(Organization::orgType).orElse("HYBRID");
        String branchType = IdentityAccessPolicy.normalizeBranchType(
                req.branchType(), "CAFE".equals(orgType) ? "CAFE" : "OFFICE"
        );
        UUID branchId = TimeOrderedUuid.create(now);
        Branch saved = store.saveBranch(new Branch(
                branchId, principal.tenantId(), req.name().trim(),
                req.address() == null ? null : req.address().trim(),
                req.latitude(), req.longitude(), req.geofenceRadiusMeters(), false, branchType, now, now
        ));
        List<String> bssids = store.replaceBranchBssids(
                principal.tenantId(), branchId, saved.name(), req.approvedBssids(), now
        );
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_CREATED", "BRANCH",
                branchId.toString(), "SUCCESS", Map.of("name", saved.name(), "branchType", saved.branchType(), "wifiCount", bssids.size())
        );
        return new BranchDto(
                saved.id().toString(), saved.name(), saved.latitude(), saved.longitude(),
                saved.geofenceRadiusMeters(), bssids, saved.branchType()
        );
    }

    @Transactional(noRollbackFor = AppException.class)
    public BranchDto updateBranchLocationWifi(
            AuthenticatedPrincipal principal,
            UUID branchId,
            BranchLocationWifiRequest req
    ) {
        if (!principal.hasAnyRole("OWNER", "ADMIN", "MANAGER")) {
            throw AppException.forbidden("FORBIDDEN", "Tài khoản không có quyền cập nhật vị trí và Wi-Fi chi nhánh.");
        }
        if (!IdentityAccessPolicy.canManagerAccessBranch(principal.role(), principal.defaultBranchId(), branchId)) {
            auditNotification.recordAudit(
                    principal.tenantId(), principal.userId(), "BRANCH_LOCATION_WIFI_UPDATE", "BRANCH",
                    branchId.toString(), "DENIED", Map.of("reason", "BRANCH_ACCESS_DENIED")
            );
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền quản lý chi nhánh này.");
        }
        validateCoordinatesAndRadius(req.latitude(), req.longitude(), req.geofenceRadiusMeters());

        Instant now = Instant.now(clock);
        Branch existing = store.findBranchById(principal.tenantId(), branchId)
                .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh."));
        Branch updated = store.updateBranchLocation(
                principal.tenantId(), branchId, req.latitude(), req.longitude(), req.geofenceRadiusMeters(), now
        );
        List<String> bssids = store.replaceBranchBssids(
                principal.tenantId(), branchId, existing.name(), req.approvedBssids(), now
        );
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_LOCATION_WIFI_UPDATED", "BRANCH",
                branchId.toString(), "SUCCESS", Map.of("geofenceRadiusMeters", updated.geofenceRadiusMeters(), "wifiCount", bssids.size())
        );
        return new BranchDto(
                updated.id().toString(), updated.name(), updated.latitude(), updated.longitude(),
                updated.geofenceRadiusMeters(), bssids, updated.branchType()
        );
    }

    private void validateCoordinatesAndRadius(double lat, double lon, int radiusMeters) {
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
            throw AppException.badRequest("VALIDATION_ERROR", "Tọa độ GPS không hợp lệ.");
        }
        if (radiusMeters < MIN_GEOFENCE_METERS || radiusMeters > MAX_GEOFENCE_METERS) {
            throw AppException.badRequest(
                    "VALIDATION_ERROR",
                    "Bán kính định vị phải nằm trong khoảng 20 đến 1000 mét."
            );
        }
    }
}
