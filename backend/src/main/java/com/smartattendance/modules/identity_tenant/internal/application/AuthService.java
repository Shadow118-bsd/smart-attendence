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
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Authentication, JWT issuance, Refresh Token Rotation with Reuse Detection,
 * 1:1 Device Binding (+ EC P-256 public key pinning), and Step-Up Password Change.
 */
@Service
@Profile("!dev-stub")
public class AuthService {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final IdentityStorePort store;
    private final AuditNotificationPort auditNotification;
    private final JwtTokenProvider jwtTokenProvider;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public AuthService(
            IdentityStorePort store,
            AuditNotificationPort auditNotification,
            JwtTokenProvider jwtTokenProvider,
            PasswordEncoder passwordEncoder,
            Clock clock
    ) {
        this.store = store;
        this.auditNotification = auditNotification;
        this.jwtTokenProvider = jwtTokenProvider;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = AppException.class)
    public LoginData login(LoginRequest req, String deviceIdHeader) {
        Instant now = Instant.now(clock);
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        UserAccount user = store.findUserByEmail(email)
                .orElseThrow(() -> AppException.unauthorized("AUTH_INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng."));

        if (!passwordEncoder.matches(req.password(), user.passwordHash())) {
            auditNotification.recordAudit(
                    user.tenantId(), user.id(), "USER_LOGIN_FAILED", "USER", user.id().toString(),
                    "DENIED", Map.of("reason", "INVALID_PASSWORD")
            );
            throw AppException.unauthorized("AUTH_INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng.");
        }

        if ("PENDING_APPROVAL".equalsIgnoreCase(user.joinStatus())) {
            auditNotification.recordAudit(
                    user.tenantId(), user.id(), "USER_LOGIN_PENDING_APPROVAL", "USER", user.id().toString(),
                    "DENIED", Map.of("joinStatus", "PENDING_APPROVAL")
            );
            throw AppException.forbidden(
                    "JOIN_PENDING_APPROVAL",
                    "Tài khoản đang chờ quản lý chi nhánh duyệt tham gia."
            );
        }
        if ("REJECTED".equalsIgnoreCase(user.joinStatus())) {
            throw AppException.forbidden(
                    "JOIN_REJECTED",
                    "Yêu cầu tham gia chi nhánh của bạn đã bị từ chối."
            );
        }
        if (!user.active()) {
            throw AppException.unauthorized("AUTH_INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng.");
        }

        boolean isWebAdmin = "WEB_ADMIN".equalsIgnoreCase(req.clientPlatform());
        if (isWebAdmin && !IdentityAccessPolicy.isAllowedOnWebAdmin(user.role())) {
            auditNotification.recordAudit(
                    user.tenantId(), user.id(), "LOGIN_WEB_ADMIN_DENIED", "USER", user.id().toString(),
                    "DENIED", Map.of("role", user.role(), "platform", "WEB_ADMIN")
            );
            throw AppException.forbidden(
                    "WEB_ADMIN_FORBIDDEN",
                    "Tài khoản nhân viên chỉ sử dụng ứng dụng di động."
            );
        }

        if (!isWebAdmin && deviceIdHeader != null && !deviceIdHeader.isBlank()) {
            enforceDeviceBinding(user, deviceIdHeader.trim(), req.devicePublicKey(), now);
        }

        AuthenticatedPrincipal principal = toPrincipal(user);
        String accessToken = jwtTokenProvider.createAccessToken(principal);
        String refreshToken = issueRefreshToken(user.tenantId(), user.id(), now);

        String orgType = store.findOrganizationById(user.tenantId())
                .map(Organization::orgType)
                .orElse("HYBRID");
        List<BranchDto> assignedBranches = loadAssignedBranches(user);

        auditNotification.recordAudit(
                user.tenantId(), user.id(), "USER_LOGIN", "USER", user.id().toString(),
                "SUCCESS", Map.of("platform", isWebAdmin ? "WEB_ADMIN" : "MOBILE", "role", user.role())
        );

        return new LoginData(accessToken, refreshToken, toUserDto(user), assignedBranches, orgType);
    }

    @Transactional(noRollbackFor = AppException.class)
    public RefreshData refresh(RefreshRequest req) {
        Instant now = Instant.now(clock);
        String tokenHash = jwtTokenProvider.sha256Hex(req.refreshToken().trim());
        RefreshTokenRecord existing = store.findRefreshTokenByHash(tokenHash)
                .orElseThrow(() -> AppException.unauthorized("AUTH_TOKEN_EXPIRED", "Phiên đăng nhập đã hết hạn."));

        if (existing.revoked()) {
            store.revokeAllActiveRefreshTokens(existing.tenantId(), existing.userId());
            auditNotification.recordAudit(
                    existing.tenantId(), existing.userId(), "REFRESH_TOKEN_REUSE_DETECTED", "SESSION",
                    existing.id().toString(), "DENIED", Map.of("actionTaken", "REVOKED_ALL_SESSIONS")
            );
            throw AppException.unauthorized("AUTH_TOKEN_EXPIRED", "Phiên đăng nhập không hợp lệ, vui lòng đăng nhập lại.");
        }

        if (existing.expiresAt().isBefore(now)) {
            store.revokeRefreshToken(existing.id());
            throw AppException.unauthorized("AUTH_TOKEN_EXPIRED", "Phiên đăng nhập đã hết hạn.");
        }

        store.revokeRefreshToken(existing.id());

        UserAccount user = store.findUserById(existing.tenantId(), existing.userId())
                .filter(UserAccount::active)
                .orElseThrow(() -> AppException.unauthorized("AUTH_TOKEN_EXPIRED", "Tài khoản không còn hoạt động."));

        String newAccess = jwtTokenProvider.createAccessToken(toPrincipal(user));
        String newRefresh = issueRefreshToken(user.tenantId(), user.id(), now);
        return new RefreshData(newAccess, newRefresh);
    }

    @Transactional
    public void logout(AuthenticatedPrincipal principal, String rawRefreshToken) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String hash = jwtTokenProvider.sha256Hex(rawRefreshToken.trim());
            store.findRefreshTokenByHash(hash)
                    .filter(t -> t.tenantId().equals(principal.tenantId()) && t.userId().equals(principal.userId()))
                    .ifPresent(t -> store.revokeRefreshToken(t.id()));
        } else {
            store.revokeAllActiveRefreshTokens(principal.tenantId(), principal.userId());
        }
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "USER_LOGOUT", "SESSION",
                principal.userId().toString(), "SUCCESS", Map.of()
        );
    }

    @Transactional
    public void changePassword(AuthenticatedPrincipal principal, ChangePasswordRequest req) {
        Instant now = Instant.now(clock);
        UserAccount user = store.findUserById(principal.tenantId(), principal.userId())
                .filter(UserAccount::active)
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy tài khoản."));

        if (!passwordEncoder.matches(req.currentPassword(), user.passwordHash())) {
            throw AppException.unauthorized("AUTH_INVALID_CREDENTIALS", "Mật khẩu hiện tại không đúng.");
        }
        if (req.currentPassword().equals(req.newPassword())) {
            throw AppException.badRequest("VALIDATION_ERROR", "Mật khẩu mới phải khác mật khẩu hiện tại.");
        }

        String newHash = passwordEncoder.encode(req.newPassword());
        store.updateUserPasswordHash(principal.tenantId(), principal.userId(), newHash, now);
        int revokedCount = store.revokeAllActiveRefreshTokens(principal.tenantId(), principal.userId());

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "PASSWORD_CHANGED", "USER",
                principal.userId().toString(), "SUCCESS", Map.of("revokedSessions", revokedCount)
        );
        auditNotification.sendNotification(
                principal.tenantId(), principal.userId(), "SECURITY_ALERT",
                "Mật khẩu đã được thay đổi",
                "Mật khẩu tài khoản của bạn vừa được cập nhật và các phiên đăng nhập cũ đã bị đăng xuất."
        );
    }

    private void enforceDeviceBinding(UserAccount user, String deviceId, String rawPublicKey, Instant now) {
        String normalizedKey = normalizeAndValidatePublicKey(rawPublicKey);
        List<UserDevice> activeDevices = store.findActiveDevices(user.tenantId(), user.id());
        if (activeDevices.isEmpty()) {
            store.bindDevice(new UserDevice(
                    TimeOrderedUuid.create(now), user.tenantId(), user.id(),
                    deviceId, "Mobile Device", normalizedKey, "ACTIVE", now, null
            ));
            auditNotification.recordAudit(
                    user.tenantId(), user.id(), "DEVICE_BOUND", "USER_DEVICE", deviceId,
                    "SUCCESS", Map.of("hasPublicKey", normalizedKey != null)
            );
            return;
        }

        UserDevice matching = activeDevices.stream()
                .filter(d -> deviceId.equals(d.deviceId()))
                .findFirst()
                .orElse(null);
        if (matching == null) {
            auditNotification.recordAudit(
                    user.tenantId(), user.id(), "LOGIN_DEVICE_MISMATCH", "USER_DEVICE", deviceId,
                    "DENIED", Map.of("boundDeviceCount", activeDevices.size())
            );
            throw AppException.forbidden(
                    "DEVICE_MISMATCH",
                    "Tài khoản đang gắn với thiết bị khác. Vui lòng gửi yêu cầu đặt lại thiết bị."
            );
        }

        if (normalizedKey != null && (matching.publicKeySpki() == null || matching.publicKeySpki().isBlank())) {
            store.updateDevicePublicKey(user.tenantId(), matching.id(), normalizedKey);
        }
    }

    private String normalizeAndValidatePublicKey(String rawPublicKey) {
        if (rawPublicKey == null || rawPublicKey.isBlank()) {
            return null;
        }
        String trimmed = rawPublicKey.trim();
        if (IdentityAccessPolicy.parseEcP256PublicKey(trimmed).isEmpty()) {
            throw AppException.badRequest("VALIDATION_ERROR", "Khóa ký thiết bị không đúng định dạng EC P-256.");
        }
        return trimmed;
    }

    String issueRefreshToken(UUID tenantId, UUID userId, Instant now) {
        String raw = jwtTokenProvider.generateOpaqueRefreshToken();
        String hash = jwtTokenProvider.sha256Hex(raw);
        Instant expiresAt = now.plus(jwtTokenProvider.getRefreshTokenTtlDays(), ChronoUnit.DAYS);
        store.saveRefreshToken(new RefreshTokenRecord(
                TimeOrderedUuid.create(now), tenantId, userId, hash, expiresAt, false, now
        ));
        return raw;
    }

    List<BranchDto> loadAssignedBranches(UserAccount user) {
        List<Branch> all = store.findBranchesByTenant(user.tenantId());
        List<Branch> visible = IdentityAccessPolicy.isTenantWide(user.role())
                ? all
                : all.stream().filter(b -> b.id().equals(user.defaultBranchId())).toList();
        Map<UUID, List<String>> bssids = store.findActiveBssidsByBranches(
                user.tenantId(), visible.stream().map(Branch::id).toList()
        );
        return visible.stream()
                .map(b -> toBranchDto(b, bssids.getOrDefault(b.id(), List.of())))
                .toList();
    }

    static BranchDto toBranchDto(Branch b, List<String> bssids) {
        String closing = b.closingTime() != null ? HH_MM.format(b.closingTime()) : null;
        return new BranchDto(
                b.id().toString(), b.name(), b.address(), b.latitude(), b.longitude(),
                b.geofenceRadiusMeters(), bssids, b.branchType(), closing,
                b.maxTempOutCount(), b.maxTempOutMinutes()
        );
    }

    static AuthenticatedPrincipal toPrincipal(UserAccount user) {
        return new AuthenticatedPrincipal(
                user.id(), user.tenantId(), user.email(), user.role(), user.employmentType(), user.defaultBranchId()
        );
    }

    static UserDto toUserDto(UserAccount user) {
        return new UserDto(
                user.id().toString(), user.employeeCode(), user.fullName(),
                user.email(), user.role(), user.employmentType()
        );
    }
}
