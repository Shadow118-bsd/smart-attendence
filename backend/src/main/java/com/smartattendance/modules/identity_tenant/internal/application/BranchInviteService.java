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
import com.smartattendance.shared.security.JwtTokenProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 1-hour Branch Invite links/codes, self-registration join workflow, 1-branch member lock enforcement,
 * join approval/rejection, and auditable branch unlink.
 */
@Service
@Profile("!dev-stub")
public class BranchInviteService {

    private static final BigDecimal DEFAULT_CAFE_HOURLY_RATE = new BigDecimal("20000");

    private final IdentityStorePort store;
    private final AuditNotificationPort auditNotification;
    private final AuthService authService;
    private final JwtTokenProvider jwtTokenProvider;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public BranchInviteService(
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
    public BranchInviteDto createInvite(
            AuthenticatedPrincipal principal,
            UUID branchId,
            CreateBranchInviteRequest req
    ) {
        if (!BranchInvitePolicy.canManageBranchInvites(principal.role(), principal.defaultBranchId(), branchId)) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền tạo mã mời cho chi nhánh này.");
        }
        Branch branch = store.findBranchById(principal.tenantId(), branchId)
                .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh."));

        Instant now = Instant.now(clock);
        Instant expiresAt = BranchInvitePolicy.computeExpiry(now);
        boolean requiresApproval = req == null || req.requiresApproval() == null || req.requiresApproval();

        String code = generateUniqueCode();
        BranchInvite saved = store.saveBranchInvite(new BranchInvite(
                TimeOrderedUuid.create(now), principal.tenantId(), branchId, code,
                principal.userId(), requiresApproval, expiresAt, null, "ACTIVE", now
        ));

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_INVITE_CREATED", "BRANCH_INVITE",
                saved.id().toString(), "SUCCESS",
                Map.of("branchId", branchId.toString(), "code", saved.code(),
                        "requiresApproval", saved.requiresApproval(), "expiresAt", expiresAt.toString())
        );

        String creatorName = store.findUserById(principal.tenantId(), principal.userId())
                .map(UserAccount::fullName).orElse("");
        return toInviteDto(saved, branch.name(), creatorName, now);
    }

    @Transactional(readOnly = true)
    public List<BranchInviteDto> listInvites(AuthenticatedPrincipal principal, UUID branchId) {
        Instant now = Instant.now(clock);
        List<BranchInvite> invites;
        if (branchId != null) {
            if (!IdentityAccessPolicy.canManagerAccessBranch(principal.role(), principal.defaultBranchId(), branchId)) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền xem mã mời của chi nhánh này.");
            }
            invites = store.findBranchInvitesByBranch(principal.tenantId(), branchId);
        } else if (IdentityAccessPolicy.isTenantWide(principal.role())) {
            invites = store.findBranchInvitesByTenant(principal.tenantId());
        } else if (principal.defaultBranchId() != null) {
            invites = store.findBranchInvitesByBranch(principal.tenantId(), principal.defaultBranchId());
        } else {
            return List.of();
        }

        Map<UUID, String> branchNames = store.findBranchesByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(Branch::id, Branch::name, (a, b) -> a));
        Map<UUID, String> userNames = store.findUsersByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(UserAccount::id, UserAccount::fullName, (a, b) -> a));

        return invites.stream()
                .map(inv -> toInviteDto(
                        inv,
                        branchNames.getOrDefault(inv.branchId(), ""),
                        userNames.getOrDefault(inv.createdBy(), ""),
                        now
                ))
                .toList();
    }

    @Transactional
    public BranchInviteDto revokeInvite(AuthenticatedPrincipal principal, UUID inviteId) {
        BranchInvite existing = store.findBranchInviteById(principal.tenantId(), inviteId)
                .orElseThrow(() -> AppException.notFound("INVITE_NOT_FOUND", "Không tìm thấy mã mời chi nhánh."));
        if (!BranchInvitePolicy.canManageBranchInvites(principal.role(), principal.defaultBranchId(), existing.branchId())) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền thu hồi mã mời của chi nhánh này.");
        }
        Instant now = Instant.now(clock);
        BranchInvite revoked = store.revokeBranchInvite(principal.tenantId(), inviteId, now);
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_INVITE_REVOKED", "BRANCH_INVITE",
                inviteId.toString(), "SUCCESS", Map.of("code", revoked.code(), "branchId", revoked.branchId().toString())
        );
        String branchName = store.findBranchById(principal.tenantId(), revoked.branchId()).map(Branch::name).orElse("");
        String creatorName = store.findUserById(principal.tenantId(), revoked.createdBy()).map(UserAccount::fullName).orElse("");
        return toInviteDto(revoked, branchName, creatorName, now);
    }

    /**
     * Public self-registration / branch-join endpoint via 1-hour invite code.
     * Enforces 1-hour TTL and strict 1-branch member lock.
     */
    @Transactional(noRollbackFor = AppException.class)
    public JoinByCodeResponseDto joinByCode(JoinByCodeRequest req) {
        Instant now = Instant.now(clock);
        String normalizedCode = req.inviteCode().trim().toUpperCase(Locale.ROOT);
        BranchInvite invite = store.findBranchInviteByCode(normalizedCode)
                .orElseThrow(() -> AppException.notFound("INVITE_NOT_FOUND", "Mã mời không tồn tại hoặc không hợp lệ."));

        if (!BranchInvitePolicy.isUsable(invite, now)) {
            if (BranchInvitePolicy.isExpired(invite, now) && "ACTIVE".equalsIgnoreCase(invite.status())) {
                store.markBranchInviteExpired(invite.id());
            }
            auditNotification.recordAudit(
                    invite.tenantId(), invite.createdBy(), "BRANCH_JOIN_EXPIRED", "BRANCH_INVITE",
                    invite.id().toString(), "DENIED", Map.of("code", invite.code())
            );
            throw AppException.badRequest(
                    "INVITE_EXPIRED",
                    "Mã mời đã hết hạn (quá 1 giờ) hoặc đã bị thu hồi. Vui lòng liên hệ quản lý lấy mã mới."
            );
        }

        Branch targetBranch = store.findBranchById(invite.tenantId(), invite.branchId())
                .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Chi nhánh của mã mời không tồn tại."));
        Organization org = store.findOrganizationById(invite.tenantId())
                .orElseThrow(() -> AppException.notFound("ORG_NOT_FOUND", "Không tìm thấy tổ chức."));

        String email = req.email().trim().toLowerCase(Locale.ROOT);
        String requestedJobTitle = (req.jobTitle() == null || req.jobTitle().isBlank())
                ? ("CAFE".equalsIgnoreCase(org.orgType()) ? "Nhân viên cửa hàng" : "Nhân viên")
                : req.jobTitle().trim();

        UserAccount existingUser = store.findUserByEmail(email).orElse(null);
        UserAccount joinedUser;

        if (existingUser != null) {
            if (!passwordEncoder.matches(req.password(), existingUser.passwordHash())) {
                throw AppException.unauthorized(
                        "AUTH_INVALID_CREDENTIALS",
                        "Email này đã tồn tại. Vui lòng nhập đúng mật khẩu tài khoản hiện tại để tham gia chi nhánh."
                );
            }
            if (existingUser.branchLocked() && existingUser.defaultBranchId() != null) {
                String currentBranchName = store.findBranchNameByIdGlobal(existingUser.defaultBranchId())
                        .orElse("hiện tại");
                auditNotification.recordAudit(
                        existingUser.tenantId(), existingUser.id(), "BRANCH_JOIN_BLOCKED_LOCKED", "USER",
                        existingUser.id().toString(), "DENIED",
                        Map.of("currentBranchName", currentBranchName, "attemptedCode", invite.code())
                );
                throw AppException.conflict(
                        "ALREADY_LOCKED_TO_BRANCH",
                        "Bạn đã là nhân viên của chi nhánh " + currentBranchName + " rồi."
                );
            }
            if (!existingUser.tenantId().equals(invite.tenantId())) {
                throw AppException.conflict(
                        "EMAIL_ALREADY_EXISTS",
                        "Email này đã thuộc một tổ chức khác."
                );
            }
            boolean autoApproved = !invite.requiresApproval();
            joinedUser = store.applyUserJoinState(
                    invite.tenantId(),
                    existingUser.id(),
                    targetBranch.id(),
                    autoApproved,
                    autoApproved,
                    autoApproved ? "APPROVED" : "PENDING_APPROVAL",
                    existingUser.hourlyRate(),
                    requestedJobTitle,
                    now
            );
        } else {
            boolean autoApproved = !invite.requiresApproval();
            long nextSeq = store.countUsersByTenant(invite.tenantId()) + 1;
            String empCode = String.format("EMP-%03d", nextSeq);
            String empType = "CAFE".equalsIgnoreCase(org.orgType()) ? "HOURLY_SHIFT" : "MONTHLY_FIXED";
            BigDecimal defaultRate = "CAFE".equalsIgnoreCase(org.orgType()) ? DEFAULT_CAFE_HOURLY_RATE : null;
            joinedUser = store.saveUser(new UserAccount(
                    TimeOrderedUuid.create(now),
                    invite.tenantId(),
                    targetBranch.id(),
                    empCode,
                    req.fullName().trim(),
                    email,
                    passwordEncoder.encode(req.password()),
                    "EMPLOYEE",
                    empType,
                    autoApproved,
                    autoApproved,
                    autoApproved ? "APPROVED" : "PENDING_APPROVAL",
                    defaultRate,
                    requestedJobTitle,
                    now,
                    now
            ));
        }

        boolean autoApproved = !invite.requiresApproval();
        MemberJoinLog joinLog = store.saveMemberJoinLog(new MemberJoinLog(
                TimeOrderedUuid.create(now),
                invite.tenantId(),
                joinedUser.id(),
                targetBranch.id(),
                invite.code(),
                invite.createdBy(),
                autoApproved ? invite.createdBy() : null,
                autoApproved ? "APPROVED" : "PENDING",
                now,
                null,
                null,
                null
        ));

        auditNotification.recordAudit(
                invite.tenantId(), joinedUser.id(),
                autoApproved ? "BRANCH_JOIN_AUTO_APPROVED" : "BRANCH_JOIN_SUBMITTED",
                "MEMBER_JOIN", joinLog.id().toString(), "SUCCESS",
                Map.of("branchId", targetBranch.id().toString(), "inviteCode", invite.code(), "invitedBy", invite.createdBy().toString())
        );

        if (!autoApproved) {
            auditNotification.sendNotification(
                    invite.tenantId(), invite.createdBy(), "BRANCH_JOIN_REQUESTED",
                    "Yêu cầu tham gia chi nhánh mới",
                    BranchInvitePolicy.formatDisplayNameWithTitle(joinedUser.fullName(), joinedUser.jobTitle(), joinedUser.role())
                            + " vừa đăng ký tham gia " + targetBranch.name() + " qua mã " + invite.code() + "."
            );
            return new JoinByCodeResponseDto(
                    joinLog.id().toString(),
                    "PENDING_APPROVAL",
                    targetBranch.id().toString(),
                    targetBranch.name(),
                    org.name(),
                    org.orgType(),
                    "Yêu cầu tham gia " + targetBranch.name() + " đã được gửi. Vui lòng chờ quản lý duyệt.",
                    null, null, AuthService.toUserDto(joinedUser), List.of()
            );
        }

        String accessToken = jwtTokenProvider.createAccessToken(AuthService.toPrincipal(joinedUser));
        String refreshToken = authService.issueRefreshToken(invite.tenantId(), joinedUser.id(), now);
        List<BranchDto> branches = authService.loadAssignedBranches(joinedUser);
        return new JoinByCodeResponseDto(
                joinLog.id().toString(),
                "APPROVED",
                targetBranch.id().toString(),
                targetBranch.name(),
                org.name(),
                org.orgType(),
                "Chào mừng bạn gia nhập " + targetBranch.name() + "!",
                accessToken, refreshToken, AuthService.toUserDto(joinedUser), branches
        );
    }

    @Transactional(readOnly = true)
    public List<MemberJoinLogDto> listJoinRequests(
            AuthenticatedPrincipal principal,
            UUID branchId,
            String statusFilter
    ) {
        UUID effectiveBranchId = branchId;
        if (!IdentityAccessPolicy.isTenantWide(principal.role())) {
            if (principal.defaultBranchId() == null) return List.of();
            if (branchId != null && !branchId.equals(principal.defaultBranchId())) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn chỉ có thể xem yêu cầu gia nhập tại chi nhánh phụ trách.");
            }
            effectiveBranchId = principal.defaultBranchId();
        }
        List<MemberJoinLog> logs = store.findMemberJoinLogs(principal.tenantId(), effectiveBranchId, statusFilter);
        Map<UUID, UserAccount> userMap = store.findUsersByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(UserAccount::id, u -> u, (a, b) -> a));
        Map<UUID, String> branchMap = store.findBranchesByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(Branch::id, Branch::name, (a, b) -> a));

        return logs.stream().map(log -> toJoinLogDto(log, userMap, branchMap)).toList();
    }

    @Transactional
    public MemberJoinLogDto decideJoinRequest(
            AuthenticatedPrincipal principal,
            UUID joinLogId,
            DecideJoinRequest req
    ) {
        MemberJoinLog log = store.findMemberJoinLogById(principal.tenantId(), joinLogId)
                .orElseThrow(() -> AppException.notFound("JOIN_REQUEST_NOT_FOUND", "Không tìm thấy yêu cầu tham gia chi nhánh."));
        if (!"PENDING".equalsIgnoreCase(log.status())) {
            throw AppException.conflict("ALREADY_DECIDED", "Yêu cầu tham gia này đã được xử lý trước đó.");
        }
        if (!BranchInvitePolicy.canManageBranchInvites(principal.role(), principal.defaultBranchId(), log.branchId())) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền duyệt nhân sự của chi nhánh này.");
        }

        String decision = req.decision().trim().toUpperCase(Locale.ROOT);
        if (!"APPROVE".equals(decision) && !"REJECT".equals(decision)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Quyết định phải là APPROVE hoặc REJECT.");
        }

        UserAccount targetUser = store.findUserById(principal.tenantId(), log.userId())
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy nhân sự."));
        String branchName = store.findBranchById(principal.tenantId(), log.branchId()).map(Branch::name).orElse("");
        Instant now = Instant.now(clock);

        if ("APPROVE".equals(decision)) {
            if (req.hourlyRate() != null && req.hourlyRate().compareTo(BigDecimal.ZERO) < 0) {
                throw AppException.badRequest("VALIDATION_ERROR", "Đơn giá lương giờ không được âm.");
            }
            store.applyUserJoinState(
                    principal.tenantId(), targetUser.id(), log.branchId(),
                    true, true, "APPROVED",
                    req.hourlyRate() != null ? req.hourlyRate() : targetUser.hourlyRate(),
                    req.jobTitle() != null && !req.jobTitle().isBlank() ? req.jobTitle() : targetUser.jobTitle(),
                    now
            );
            MemberJoinLog updated = store.decideMemberJoinLog(principal.tenantId(), joinLogId, "APPROVED", principal.userId(), req.reason());
            auditNotification.recordAudit(
                    principal.tenantId(), principal.userId(), "BRANCH_JOIN_APPROVED", "MEMBER_JOIN",
                    joinLogId.toString(), "SUCCESS",
                    Map.of("userId", targetUser.id().toString(), "branchId", log.branchId().toString())
            );
            auditNotification.sendNotification(
                    principal.tenantId(), targetUser.id(), "BRANCH_JOIN_APPROVED",
                    "Yêu cầu gia nhập đã được duyệt",
                    "Bạn đã chính thức trở thành nhân viên của " + branchName + ". Giờ bạn có thể đăng nhập ứng dụng."
            );
            return buildSingleJoinLogDto(principal.tenantId(), updated);
        }

        store.applyUserJoinState(
                principal.tenantId(), targetUser.id(), log.branchId(),
                false, false, "REJECTED", targetUser.hourlyRate(), targetUser.jobTitle(), now
        );
        MemberJoinLog updated = store.decideMemberJoinLog(principal.tenantId(), joinLogId, "REJECTED", principal.userId(), req.reason());
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_JOIN_REJECTED", "MEMBER_JOIN",
                joinLogId.toString(), "SUCCESS",
                Map.of("userId", targetUser.id().toString(), "branchId", log.branchId().toString(),
                        "reason", req.reason() == null ? "" : req.reason().trim())
        );
        return buildSingleJoinLogDto(principal.tenantId(), updated);
    }

    @Transactional
    public MemberJoinLogDto unlinkBranchMember(
            AuthenticatedPrincipal principal,
            UUID targetUserId,
            UnlinkBranchRequest req
    ) {
        if (req == null || req.reason() == null || req.reason().isBlank()) {
            throw AppException.badRequest("VALIDATION_ERROR", "Vui lòng nhập lý do hủy liên kết chi nhánh.");
        }
        UserAccount targetUser = store.findUserById(principal.tenantId(), targetUserId)
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy nhân sự."));
        if (targetUser.defaultBranchId() == null) {
            throw AppException.badRequest("NOT_BOUND_TO_BRANCH", "Nhân sự này hiện chưa gắn với chi nhánh nào.");
        }
        UUID previousBranchId = targetUser.defaultBranchId();
        if (!BranchInvitePolicy.canManageBranchInvites(principal.role(), principal.defaultBranchId(), previousBranchId)) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền hủy liên kết nhân sự ở chi nhánh này.");
        }

        Instant now = Instant.now(clock);
        String branchName = store.findBranchById(principal.tenantId(), previousBranchId).map(Branch::name).orElse("");
        store.unlinkUserBranch(principal.tenantId(), targetUserId, req.deactivateUser(), now);
        if (Boolean.TRUE.equals(req.deactivateUser())) {
            store.revokeAllActiveRefreshTokens(principal.tenantId(), targetUserId);
        }

        MemberJoinLog unlinkLog = store.saveMemberJoinLog(new MemberJoinLog(
                TimeOrderedUuid.create(now),
                principal.tenantId(),
                targetUserId,
                previousBranchId,
                null,
                null,
                null,
                "UNLINKED",
                now,
                now,
                principal.userId(),
                req.reason().trim()
        ));

        Map<String, Object> auditMeta = new HashMap<>();
        auditMeta.put("previousBranchId", previousBranchId.toString());
        auditMeta.put("previousBranchName", branchName);
        auditMeta.put("reason", req.reason().trim());
        auditMeta.put("deactivated", Boolean.TRUE.equals(req.deactivateUser()));
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "BRANCH_MEMBER_UNLINKED", "USER",
                targetUserId.toString(), "SUCCESS", auditMeta
        );
        auditNotification.sendNotification(
                principal.tenantId(), targetUserId, "BRANCH_UNLINKED",
                "Đã hủy liên kết chi nhánh",
                "Tài khoản của bạn đã được hủy gắn khỏi " + branchName + ". Lý do: " + req.reason().trim()
        );

        return buildSingleJoinLogDto(principal.tenantId(), unlinkLog);
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = BranchInvitePolicy.generateInviteCode();
            if (store.findBranchInviteByCode(candidate).isEmpty()) {
                return candidate;
            }
        }
        return "CF-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private BranchInviteDto toInviteDto(BranchInvite inv, String branchName, String creatorName, Instant now) {
        return new BranchInviteDto(
                inv.id().toString(),
                inv.branchId().toString(),
                branchName,
                inv.code(),
                inv.createdBy().toString(),
                creatorName,
                inv.requiresApproval(),
                BranchInvitePolicy.effectiveStatus(inv, now),
                inv.expiresAt().toString(),
                inv.createdAt().toString()
        );
    }

    private MemberJoinLogDto buildSingleJoinLogDto(UUID tenantId, MemberJoinLog log) {
        Map<UUID, UserAccount> userMap = store.findUsersByTenant(tenantId).stream()
                .collect(Collectors.toMap(UserAccount::id, u -> u, (a, b) -> a));
        Map<UUID, String> branchMap = store.findBranchesByTenant(tenantId).stream()
                .collect(Collectors.toMap(Branch::id, Branch::name, (a, b) -> a));
        return toJoinLogDto(log, userMap, branchMap);
    }

    private MemberJoinLogDto toJoinLogDto(
            MemberJoinLog log,
            Map<UUID, UserAccount> userMap,
            Map<UUID, String> branchMap
    ) {
        UserAccount u = userMap.get(log.userId());
        String fullName = u != null ? u.fullName() : "";
        String email = u != null ? u.email() : "";
        String jobTitle = u != null ? u.jobTitle() : null;
        String display = u != null
                ? BranchInvitePolicy.formatDisplayNameWithTitle(u.fullName(), u.jobTitle(), u.role())
                : "";
        String invitedByName = log.invitedBy() != null && userMap.containsKey(log.invitedBy())
                ? userMap.get(log.invitedBy()).fullName() : null;
        String approvedByName = log.approvedBy() != null && userMap.containsKey(log.approvedBy())
                ? userMap.get(log.approvedBy()).fullName() : null;
        String unlinkedByName = log.unlinkedBy() != null && userMap.containsKey(log.unlinkedBy())
                ? userMap.get(log.unlinkedBy()).fullName() : null;
        return new MemberJoinLogDto(
                log.id().toString(),
                log.userId().toString(),
                fullName,
                email,
                jobTitle,
                display,
                log.branchId().toString(),
                branchMap.getOrDefault(log.branchId(), ""),
                log.inviteCode(),
                log.invitedBy() != null ? log.invitedBy().toString() : null,
                invitedByName,
                log.approvedBy() != null ? log.approvedBy().toString() : null,
                approvedByName,
                log.status(),
                log.joinedAt() != null ? log.joinedAt().toString() : null,
                log.unlinkedAt() != null ? log.unlinkedAt().toString() : null,
                unlinkedByName,
                log.reason()
        );
    }
}
