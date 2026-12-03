package com.smartattendance.stub;

import com.smartattendance.shared.ApiEnvelope;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * =========================================================================
 * [STUB FOR JOINT TESTING — REPLACE WITH M2 & M3 REAL IMPLEMENTATION]
 * =========================================================================
 * Backend mẫu Slice 1 chạy in-memory (profile: dev-stub) bám sát 100%
 * docs/API_CONTRACTS.md để Member 1 & Web Admin test ngay mà không cần chờ
 * Member 2 (identity_tenant) & Member 3 (biometrics) hoàn thiện PostgreSQL.
 *
 * Tài khoản demo:
 * - Chủ hệ thống: owner@demo.vn / 123456 (OWNER — toàn hệ thống, đổi orgType, tạo User)
 * - Nhân sự HR: hr@demo.vn / 123456 (HR — Web Admin, tạo MANAGER/EMPLOYEE, KHÔNG đổi orgType/tạo OWNER)
 * - Quản lý Quán Cafe Q1: manager@demo.vn / 123456 (MANAGER — chỉ thấy & sửa br-cafe-q1)
 * - Quản lý Văn phòng HQ: manager_office@demo.vn / 123456 (MANAGER — chỉ thấy & sửa br-office-hq)
 * - Nhân viên Văn phòng: office_emp@demo.vn / 123456 (EMPLOYEE — CHỈ Mobile App)
 * - Pha chế Cafe Full-time: cafe_fulltime@demo.vn / 123456 (EMPLOYEE — CHỈ Mobile App)
 * - Pha chế Cafe Part-time: cafe_emp@demo.vn / 123456 (EMPLOYEE — CHỈ Mobile App)
 *
 * [RBAC & ABAC NOTE FOR MEMBER 2 — identity_tenant]:
 * 1. POST /auth/login: chặn EMPLOYEE khi clientPlatform=WEB_ADMIN (403 WEB_ADMIN_FORBIDDEN).
 * 2. PUT /organizations/mode: chỉ OWNER/ADMIN (403 với MANAGER/HR).
 * 3. PUT /branches/{branchId}/location-wifi: kiểm tra ABAC MANAGER chỉ sửa branch_id được gán.
 * 4. POST /organizations/onboarding & GET/POST/PUT /users: Member 2 thay bằng PostgreSQL + audit_logs.
 */
@RestController
@RequestMapping("/api/v1")
@Profile("dev-stub")
public class Slice1StubController {

    private static final String STUB_MODE = "DEV_STUB_FOR_JOINT_TESTING";

    private static final Set<String> WEB_ADMIN_ALLOWED_ROLES = Set.of(
            "OWNER", "ADMIN", "HR", "ACCOUNTANT", "MANAGER"
    );
    private static final Set<String> ORG_ADMIN_ROLES = Set.of("OWNER", "ADMIN");
    private static final Set<String> USER_PROVISION_ROLES = Set.of("OWNER", "ADMIN", "HR");

    private static volatile String currentOrgType = "HYBRID";
    private static volatile String organizationName = "SmartAttendance Demo";

    private final Map<String, BranchDto> branches = new ConcurrentHashMap<>();
    private final Map<String, StubAccount> accountsByEmail = new ConcurrentHashMap<>();
    private final Map<String, String> tokenToEmail = new ConcurrentHashMap<>();
    private final Set<String> validRefreshTokens = ConcurrentHashMap.newKeySet();
    private final AtomicInteger userSeq = new AtomicInteger(100);

    public static String getCurrentOrgType() {
        return currentOrgType;
    }

    private record StubAccount(
            UserDto user,
            String password,
            List<String> branchIds,
            boolean active
    ) {}

    public record LoginRequest(String email, String password, String clientPlatform) {}
    public record RefreshRequest(String refreshToken) {}
    public record OrgModeRequest(String orgType, String organizationName) {}
    public record OnboardingRequest(
            String organizationName,
            String orgType,
            String branchName,
            String branchType,
            String ownerName,
            String ownerEmail,
            String ownerPassword
    ) {}
    public record CreateUserRequest(
            String fullName,
            String email,
            String password,
            String role,
            String employmentType,
            String defaultBranchId
    ) {}
    public record UpdateUserAccessRequest(
            String role,
            String employmentType,
            String defaultBranchId,
            Boolean active
    ) {}
    public record BranchLocationWifiRequest(double latitude, double longitude, int geofenceRadiusMeters, List<String> approvedBssids) {}
    public record FaceEnrollRequest(boolean livenessPassed, List<Double> faceEmbedding, String modelVersion) {}

    public record UserDto(String id, String employeeCode, String fullName, String email, String role, String employmentType) {}
    public record ManagedUserDto(
            String id,
            String employeeCode,
            String fullName,
            String email,
            String role,
            String employmentType,
            String defaultBranchId,
            String defaultBranchName,
            boolean active
    ) {}
    public record BranchDto(
            String id,
            String name,
            double latitude,
            double longitude,
            int geofenceRadiusMeters,
            List<String> approvedBssids,
            String branchType
    ) {}
    public record LoginData(String accessToken, String refreshToken, UserDto user, List<BranchDto> assignedBranches, String orgType) {}
    public record OrganizationModeDto(String orgType, String organizationName, int activeBranchCount) {}
    public record RefreshData(String accessToken, String refreshToken) {}
    public record FaceEnrollData(String faceProfileId, String status, String modelVersion) {}

    public Slice1StubController() {
        BranchDto cafeBranch = new BranchDto(
                "br-cafe-q1",
                "Quán Cafe Chi Nhánh Q1",
                10.7769,
                106.7009,
                150,
                List.of("00:1A:2B:3C:4D:5E"),
                "CAFE"
        );
        BranchDto officeBranch = new BranchDto(
                "br-office-hq",
                "Văn Phòng Công Ty HQ",
                10.7820,
                106.7050,
                300,
                List.of("AA:BB:CC:DD:EE:FF"),
                "OFFICE"
        );
        branches.put(cafeBranch.id(), cafeBranch);
        branches.put(officeBranch.id(), officeBranch);

        seedAccount("u-own-01", "OWN001", "Trần Chủ Hệ Thống", "owner@demo.vn", "OWNER", "MONTHLY_FIXED", List.of("br-cafe-q1", "br-office-hq"));
        seedAccount("u-hr-01", "HR001", "Lê Thảo Linh (HR)", "hr@demo.vn", "HR", "MONTHLY_FIXED", List.of("br-cafe-q1", "br-office-hq"));
        seedAccount("u-mgr-01", "MGR001", "Trần Quản Lý (Cafe Q1)", "manager@demo.vn", "MANAGER", "MONTHLY_FIXED", List.of("br-cafe-q1"));
        seedAccount("u-mgr-02", "MGR002", "Nguyễn Quản Lý (Văn phòng HQ)", "manager_office@demo.vn", "MANAGER", "MONTHLY_FIXED", List.of("br-office-hq"));
        seedAccount("u-off-01", "OF001", "Lê Văn Phòng", "office_emp@demo.vn", "EMPLOYEE", "MONTHLY_FIXED", List.of("br-office-hq"));
        seedAccount("u-cafe-ft-01", "CF002", "Trần Pha Chế Full-time", "cafe_fulltime@demo.vn", "EMPLOYEE", "MONTHLY_FIXED", List.of("br-cafe-q1"));
        seedAccount("u-cafe-01", "CF001", "Nguyễn Barista", "cafe_emp@demo.vn", "EMPLOYEE", "HOURLY_SHIFT", List.of("br-cafe-q1"));
    }

    private void seedAccount(
            String id,
            String code,
            String name,
            String email,
            String role,
            String employmentType,
            List<String> branchIds
    ) {
        UserDto user = new UserDto(id, code, name, email, role, employmentType);
        accountsByEmail.put(email, new StubAccount(user, "123456", branchIds, true));
    }

    @PostMapping("/auth/login")
    public ResponseEntity<ApiEnvelope<LoginData>> login(
            @RequestBody LoginRequest req,
            @RequestHeader(value = "X-Simulate-Error", required = false) String simulateError
    ) {
        if ("503".equals(simulateError)) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiEnvelope.fail("TRANSIENT_ERROR", "Server đang bảo trì (giả lập 503).", true, Map.of(), STUB_MODE));
        }

        if (req == null || req.email() == null || req.password() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiEnvelope.fail("AUTH_INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng.", false, Map.of(), STUB_MODE));
        }

        String email = req.email().trim().toLowerCase(Locale.ROOT);
        StubAccount account = accountsByEmail.get(email);
        if (account == null || !account.password().equals(req.password())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiEnvelope.fail("AUTH_INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng.", false, Map.of(), STUB_MODE));
        }
        if (!account.active()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiEnvelope.fail("ACCOUNT_DISABLED", "Tài khoản này đã bị tạm khóa.", false, Map.of(), STUB_MODE));
        }

        UserDto user = account.user();
        if ("WEB_ADMIN".equalsIgnoreCase(req.clientPlatform())
                && !WEB_ADMIN_ALLOWED_ROLES.contains(user.role().toUpperCase(Locale.ROOT))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiEnvelope.fail(
                            "WEB_ADMIN_FORBIDDEN",
                            "Tài khoản Nhân viên chỉ sử dụng trên ứng dụng di động Mobile App. Vui lòng đăng nhập bằng Chủ hệ thống, Quản lý hoặc HR.",
                            false,
                            Map.of("role", user.role()),
                            STUB_MODE
                    ));
        }

        return ResponseEntity.ok(ApiEnvelope.ok(issueLoginData(account), STUB_MODE));
    }

    @PostMapping("/organizations/onboarding")
    public ResponseEntity<ApiEnvelope<LoginData>> onboardOrganization(@RequestBody OnboardingRequest req) {
        if (req == null || isBlank(req.organizationName()) || isBlank(req.ownerName())
                || isBlank(req.ownerEmail()) || isBlank(req.ownerPassword())) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_REQUEST", "Vui lòng nhập đủ tên tổ chức, tên chủ hệ thống, email và mật khẩu.", false, Map.of(), STUB_MODE));
        }
        String nextOrgType = normalizeOrgType(req.orgType());
        if (nextOrgType == null) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_ORG_TYPE", "Mô hình tổ chức phải là OFFICE, CAFE hoặc HYBRID.", false, Map.of(), STUB_MODE));
        }
        String ownerEmail = req.ownerEmail().trim().toLowerCase(Locale.ROOT);
        if (req.ownerPassword().trim().length() < 6) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("WEAK_PASSWORD", "Mật khẩu khởi tạo phải tối thiểu 6 ký tự.", false, Map.of(), STUB_MODE));
        }

        currentOrgType = nextOrgType;
        organizationName = req.organizationName().trim();

        String branchName = isBlank(req.branchName()) ? "Chi nhánh Trung tâm" : req.branchName().trim();
        String branchType = "OFFICE".equals(nextOrgType) ? "OFFICE"
                : ("CAFE".equals(nextOrgType) ? "CAFE"
                : ("OFFICE".equalsIgnoreCase(req.branchType()) ? "OFFICE" : "CAFE"));
        String branchId = "br-onboard-" + UUID.randomUUID().toString().substring(0, 6);
        BranchDto firstBranch = new BranchDto(branchId, branchName, 10.7769, 106.7009, 200, List.of("00:1A:2B:3C:4D:5E"), branchType);
        branches.put(branchId, firstBranch);

        List<String> allBranchIds = new ArrayList<>(branches.keySet());
        UserDto ownerUser = new UserDto(
                "u-own-" + UUID.randomUUID().toString().substring(0, 6),
                "OWN" + userSeq.incrementAndGet(),
                req.ownerName().trim(),
                ownerEmail,
                "OWNER",
                "MONTHLY_FIXED"
        );
        StubAccount ownerAcc = new StubAccount(ownerUser, req.ownerPassword(), allBranchIds, true);
        accountsByEmail.put(ownerEmail, ownerAcc);

        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.ok(issueLoginData(ownerAcc), STUB_MODE));
    }

    @GetMapping("/organizations/mode")
    public ResponseEntity<ApiEnvelope<OrganizationModeDto>> getOrgMode(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValidBearer(authHeader)) {
            return unauthorized();
        }
        return ResponseEntity.ok(ApiEnvelope.ok(new OrganizationModeDto(currentOrgType, organizationName, branches.size()), STUB_MODE));
    }

    @PutMapping("/organizations/mode")
    public ResponseEntity<ApiEnvelope<OrganizationModeDto>> updateOrgMode(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody OrgModeRequest req
    ) {
        if (!isValidBearer(authHeader)) {
            return unauthorized();
        }
        StubAccount caller = resolveCaller(authHeader);
        if (caller == null || !ORG_ADMIN_ROLES.contains(caller.user().role().toUpperCase(Locale.ROOT))) {
            return forbidden("Chỉ Chủ hệ thống (OWNER) hoặc Quản trị viên (ADMIN) mới được thay đổi mô hình tổ chức.");
        }
        String next = normalizeOrgType(req != null ? req.orgType() : null);
        if (next == null) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_ORG_TYPE", "Mô hình tổ chức phải là OFFICE, CAFE hoặc HYBRID.", false, Map.of(), STUB_MODE));
        }
        currentOrgType = next;
        if (req != null && req.organizationName() != null && !req.organizationName().isBlank()) {
            organizationName = req.organizationName().trim();
        }
        return ResponseEntity.ok(ApiEnvelope.ok(new OrganizationModeDto(currentOrgType, organizationName, branches.size()), STUB_MODE));
    }

    @GetMapping("/users")
    public ResponseEntity<ApiEnvelope<List<ManagedUserDto>>> listUsers(
            @RequestHeader(value = "Authorization", required = false) String authHeader
    ) {
        if (!isValidBearer(authHeader)) {
            return unauthorized();
        }
        StubAccount caller = resolveCaller(authHeader);
        if (caller == null || !WEB_ADMIN_ALLOWED_ROLES.contains(caller.user().role().toUpperCase(Locale.ROOT))) {
            return forbidden("Tài khoản không có quyền xem danh sách nhân sự.");
        }
        boolean tenantWide = ORG_ADMIN_ROLES.contains(caller.user().role().toUpperCase(Locale.ROOT))
                || Set.of("HR", "ACCOUNTANT").contains(caller.user().role().toUpperCase(Locale.ROOT));

        List<ManagedUserDto> list = accountsByEmail.values().stream()
                .filter(acc -> tenantWide || acc.branchIds().stream().anyMatch(caller.branchIds()::contains))
                .sorted(Comparator.comparing(acc -> acc.user().employeeCode()))
                .map(this::toManagedUserDto)
                .toList();
        return ResponseEntity.ok(ApiEnvelope.ok(list, STUB_MODE));
    }

    @PostMapping("/users")
    public ResponseEntity<ApiEnvelope<ManagedUserDto>> createUser(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody CreateUserRequest req
    ) {
        if (!isValidBearer(authHeader)) {
            return unauthorized();
        }
        StubAccount caller = resolveCaller(authHeader);
        String callerRole = caller != null ? caller.user().role().toUpperCase(Locale.ROOT) : "";
        if (!USER_PROVISION_ROLES.contains(callerRole)) {
            return forbidden("Chỉ OWNER, ADMIN hoặc HR mới được tạo tài khoản mới.");
        }
        if (req == null || isBlank(req.fullName()) || isBlank(req.email())) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_REQUEST", "Vui lòng nhập họ tên và email nhân sự.", false, Map.of(), STUB_MODE));
        }

        String targetRole = isBlank(req.role()) ? "EMPLOYEE" : req.role().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("OWNER", "ADMIN", "HR", "ACCOUNTANT", "MANAGER", "EMPLOYEE").contains(targetRole)) {
            return ResponseEntity.badRequest()
                    .body(ApiEnvelope.fail("INVALID_ROLE", "Vai trò không hợp lệ.", false, Map.of(), STUB_MODE));
        }
        if ("HR".equals(callerRole) && ORG_ADMIN_ROLES.contains(targetRole)) {
            return forbidden("Nhân sự (HR) không có quyền cấp tài khoản OWNER hoặc ADMIN.");
        }

        String normalizedEmail = req.email().trim().toLowerCase(Locale.ROOT);
        if (accountsByEmail.containsKey(normalizedEmail)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiEnvelope.fail("EMAIL_EXISTS", "Email đã tồn tại trong hệ thống.", false, Map.of(), STUB_MODE));
        }

        String empType = "HOURLY_SHIFT".equalsIgnoreCase(req.employmentType()) ? "HOURLY_SHIFT" : "MONTHLY_FIXED";
        List<String> assignedBranchIds = resolveBranchesForRole(targetRole, req.defaultBranchId());
        String password = isBlank(req.password()) ? "123456" : req.password().trim();

        UserDto newUser = new UserDto(
                "u-" + UUID.randomUUID().toString().substring(0, 8),
                ("NV" + userSeq.incrementAndGet()),
                req.fullName().trim(),
                normalizedEmail,
                targetRole,
                empType
        );
        StubAccount created = new StubAccount(newUser, password, assignedBranchIds, true);
        accountsByEmail.put(normalizedEmail, created);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.ok(toManagedUserDto(created), STUB_MODE));
    }

    @PutMapping("/users/{userId}/access")
    public ResponseEntity<ApiEnvelope<ManagedUserDto>> updateUserAccess(
            @PathVariable String userId,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody UpdateUserAccessRequest req
    ) {
        if (!isValidBearer(authHeader)) {
            return unauthorized();
        }
        StubAccount caller = resolveCaller(authHeader);
        String callerRole = caller != null ? caller.user().role().toUpperCase(Locale.ROOT) : "";
        if (!USER_PROVISION_ROLES.contains(callerRole)) {
            return forbidden("Chỉ OWNER, ADMIN hoặc HR mới được chỉnh sửa quyền tài khoản.");
        }
        Optional<StubAccount> found = accountsByEmail.values().stream()
                .filter(acc -> acc.user().id().equals(userId))
                .findFirst();
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiEnvelope.fail("USER_NOT_FOUND", "Không tìm thấy nhân sự.", false, Map.of(), STUB_MODE));
        }

        StubAccount existing = found.get();
        String nextRole = !isBlank(req.role()) ? req.role().trim().toUpperCase(Locale.ROOT) : existing.user().role();
        if ("HR".equals(callerRole) && ORG_ADMIN_ROLES.contains(nextRole)) {
            return forbidden("Nhân sự (HR) không có quyền nâng quyền lên OWNER hoặc ADMIN.");
        }
        String nextEmpType = !isBlank(req.employmentType()) ? req.employmentType().trim().toUpperCase(Locale.ROOT) : existing.user().employmentType();
        List<String> nextBranches = !isBlank(req.defaultBranchId())
                ? resolveBranchesForRole(nextRole, req.defaultBranchId())
                : existing.branchIds();
        boolean nextActive = req.active() != null ? req.active() : existing.active();

        UserDto updatedUser = new UserDto(
                existing.user().id(),
                existing.user().employeeCode(),
                existing.user().fullName(),
                existing.user().email(),
                nextRole,
                nextEmpType
        );
        StubAccount updated = new StubAccount(updatedUser, existing.password(), nextBranches, nextActive);
        accountsByEmail.put(existing.user().email(), updated);
        return ResponseEntity.ok(ApiEnvelope.ok(toManagedUserDto(updated), STUB_MODE));
    }

    @PostMapping("/auth/refresh")
    public ResponseEntity<ApiEnvelope<RefreshData>> refresh(@RequestBody RefreshRequest req) {
        if (req == null || req.refreshToken() == null || !validRefreshTokens.remove(req.refreshToken())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiEnvelope.fail("AUTH_TOKEN_EXPIRED", "Refresh token không hợp lệ hoặc đã bị thu hồi.", false, Map.of(), STUB_MODE));
        }
        String rolePrefix = req.refreshToken().contains("STUB_MGR_") ? "STUB_MGR_" : "STUB_EMP_";
        String newAccess = rolePrefix + UUID.randomUUID();
        String newRefresh = "STUB_REF_" + rolePrefix + UUID.randomUUID();
        validRefreshTokens.add(newRefresh);
        return ResponseEntity.ok(ApiEnvelope.ok(new RefreshData(newAccess, newRefresh), STUB_MODE));
    }

    @PutMapping("/branches/{branchId}/location-wifi")
    public ResponseEntity<ApiEnvelope<BranchDto>> updateBranchLocationWifi(
            @PathVariable String branchId,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody BranchLocationWifiRequest req
    ) {
        if (!isValidBearer(authHeader)) {
            return unauthorized();
        }
        StubAccount caller = resolveCaller(authHeader);
        String callerRole = caller != null ? caller.user().role().toUpperCase(Locale.ROOT) : "";
        if (!Set.of("OWNER", "ADMIN", "MANAGER").contains(callerRole)) {
            return forbidden("Chỉ OWNER, ADMIN hoặc MANAGER mới được ghim GPS & Wi-Fi chi nhánh.");
        }
        BranchDto existing = branches.get(branchId);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiEnvelope.fail("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh: " + branchId, false, Map.of(), STUB_MODE));
        }
        if ("MANAGER".equals(callerRole) && !caller.branchIds().contains(branchId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiEnvelope.fail("BRANCH_ACCESS_DENIED", "Quản lý chỉ được cấu hình chi nhánh mình phụ trách.", false, Map.of("branchId", branchId), STUB_MODE));
        }
        BranchDto updated = new BranchDto(
                existing.id(),
                existing.name(),
                req.latitude(),
                req.longitude(),
                req.geofenceRadiusMeters() > 0 ? req.geofenceRadiusMeters() : existing.geofenceRadiusMeters(),
                req.approvedBssids() != null ? req.approvedBssids() : existing.approvedBssids(),
                existing.branchType()
        );
        branches.put(branchId, updated);
        return ResponseEntity.ok(ApiEnvelope.ok(updated, STUB_MODE));
    }

    @PostMapping("/biometrics/enroll")
    public ResponseEntity<ApiEnvelope<FaceEnrollData>> enrollFace(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody FaceEnrollRequest req
    ) {
        if (!isValidBearer(authHeader)) {
            return unauthorized();
        }
        if (req == null || !req.livenessPassed() || req.faceEmbedding() == null || req.faceEmbedding().isEmpty()) {
            return ResponseEntity.unprocessableEntity()
                    .body(ApiEnvelope.fail("LIVENESS_FAILED", "Khuôn mặt chưa đạt Liveness hoặc thiếu vector sinh trắc.", false, Map.of(), STUB_MODE));
        }
        FaceEnrollData data = new FaceEnrollData(
                "fp-" + UUID.randomUUID(),
                "ACTIVE",
                req.modelVersion() != null ? req.modelVersion() : "mlkit-v1"
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.ok(data, STUB_MODE));
    }

    private LoginData issueLoginData(StubAccount account) {
        UserDto user = account.user();
        String role = user.role().toUpperCase(Locale.ROOT);
        String prefix;
        if (ORG_ADMIN_ROLES.contains(role)) {
            prefix = "STUB_MGR_OWN_";
        } else if ("HR".equals(role) || "ACCOUNTANT".equals(role)) {
            prefix = "STUB_MGR_HR_";
        } else if ("MANAGER".equals(role)) {
            prefix = account.branchIds().contains("br-cafe-q1") ? "STUB_MGR_CAFE_" : "STUB_MGR_OFF_";
        } else if ("MONTHLY_FIXED".equalsIgnoreCase(user.employmentType()) && account.branchIds().contains("br-cafe-q1")) {
            prefix = "STUB_EMP_CF_FT_";
        } else if (account.branchIds().contains("br-office-hq")) {
            prefix = "STUB_EMP_OFF_";
        } else {
            prefix = "STUB_EMP_";
        }

        String accessToken = prefix + UUID.randomUUID();
        String refreshToken = "STUB_REF_" + prefix + UUID.randomUUID();
        validRefreshTokens.add(refreshToken);
        tokenToEmail.put(accessToken, user.email());

        List<BranchDto> userBranches = (ORG_ADMIN_ROLES.contains(role) || Set.of("HR", "ACCOUNTANT").contains(role))
                ? new ArrayList<>(branches.values())
                : account.branchIds().stream().map(branches::get).filter(Objects::nonNull).toList();

        return new LoginData(accessToken, refreshToken, user, userBranches, currentOrgType);
    }

    private StubAccount resolveCaller(String authHeader) {
        String rawToken = authHeader.substring("Bearer ".length()).trim();
        String mappedEmail = tokenToEmail.get(rawToken);
        if (mappedEmail != null && accountsByEmail.containsKey(mappedEmail)) {
            return accountsByEmail.get(mappedEmail);
        }
        if (rawToken.startsWith("STUB_MGR_OWN_")) return accountsByEmail.get("owner@demo.vn");
        if (rawToken.startsWith("STUB_MGR_HR_")) return accountsByEmail.get("hr@demo.vn");
        if (rawToken.startsWith("STUB_MGR_")) return accountsByEmail.get("manager@demo.vn");
        if (rawToken.startsWith("STUB_EMP_")) return accountsByEmail.get("cafe_emp@demo.vn");
        return null;
    }

    private List<String> resolveBranchesForRole(String role, String requestedBranchId) {
        if (ORG_ADMIN_ROLES.contains(role) || Set.of("HR", "ACCOUNTANT").contains(role)) {
            return new ArrayList<>(branches.keySet());
        }
        if (!isBlank(requestedBranchId) && branches.containsKey(requestedBranchId)) {
            return List.of(requestedBranchId);
        }
        return branches.keySet().stream().limit(1).toList();
    }

    private ManagedUserDto toManagedUserDto(StubAccount acc) {
        String primaryBranchId = acc.branchIds().isEmpty() ? "" : acc.branchIds().get(0);
        BranchDto b = branches.get(primaryBranchId);
        String branchLabel = (ORG_ADMIN_ROLES.contains(acc.user().role()) || Set.of("HR", "ACCOUNTANT").contains(acc.user().role()))
                ? "Toàn tổ chức (" + branches.size() + " chi nhánh)"
                : (b != null ? b.name() : primaryBranchId);
        return new ManagedUserDto(
                acc.user().id(),
                acc.user().employeeCode(),
                acc.user().fullName(),
                acc.user().email(),
                acc.user().role(),
                acc.user().employmentType(),
                primaryBranchId,
                branchLabel,
                acc.active()
        );
    }

    private boolean isValidBearer(String authHeader) {
        return authHeader != null && authHeader.startsWith("Bearer STUB_");
    }

    private String normalizeOrgType(String raw) {
        if (raw == null) return null;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return Set.of("OFFICE", "CAFE", "HYBRID").contains(up) ? up : null;
    }

    private boolean isBlank(String val) {
        return val == null || val.trim().isEmpty();
    }

    private <T> ResponseEntity<ApiEnvelope<T>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiEnvelope.fail("AUTH_TOKEN_EXPIRED", "Thiếu hoặc hết hạn JWT.", false, Map.of(), STUB_MODE));
    }

    private <T> ResponseEntity<ApiEnvelope<T>> forbidden(String msg) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiEnvelope.fail("FORBIDDEN", msg, false, Map.of(), STUB_MODE));
    }
}
