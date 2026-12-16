package com.smartattendance.modules.identity_tenant.internal.application;

import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.internal.application.port.IdentityStorePort;
import com.smartattendance.modules.identity_tenant.internal.domain.BranchInvitePolicy;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityAccessPolicy;
import com.smartattendance.modules.identity_tenant.internal.domain.IdentityModels.*;
import com.smartattendance.modules.identity_tenant.internal.presentation.IdentityDtos.*;
import com.smartattendance.shared.TimeOrderedUuid;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * User provisioning, RBAC/ABAC access management, self-profile (including read-only hourly rate),
 * and employee directory.
 */
@Service
@Profile("!dev-stub")
public class UserManagementService {

    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 200;
    private static final DateTimeFormatter JOIN_DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final IdentityStorePort store;
    private final AuditNotificationPort auditNotification;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public UserManagementService(
            IdentityStorePort store,
            AuditNotificationPort auditNotification,
            PasswordEncoder passwordEncoder,
            Clock clock
    ) {
        this.store = store;
        this.auditNotification = auditNotification;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ManagedUserDto> listUsers(
            AuthenticatedPrincipal principal,
            String roleFilter,
            UUID branchIdFilter,
            Integer limitParam
    ) {
        int limit = normalizeLimit(limitParam);
        List<UserAccount> users;
        if (IdentityAccessPolicy.isTenantWide(principal.role())) {
            users = branchIdFilter != null
                    ? store.findUsersByBranch(principal.tenantId(), branchIdFilter)
                    : store.findUsersByTenant(principal.tenantId());
        } else {
            if (principal.defaultBranchId() == null) {
                return List.of();
            }
            if (branchIdFilter != null && !branchIdFilter.equals(principal.defaultBranchId())) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn chỉ có thể xem nhân sự tại chi nhánh được phụ trách.");
            }
            users = store.findUsersByBranch(principal.tenantId(), principal.defaultBranchId());
        }

        Map<UUID, String> branchNames = store.findBranchesByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(Branch::id, Branch::name, (a, b) -> a));

        return users.stream()
                .filter(u -> roleFilter == null || roleFilter.isBlank() || u.role().equalsIgnoreCase(roleFilter.trim()))
                .limit(limit)
                .map(u -> toManagedUserDto(u, branchNames))
                .toList();
    }

    @Transactional(noRollbackFor = AppException.class)
    public ManagedUserDto createUser(AuthenticatedPrincipal principal, CreateUserRequest req) {
        String targetRole = (req.role() == null || req.role().isBlank())
                ? "EMPLOYEE"
                : req.role().trim().toUpperCase(Locale.ROOT);
        if (!IdentityAccessPolicy.isValidRole(targetRole)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Vai trò nhân sự không hợp lệ.");
        }
        if (!IdentityAccessPolicy.canProvisionTargetRole(principal.role(), targetRole)) {
            auditNotification.recordAudit(
                    principal.tenantId(), principal.userId(), "USER_CREATE_DENIED", "USER",
                    req.email().trim().toLowerCase(Locale.ROOT), "DENIED",
                    Map.of("callerRole", principal.role(), "targetRole", targetRole)
            );
            throw AppException.forbidden("FORBIDDEN", "Bạn không có quyền cấp vai trò này.");
        }

        String empType = (req.employmentType() == null || req.employmentType().isBlank())
                ? "MONTHLY_FIXED"
                : req.employmentType().trim().toUpperCase(Locale.ROOT);
        if (!IdentityAccessPolicy.isValidEmploymentType(empType)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Hình thức làm việc phải là MONTHLY_FIXED hoặc HOURLY_SHIFT.");
        }

        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (store.existsUserByEmailInTenant(principal.tenantId(), email) || store.findUserByEmail(email).isPresent()) {
            throw AppException.conflict("EMAIL_ALREADY_EXISTS", "Email này đã tồn tại trong hệ thống.");
        }

        Branch targetBranch = resolveTargetBranch(principal, req.defaultBranchId());
        Instant now = Instant.now(clock);
        long nextSeq = store.countUsersByTenant(principal.tenantId()) + 1;
        String employeeCode = String.format("EMP-%03d", nextSeq);
        String rawPassword = (req.password() == null || req.password().isBlank()) ? "123456" : req.password();
        BigDecimal hourlyRate = validateHourlyRate(req.hourlyRate());
        String jobTitle = (req.jobTitle() == null || req.jobTitle().isBlank()) ? null : req.jobTitle().trim();
        boolean branchLocked = req.branchLocked() != null
                ? req.branchLocked()
                : ("CAFE".equalsIgnoreCase(targetBranch.branchType()) && ("EMPLOYEE".equals(targetRole) || "MANAGER".equals(targetRole)));

        UUID userId = TimeOrderedUuid.create(now);
        UserAccount saved = store.saveUser(new UserAccount(
                userId, principal.tenantId(), targetBranch.id(), employeeCode, req.fullName().trim(),
                email, passwordEncoder.encode(rawPassword), targetRole, empType, true,
                branchLocked, "APPROVED", hourlyRate, jobTitle, now, now
        ));

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "USER_CREATED", "USER",
                saved.id().toString(), "SUCCESS",
                Map.of("role", saved.role(), "employmentType", saved.employmentType(), "branchId", targetBranch.id().toString())
        );

        return toManagedUserDto(saved, Map.of(targetBranch.id(), targetBranch.name()));
    }

    @Transactional
    public ManagedUserDto updateUserAccess(
            AuthenticatedPrincipal principal,
            UUID targetUserId,
            UpdateUserAccessRequest req
    ) {
        UserAccount existing = store.findUserById(principal.tenantId(), targetUserId)
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy nhân sự."));

        if ("HR".equalsIgnoreCase(principal.role()) && IdentityAccessPolicy.isOrgAdmin(existing.role())) {
            throw AppException.forbidden("FORBIDDEN", "HR không thể chỉnh sửa tài khoản chủ doanh nghiệp hoặc quản trị viên.");
        }
        if ("ADMIN".equalsIgnoreCase(principal.role()) && IdentityAccessPolicy.isOwner(existing.role())) {
            throw AppException.forbidden("FORBIDDEN", "Quản trị vận hành/IT (ADMIN) không thể chỉnh sửa tài khoản Chủ doanh nghiệp (OWNER).");
        }

        String nextRole = existing.role();
        if (req.role() != null && !req.role().isBlank()) {
            String candidate = req.role().trim().toUpperCase(Locale.ROOT);
            if (!IdentityAccessPolicy.isValidRole(candidate)) {
                throw AppException.badRequest("VALIDATION_ERROR", "Vai trò nhân sự không hợp lệ.");
            }
            if (!IdentityAccessPolicy.canProvisionTargetRole(principal.role(), candidate)) {
                throw AppException.forbidden("FORBIDDEN", "Bạn không có quyền cấp vai trò này.");
            }
            nextRole = candidate;
        }

        String nextEmpType = existing.employmentType();
        if (req.employmentType() != null && !req.employmentType().isBlank()) {
            String candidate = req.employmentType().trim().toUpperCase(Locale.ROOT);
            if (!IdentityAccessPolicy.isValidEmploymentType(candidate)) {
                throw AppException.badRequest("VALIDATION_ERROR", "Hình thức làm việc không hợp lệ.");
            }
            nextEmpType = candidate;
        }

        UUID nextBranchId = existing.defaultBranchId();
        if (req.defaultBranchId() != null && !req.defaultBranchId().isBlank()) {
            UUID parsedBranchId = parseUuid(req.defaultBranchId(), "Mã chi nhánh không hợp lệ.");
            store.findBranchById(principal.tenantId(), parsedBranchId)
                    .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh."));
            nextBranchId = parsedBranchId;
        }

        BigDecimal nextHourlyRate = validateHourlyRate(req.hourlyRate());
        Instant now = Instant.now(clock);
        UserAccount updated = store.updateUserAccess(
                principal.tenantId(), targetUserId, nextRole, nextEmpType, nextBranchId,
                req.active(), req.branchLocked(), nextHourlyRate, req.jobTitle(), now
        );

        if (Boolean.FALSE.equals(req.active())) {
            store.revokeAllActiveRefreshTokens(principal.tenantId(), targetUserId);
        }

        String branchName = updated.defaultBranchId() == null ? "" : store.findBranchById(principal.tenantId(), updated.defaultBranchId())
                .map(Branch::name).orElse("");

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "USER_ACCESS_UPDATED", "USER",
                updated.id().toString(), "SUCCESS",
                Map.of("role", updated.role(), "employmentType", updated.employmentType(), "active", updated.active())
        );

        return toManagedUserDto(updated, updated.defaultBranchId() == null ? Map.of() : Map.of(updated.defaultBranchId(), branchName));
    }

    @Transactional
    public ManagedUserDto updatePayRate(
            AuthenticatedPrincipal principal,
            UUID targetUserId,
            UpdatePayRateRequest req
    ) {
        UserAccount existing = store.findUserById(principal.tenantId(), targetUserId)
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy nhân sự."));

        String nextEmpType = existing.employmentType();
        if (req.employmentType() != null && !req.employmentType().isBlank()) {
            String candidate = req.employmentType().trim().toUpperCase(Locale.ROOT);
            if (!IdentityAccessPolicy.isValidEmploymentType(candidate)) {
                throw AppException.badRequest("VALIDATION_ERROR", "Hình thức tính lương phải là MONTHLY_FIXED hoặc HOURLY_SHIFT.");
            }
            nextEmpType = candidate;
        }

        BigDecimal nextHourlyRate = validateHourlyRate(req.hourlyRate());
        Instant now = Instant.now(clock);
        UserAccount updated = store.updateUserAccess(
                principal.tenantId(), targetUserId, existing.role(), nextEmpType, existing.defaultBranchId(),
                existing.active(), existing.branchLocked(), nextHourlyRate, existing.jobTitle(), now
        );

        String branchName = updated.defaultBranchId() == null ? "" : store.findBranchById(principal.tenantId(), updated.defaultBranchId())
                .map(Branch::name).orElse("");

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "USER_PAY_RATE_UPDATED", "USER",
                updated.id().toString(), "SUCCESS",
                Map.of(
                        "employmentType", updated.employmentType(),
                        "hourlyRate", updated.hourlyRate() != null ? updated.hourlyRate().toPlainString() : "NONE"
                )
        );

        return toManagedUserDto(updated, updated.defaultBranchId() == null ? Map.of() : Map.of(updated.defaultBranchId(), branchName));
    }

    @Transactional(readOnly = true)
    public UserProfileDetailDto getProfile(AuthenticatedPrincipal principal) {
        UserAccount user = store.findUserById(principal.tenantId(), principal.userId())
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy hồ sơ cá nhân."));
        String orgType = store.findOrganizationById(principal.tenantId()).map(Organization::orgType).orElse("HYBRID");
        Branch branch = user.defaultBranchId() == null ? null
                : store.findBranchById(principal.tenantId(), user.defaultBranchId()).orElse(null);
        int wifiCount = branch == null ? 0 : store.findActiveBssidsByBranch(principal.tenantId(), branch.id()).size();
        String deviceName = store.findActiveDevices(principal.tenantId(), principal.userId()).stream()
                .findFirst().map(UserDevice::deviceName).orElse("Chưa gắn thiết bị");

        return new UserProfileDetailDto(
                user.id().toString(),
                user.employeeCode(),
                user.fullName(),
                user.email(),
                user.role(),
                roleDisplayLabel(user.role()),
                user.employmentType(),
                orgType,
                branch != null && "CAFE".equals(branch.branchType()) ? "Vận hành Cửa hàng" : "Văn phòng",
                branch != null ? branch.name() : "Chưa gán chi nhánh",
                "HOURLY_SHIFT".equals(user.employmentType()) ? "Bán thời gian theo ca" : "Toàn thời gian",
                "HOURLY_SHIFT".equals(user.employmentType()) ? "Tính công theo giờ ca" : "Tính công cố định tháng",
                user.createdAt() != null ? JOIN_DATE_FMT.format(user.createdAt()) : "",
                false,
                deviceName,
                12.0,
                wifiCount,
                branch != null ? branch.geofenceRadiusMeters() : 100,
                user.hourlyRate(),
                user.jobTitle(),
                BranchInvitePolicy.formatDisplayNameWithTitle(user.fullName(), user.jobTitle(), user.role()),
                user.branchLocked()
        );
    }

    @Transactional(readOnly = true)
    public List<DirectoryEmployeeDto> listDirectory(
            AuthenticatedPrincipal principal,
            String query,
            Integer limitParam
    ) {
        int limit = normalizeLimit(limitParam);
        List<UserAccount> users = IdentityAccessPolicy.isTenantWide(principal.role())
                ? store.findUsersByTenant(principal.tenantId())
                : (principal.defaultBranchId() == null
                    ? List.of()
                    : store.findActiveUsersByBranch(principal.tenantId(), principal.defaultBranchId()));

        Map<UUID, Branch> branchMap = store.findBranchesByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(Branch::id, b -> b, (a, b) -> a));

        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return users.stream()
                .filter(UserAccount::active)
                .filter(u -> needle.isEmpty()
                        || u.fullName().toLowerCase(Locale.ROOT).contains(needle)
                        || u.employeeCode().toLowerCase(Locale.ROOT).contains(needle)
                        || u.email().toLowerCase(Locale.ROOT).contains(needle)
                        || (u.jobTitle() != null && u.jobTitle().toLowerCase(Locale.ROOT).contains(needle)))
                .limit(limit)
                .map(u -> {
                    Branch b = u.defaultBranchId() == null ? null : branchMap.get(u.defaultBranchId());
                    String workplace = b != null ? b.name() : "Chưa gán chi nhánh";
                    String dept = b != null && "CAFE".equals(b.branchType()) ? "Vận hành Cửa hàng" : "Văn phòng";
                    String title = (u.jobTitle() != null && !u.jobTitle().isBlank())
                            ? u.jobTitle() : roleDisplayLabel(u.role());
                    return new DirectoryEmployeeDto(
                            u.id().toString(),
                            computeInitials(u.fullName()),
                            u.fullName(),
                            u.employeeCode(),
                            title,
                            dept,
                            workplace,
                            "ACTIVE",
                            "Đang hoạt động",
                            ""
                    );
                })
                .toList();
    }

    private Branch resolveTargetBranch(AuthenticatedPrincipal principal, String branchIdRaw) {
        if (branchIdRaw != null && !branchIdRaw.isBlank()) {
            UUID branchId = parseUuid(branchIdRaw, "Mã chi nhánh không hợp lệ.");
            return store.findBranchById(principal.tenantId(), branchId)
                    .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh."));
        }
        if (principal.defaultBranchId() != null) {
            return store.findBranchById(principal.tenantId(), principal.defaultBranchId())
                    .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh mặc định."));
        }
        return store.findBranchesByTenant(principal.tenantId()).stream()
                .findFirst()
                .orElseThrow(() -> AppException.badRequest("BRANCH_REQUIRED", "Tổ chức chưa có chi nhánh nào."));
    }

    private BigDecimal validateHourlyRate(BigDecimal rate) {
        if (rate == null) return null;
        if (rate.compareTo(BigDecimal.ZERO) < 0) {
            throw AppException.badRequest("VALIDATION_ERROR", "Đơn giá lương giờ không được âm.");
        }
        return rate;
    }

    private ManagedUserDto toManagedUserDto(UserAccount u, Map<UUID, String> branchNames) {
        return new ManagedUserDto(
                u.id().toString(),
                u.employeeCode(),
                u.fullName(),
                u.email(),
                u.role(),
                u.employmentType(),
                u.defaultBranchId() == null ? null : u.defaultBranchId().toString(),
                u.defaultBranchId() == null ? "" : branchNames.getOrDefault(u.defaultBranchId(), ""),
                u.active(),
                u.branchLocked(),
                u.joinStatus(),
                u.hourlyRate(),
                u.jobTitle(),
                BranchInvitePolicy.formatDisplayNameWithTitle(u.fullName(), u.jobTitle(), u.role())
        );
    }

    private int normalizeLimit(Integer limitParam) {
        if (limitParam == null || limitParam <= 0) return DEFAULT_LIMIT;
        return Math.min(limitParam, MAX_LIMIT);
    }

    private UUID parseUuid(String raw, String message) {
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ex) {
            throw AppException.badRequest("VALIDATION_ERROR", message);
        }
    }

    private String roleDisplayLabel(String role) {
        return switch (role.toUpperCase(Locale.ROOT)) {
            case "OWNER" -> "Chủ doanh nghiệp";
            case "ADMIN" -> "Quản trị vận hành / IT";
            case "HR" -> "Nhân sự";
            case "ACCOUNTANT" -> "Kế toán";
            case "MANAGER" -> "Quản lý chi nhánh";
            default -> "Nhân viên";
        };
    }

    private String computeInitials(String fullName) {
        if (fullName == null || fullName.isBlank()) return "NV";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.ROOT);
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase(Locale.ROOT);
    }
}
