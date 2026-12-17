package com.smartattendance.modules.identity_tenant.internal.application;

import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.contracts.CafeDemoSeedRequestedEvent;
import com.smartattendance.modules.identity_tenant.internal.application.port.IdentityStorePort;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityAccessPolicy;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.*;
import com.smartattendance.modules.identity_tenant.internal.presentation.IdentityDtos.*;
import com.smartattendance.shared.TimeOrderedUuid;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import com.smartattendance.shared.security.JwtTokenProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Organization onboarding (with optional CAFE demo data seeding), org mode configuration,
 * and branch GPS/Wi-Fi/closing-time management (FR-001, FR-002).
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
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public OrganizationBranchService(
            IdentityStorePort store,
            AuditNotificationPort auditNotification,
            AuthService authService,
            JwtTokenProvider jwtTokenProvider,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            Clock clock
    ) {
        this.store = store;
        this.auditNotification = auditNotification;
        this.authService = authService;
        this.jwtTokenProvider = jwtTokenProvider;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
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
                ? ("CAFE".equals(orgType) ? "Chi nhánh Quận 1" : "Chi nhánh chính")
                : req.branchName().trim();
        LocalTime closingTime = parseOptionalTime(req.closingTime());
        if (closingTime == null && "CAFE".equals(orgType)) {
            closingTime = LocalTime.of(22, 0);
        }

        UUID branchId = TimeOrderedUuid.create(now);
        Branch branch = store.saveBranch(new Branch(
                branchId, tenantId, branchName, null, 10.7769, 106.7009, 100, false,
                defaultBranchType, closingTime, now, now
        ));

        UUID ownerId = TimeOrderedUuid.create(now);
        UserAccount owner = store.saveUser(new UserAccount(
                ownerId, tenantId, branchId, "OWN-001", req.ownerName().trim(), ownerEmail,
                passwordEncoder.encode(req.ownerPassword()), "OWNER", "MONTHLY_FIXED", true,
                false, "APPROVED", null, "Chủ hệ thống", now, now
        ));

        List<BranchDto> returnedBranches = new ArrayList<>();
        returnedBranches.add(AuthService.toBranchDto(branch, List.of()));

        boolean seeded = false;
        if (Boolean.TRUE.equals(req.seedDemoData()) && "CAFE".equals(orgType)) {
            Branch secondBranch = seedCafeDemoData(tenantId, ownerId, branchId, now);
            returnedBranches.add(AuthService.toBranchDto(secondBranch, List.of()));
            seeded = true;
        }

        auditNotification.recordAudit(
                tenantId, ownerId, "ORG_ONBOARDED", "ORGANIZATION", tenantId.toString(),
                "SUCCESS", Map.of("orgType", org.orgType(), "branchId", branch.id().toString(), "seedDemoData", seeded)
        );

        String accessToken = jwtTokenProvider.createAccessToken(AuthService.toPrincipal(owner));
        String refreshToken = authService.issueRefreshToken(tenantId, ownerId, now);
        return new LoginData(accessToken, refreshToken, AuthService.toUserDto(owner), returnedBranches, org.orgType());
    }

    private Branch seedCafeDemoData(UUID tenantId, UUID ownerId, UUID primaryBranchId, Instant now) {
        UUID secondBranchId = TimeOrderedUuid.create(now);
        Branch secondBranch = store.saveBranch(new Branch(
                secondBranchId, tenantId, "Chi nhánh Quận 3", "180 Võ Văn Tần, Quận 3, TP.HCM",
                10.7745, 106.6889, 100, false, "CAFE", LocalTime.of(22, 30), now, now
        ));

        String rawHex = tenantId.toString().replace("-", "").toLowerCase(Locale.ROOT);
        String slug = rawHex.substring(rawHex.length() - 8);
        String defaultHash = passwordEncoder.encode("123456");

        store.saveUser(new UserAccount(
                TimeOrderedUuid.create(now), tenantId, primaryBranchId, "ACC-001",
                "Nguyễn Kế Toán", "demo." + slug + ".accountant@cafe.vn", defaultHash,
                "ACCOUNTANT", "MONTHLY_FIXED", true, false, "APPROVED", null, "Kế toán trưởng", now, now
        ));
        store.saveUser(new UserAccount(
                TimeOrderedUuid.create(now), tenantId, primaryBranchId, "MGR-001",
                "Trần Quản Lý", "demo." + slug + ".manager@cafe.vn", defaultHash,
                "MANAGER", "MONTHLY_FIXED", true, true, "APPROVED", null, "Quản lý cửa hàng", now, now
        ));
        UserAccount emp1 = store.saveUser(new UserAccount(
                TimeOrderedUuid.create(now), tenantId, primaryBranchId, "EMP-001",
                "Lê Minh Barista", "demo." + slug + ".barista@cafe.vn", defaultHash,
                "EMPLOYEE", "HOURLY_SHIFT", true, true, "APPROVED",
                new BigDecimal("25000"), "Barista", now, now
        ));
        UserAccount emp2 = store.saveUser(new UserAccount(
                TimeOrderedUuid.create(now), tenantId, primaryBranchId, "EMP-002",
                "Phạm Thu Ngân", "demo." + slug + ".cashier@cafe.vn", defaultHash,
                "EMPLOYEE", "HOURLY_SHIFT", true, true, "APPROVED",
                new BigDecimal("20000"), "Thu ngân", now, now
        ));
        UserAccount emp3 = store.saveUser(new UserAccount(
                TimeOrderedUuid.create(now), tenantId, secondBranchId, "EMP-003",
                "Hoàng Phục Vụ", "demo." + slug + ".server@cafe.vn", defaultHash,
                "EMPLOYEE", "HOURLY_SHIFT", true, true, "APPROVED",
                new BigDecimal("20000"), "Phục vụ", now, now
        ));

        eventPublisher.publishEvent(new CafeDemoSeedRequestedEvent(
                tenantId, ownerId, primaryBranchId, secondBranchId,
                List.of(emp1.id(), emp2.id(), emp3.id())
        ));
        return secondBranch;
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
        if (!IdentityAccessPolicy.isOwner(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ Chủ doanh nghiệp (OWNER) mới có thể thay đổi mô hình tổ chức.");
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
                .map(b -> AuthService.toBranchDto(b, bssids.getOrDefault(b.id(), List.of())))
                .toList();
    }

    @Transactional
    public BranchDto createBranch(AuthenticatedPrincipal principal, CreateBranchRequest req) {
        if (!IdentityAccessPolicy.isOrgAdmin(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ chủ doanh nghiệp hoặc quản trị viên mới có thể tạo chi nhánh.");
        }
        validateCoordinatesAndRadius(req.latitude(), req.longitude(), req.geofenceRadiusMeters());
        LocalTime closingTime = parseOptionalTime(req.closingTime());
        Instant now = Instant.now(clock);
        String orgType = store.findOrganizationById(principal.tenantId()).map(Organization::orgType).orElse("HYBRID");
        String branchType = IdentityAccessPolicy.normalizeBranchType(
                req.branchType(), "CAFE".equals(orgType) ? "CAFE" : "OFFICE"
        );
        if (closingTime == null && "CAFE".equals(branchType)) {
            closingTime = LocalTime.of(22, 0);
        }
        UUID branchId = TimeOrderedUuid.create(now);
        Branch saved = store.saveBranch(new Branch(
                branchId, principal.tenantId(), req.name().trim(),
                req.address() == null ? null : req.address().trim(),
                req.latitude(), req.longitude(), req.geofenceRadiusMeters(), false,
                branchType, closingTime, now, now
        ));
        List<String> bssids = store.replaceBranchBssids(
                principal.tenantId(), branchId, saved.name(), req.approvedBssids(), now
        );
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_CREATED", "BRANCH",
                branchId.toString(), "SUCCESS", Map.of("name", saved.name(), "branchType", saved.branchType(), "wifiCount", bssids.size())
        );
        return AuthService.toBranchDto(saved, bssids);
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
        LocalTime closingTime = parseOptionalTime(req.closingTime());

        Instant now = Instant.now(clock);
        Branch existing = store.findBranchById(principal.tenantId(), branchId)
                .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh."));
        Branch updated = store.updateBranchLocation(
                principal.tenantId(), branchId, req.latitude(), req.longitude(), req.geofenceRadiusMeters(), closingTime, now
        );
        List<String> bssids = store.replaceBranchBssids(
                principal.tenantId(), branchId, existing.name(), req.approvedBssids(), now
        );
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_LOCATION_WIFI_UPDATED", "BRANCH",
                branchId.toString(), "SUCCESS", Map.of("geofenceRadiusMeters", updated.geofenceRadiusMeters(), "wifiCount", bssids.size())
        );
        return AuthService.toBranchDto(updated, bssids);
    }

    @Transactional(noRollbackFor = AppException.class)
    public BranchDto updateBranchTempOutPolicy(
            AuthenticatedPrincipal principal,
            UUID branchId,
            BranchTempOutPolicyRequest req
    ) {
        if (!principal.hasAnyRole("OWNER", "MANAGER")) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ Chủ hệ thống hoặc Quản lý chi nhánh mới có quyền cấu hình quy định ra ngoài.");
        }
        if (!IdentityAccessPolicy.canManagerAccessBranch(principal.role(), principal.defaultBranchId(), branchId)) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền quản lý chi nhánh này.");
        }
        Integer maxCount = req.maxTempOutCount();
        Integer maxMinutes = req.maxTempOutMinutes();
        if (maxCount != null && (maxCount < 0 || maxCount > 50)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Số lần ra ngoài tối đa phải từ 0 đến 50 (hoặc để trống nếu không giới hạn).");
        }
        if (maxMinutes != null && (maxMinutes < 1 || maxMinutes > 480)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Số phút ra ngoài tối đa mỗi lượt phải từ 1 đến 480 phút.");
        }
        Instant now = Instant.now(clock);
        store.findBranchById(principal.tenantId(), branchId)
                .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh."));
        Branch updated = store.updateBranchTempOutPolicy(principal.tenantId(), branchId, maxCount, maxMinutes, now);
        List<String> bssids = store.findActiveBssidsByBranch(principal.tenantId(), branchId);
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_TEMP_OUT_POLICY_UPDATED", "BRANCH",
                branchId.toString(), "SUCCESS", Map.of(
                        "maxTempOutCount", maxCount == null ? "UNLIMITED" : maxCount,
                        "maxTempOutMinutes", maxMinutes == null ? "UNLIMITED" : maxMinutes
                )
        );
        return AuthService.toBranchDto(updated, bssids);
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

    private LocalTime parseOptionalTime(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalTime.parse(raw.trim());
        } catch (DateTimeParseException ex) {
            throw AppException.badRequest("VALIDATION_ERROR", "Giờ đóng cửa phải đúng định dạng HH:mm (ví dụ 22:00).");
        }
    }
}
