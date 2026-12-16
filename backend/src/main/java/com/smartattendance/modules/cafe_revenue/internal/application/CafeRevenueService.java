package com.smartattendance.modules.cafe_revenue.internal.application;

import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.cafe_revenue.internal.application.port.CafeRevenueStorePort;
import com.smartattendance.modules.cafe_revenue.internal.domain.RevenueModels.*;
import com.smartattendance.modules.cafe_revenue.internal.domain.RevenuePolicy;
import com.smartattendance.modules.cafe_revenue.internal.presentation.CafeRevenueDtos.*;
import com.smartattendance.modules.identity_tenant.contracts.BranchSummaryDto;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.payroll.contracts.PayrollQueryPort;
import com.smartattendance.shared.TimeOrderedUuid;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Daily Cafe Chain Revenue ledger with OPEN -> LOCKED immutability,
 * mandatory-reason edit requests approved by OWNER, immutable change logs,
 * 3-day / 7-day overdue lock alerts, and Labor Cost % vs Payroll analytics.
 */
@Service
@Profile("!dev-stub")
public class CafeRevenueService {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final CafeRevenueStorePort store;
    private final TenantIdentityPort identityPort;
    private final AuditNotificationPort auditNotification;
    private final ObjectProvider<PayrollQueryPort> payrollQueryProvider;
    private final Clock clock;

    public CafeRevenueService(
            CafeRevenueStorePort store,
            TenantIdentityPort identityPort,
            AuditNotificationPort auditNotification,
            ObjectProvider<PayrollQueryPort> payrollQueryProvider,
            Clock clock
    ) {
        this.store = store;
        this.identityPort = identityPort;
        this.auditNotification = auditNotification;
        this.payrollQueryProvider = payrollQueryProvider;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = AppException.class)
    public DailyRevenueDto upsertDailyRevenue(AuthenticatedPrincipal principal, UpsertRevenueRequest req) {
        if (!RevenuePolicy.canSubmitOpenRevenue(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ Kế toán hoặc Quản lý chi nhánh Cafe mới có quyền nhập và cập nhật doanh thu ngày.");
        }
        BranchSummaryDto branch = identityPort.findBranchById(principal.tenantId(), req.branchId())
                .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh."));
        if ("MANAGER".equalsIgnoreCase(principal.role())) {
            if (principal.defaultBranchId() == null || !principal.defaultBranchId().equals(req.branchId())) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Quản lý chi nhánh chỉ được nhập doanh thu cho chi nhánh phụ trách.");
            }
            if (!"CAFE".equalsIgnoreCase(branch.branchType())) {
                throw AppException.badRequest("BRANCH_NOT_CAFE", "Chỉ chi nhánh mô hình Quán Cafe mới hỗ trợ nhập sổ doanh thu ngày.");
            }
        }

        Instant now = Instant.now(clock);
        LocalDate today = todayForTenant(principal.tenantId());
        String cleanNote = req.note() == null ? null : req.note().trim();

        BranchDailyRevenue existing = store.findRevenueByBranchAndDate(principal.tenantId(), req.branchId(), req.revenueDate())
                .orElse(null);

        if (existing == null) {
            UUID id = TimeOrderedUuid.create(now);
            BranchDailyRevenue created = store.saveRevenue(new BranchDailyRevenue(
                    id, principal.tenantId(), req.branchId(), req.revenueDate(),
                    req.totalRevenue(), req.orderCount(), "OPEN", false, false,
                    cleanNote, principal.userId(), null, null, now, now, 0L
            ));
            store.appendChangeLog(new RevenueChangeLog(
                    TimeOrderedUuid.create(now), principal.tenantId(), created.id(), "CREATE",
                    null, created.totalRevenue(), cleanNote, principal.userId(), null, now
            ));
            auditNotification.recordAudit(
                    principal.tenantId(), principal.userId(), "REVENUE_CREATED", "BRANCH_REVENUE",
                    created.id().toString(), "SUCCESS",
                    Map.of("branchId", branch.id().toString(), "revenueDate", created.revenueDate().toString(),
                            "totalRevenue", created.totalRevenue().toPlainString())
            );
            return toDailyRevenueDto(created, branch.name(), userNames(principal.tenantId()), today);
        }

        if (RevenuePolicy.isLocked(existing.status())) {
            store.appendChangeLog(new RevenueChangeLog(
                    TimeOrderedUuid.create(now), principal.tenantId(), existing.id(), "BLOCKED_EDIT_LOCKED",
                    existing.totalRevenue(), req.totalRevenue(),
                    "Cố gắng sửa trực tiếp doanh thu đã khóa", principal.userId(), null, now
            ));
            auditNotification.recordAudit(
                    principal.tenantId(), principal.userId(), "REVENUE_EDIT_BLOCKED_LOCKED", "BRANCH_REVENUE",
                    existing.id().toString(), "DENIED",
                    Map.of("branchId", branch.id().toString(), "revenueDate", existing.revenueDate().toString(),
                            "existingRevenue", existing.totalRevenue().toPlainString(),
                            "attemptedRevenue", req.totalRevenue().toPlainString())
            );
            throw AppException.conflict(
                    "REVENUE_LOCKED",
                    "Doanh thu ngày này đã được chốt khóa. Vui lòng gửi yêu cầu điều chỉnh kèm lý do để Chủ hệ thống phê duyệt."
            );
        }

        BranchDailyRevenue updated = store.updateOpenRevenue(
                principal.tenantId(), existing.id(), req.totalRevenue(), req.orderCount(), cleanNote, now
        );
        store.appendChangeLog(new RevenueChangeLog(
                TimeOrderedUuid.create(now), principal.tenantId(), updated.id(), "UPDATE_OPEN",
                existing.totalRevenue(), updated.totalRevenue(), cleanNote, principal.userId(), null, now
        ));
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "REVENUE_UPDATED_OPEN", "BRANCH_REVENUE",
                updated.id().toString(), "SUCCESS",
                Map.of("oldValue", existing.totalRevenue().toPlainString(),
                        "newValue", updated.totalRevenue().toPlainString())
        );
        return toDailyRevenueDto(updated, branch.name(), userNames(principal.tenantId()), today);
    }

    @Transactional
    public DailyRevenueDto lockRevenue(AuthenticatedPrincipal principal, UUID revenueId, LockRevenueRequest req) {
        if (!RevenuePolicy.canInputRevenue(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ Kế toán mới có quyền chốt khóa doanh thu ngày.");
        }
        BranchDailyRevenue existing = store.findRevenueById(principal.tenantId(), revenueId)
                .orElseThrow(() -> AppException.notFound("REVENUE_NOT_FOUND", "Không tìm thấy bản ghi doanh thu."));
        if (RevenuePolicy.isLocked(existing.status())) {
            throw AppException.conflict("REVENUE_ALREADY_LOCKED", "Doanh thu ngày này đã được chốt khóa trước đó.");
        }

        Instant now = Instant.now(clock);
        long expectedVersion = req != null ? req.expectedVersion() : existing.version();
        BranchDailyRevenue locked = store.lockRevenue(principal.tenantId(), revenueId, principal.userId(), expectedVersion, now);

        store.appendChangeLog(new RevenueChangeLog(
                TimeOrderedUuid.create(now), principal.tenantId(), locked.id(), "LOCK",
                locked.totalRevenue(), locked.totalRevenue(), "Chốt khóa doanh thu ngày",
                principal.userId(), null, now
        ));
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "REVENUE_LOCKED", "BRANCH_REVENUE",
                locked.id().toString(), "SUCCESS",
                Map.of("branchId", locked.branchId().toString(), "revenueDate", locked.revenueDate().toString(),
                        "totalRevenue", locked.totalRevenue().toPlainString())
        );

        String branchName = identityPort.findBranchById(principal.tenantId(), locked.branchId())
                .map(BranchSummaryDto::name).orElse("");
        return toDailyRevenueDto(locked, branchName, userNames(principal.tenantId()), todayForTenant(principal.tenantId()));
    }

    @Transactional
    public RevenueEditRequestDto requestEditLockedRevenue(
            AuthenticatedPrincipal principal,
            UUID revenueId,
            CreateRevenueEditRequest req
    ) {
        if (!RevenuePolicy.canInputRevenue(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ Kế toán mới có quyền gửi yêu cầu sửa doanh thu đã khóa.");
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw AppException.badRequest("REASON_REQUIRED", "Bắt buộc nhập lý do khi yêu cầu điều chỉnh doanh thu đã khóa.");
        }
        BranchDailyRevenue revenue = store.findRevenueById(principal.tenantId(), revenueId)
                .orElseThrow(() -> AppException.notFound("REVENUE_NOT_FOUND", "Không tìm thấy bản ghi doanh thu."));
        if (!RevenuePolicy.isLocked(revenue.status())) {
            throw AppException.badRequest("REVENUE_NOT_LOCKED", "Doanh thu đang ở trạng thái mở, bạn có thể sửa trực tiếp không cần xin duyệt.");
        }

        Instant now = Instant.now(clock);
        RevenueEditRequest saved = store.saveEditRequest(new RevenueEditRequest(
                TimeOrderedUuid.create(now), principal.tenantId(), revenue.id(), revenue.branchId(),
                principal.userId(), req.proposedRevenue(), req.proposedOrderCount(),
                req.reason().trim(), "PENDING", null, null, null, 0L, now
        ));

        store.appendChangeLog(new RevenueChangeLog(
                TimeOrderedUuid.create(now), principal.tenantId(), revenue.id(), "EDIT_REQUESTED",
                revenue.totalRevenue(), req.proposedRevenue(), req.reason().trim(),
                principal.userId(), null, now
        ));
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "REVENUE_EDIT_REQUESTED", "REVENUE_EDIT_REQUEST",
                saved.id().toString(), "SUCCESS",
                Map.of("revenueId", revenue.id().toString(), "oldValue", revenue.totalRevenue().toPlainString(),
                        "proposedValue", req.proposedRevenue().toPlainString(), "reason", req.reason().trim())
        );

        String branchName = identityPort.findBranchById(principal.tenantId(), revenue.branchId())
                .map(BranchSummaryDto::name).orElse("");
        for (UserIdentityDto owner : identityPort.findActiveUsersByRoles(principal.tenantId(), List.of("OWNER"))) {
            if (!owner.id().equals(principal.userId())) {
                auditNotification.sendNotification(
                        principal.tenantId(), owner.id(), "REVENUE_EDIT_REQUESTED",
                        "Yêu cầu sửa doanh thu đã chốt",
                        "Chi nhánh " + branchName + " ngày " + revenue.revenueDate()
                                + " đề nghị điều chỉnh doanh thu. Lý do: " + req.reason().trim()
                );
            }
        }

        return toEditRequestDto(saved, revenue, branchName, userNames(principal.tenantId()));
    }

    @Transactional(readOnly = true)
    public List<RevenueEditRequestDto> listEditRequests(AuthenticatedPrincipal principal, String statusFilter) {
        if (!RevenuePolicy.canManageRevenue(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Bạn không có quyền xem danh sách yêu cầu sửa doanh thu.");
        }
        List<RevenueEditRequest> list = store.findEditRequests(principal.tenantId(), statusFilter);
        if (list.isEmpty()) return List.of();

        Map<UUID, String> branchNames = branchNames(principal.tenantId());
        Map<UUID, String> names = userNames(principal.tenantId());
        Map<UUID, BranchDailyRevenue> revenues = new HashMap<>();
        for (RevenueEditRequest r : list) {
            revenues.computeIfAbsent(r.revenueId(), id -> store.findRevenueById(principal.tenantId(), id).orElse(null));
        }

        return list.stream()
                .map(r -> toEditRequestDto(r, revenues.get(r.revenueId()), branchNames.getOrDefault(r.branchId(), ""), names))
                .toList();
    }

    @Transactional
    public RevenueEditRequestDto decideEditRequest(
            AuthenticatedPrincipal principal,
            UUID requestId,
            DecideRevenueEditRequest req
    ) {
        if (!RevenuePolicy.canApproveLockedEdit(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ Chủ hệ thống mới có quyền phê duyệt sửa doanh thu đã khóa.");
        }
        RevenueEditRequest existing = store.findEditRequestById(principal.tenantId(), requestId)
                .orElseThrow(() -> AppException.notFound("EDIT_REQUEST_NOT_FOUND", "Không tìm thấy yêu cầu điều chỉnh doanh thu."));
        if (!"PENDING".equalsIgnoreCase(existing.status())) {
            throw AppException.conflict("ALREADY_DECIDED", "Yêu cầu điều chỉnh doanh thu này đã được xử lý.");
        }
        String decision = req.decision().trim().toUpperCase(Locale.ROOT);
        if (!"APPROVE".equals(decision) && !"REJECT".equals(decision)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Quyết định phải là APPROVE hoặc REJECT.");
        }

        BranchDailyRevenue revenue = store.findRevenueById(principal.tenantId(), existing.revenueId())
                .orElseThrow(() -> AppException.notFound("REVENUE_NOT_FOUND", "Không tìm thấy bản ghi doanh thu gốc."));

        Instant now = Instant.now(clock);
        String nextStatus = "APPROVE".equals(decision) ? "APPROVED" : "REJECTED";
        String decisionNote = req.decisionNote() == null ? "" : req.decisionNote().trim();

        RevenueEditRequest decided = store.decideEditRequest(
                principal.tenantId(), requestId, nextStatus, principal.userId(), decisionNote, req.expectedVersion(), now
        );

        BranchDailyRevenue finalRevenue = revenue;
        if ("APPROVED".equals(nextStatus)) {
            finalRevenue = store.applyApprovedLockedAdjustment(
                    principal.tenantId(), revenue.id(),
                    existing.proposedRevenue(), existing.proposedOrderCount(),
                    "Điều chỉnh được duyệt: " + existing.reason(), now
            );
            store.appendChangeLog(new RevenueChangeLog(
                    TimeOrderedUuid.create(now), principal.tenantId(), revenue.id(), "EDIT_APPROVED",
                    revenue.totalRevenue(), existing.proposedRevenue(),
                    existing.reason() + (decisionNote.isBlank() ? "" : " | Chủ duyệt: " + decisionNote),
                    existing.requestedBy(), principal.userId(), now
            ));
            auditNotification.recordAudit(
                    principal.tenantId(), principal.userId(), "REVENUE_EDIT_APPROVED", "REVENUE_EDIT_REQUEST",
                    requestId.toString(), "SUCCESS",
                    Map.of("revenueId", revenue.id().toString(),
                            "oldValue", revenue.totalRevenue().toPlainString(),
                            "newValue", existing.proposedRevenue().toPlainString(),
                            "reason", existing.reason())
            );
        } else {
            store.appendChangeLog(new RevenueChangeLog(
                    TimeOrderedUuid.create(now), principal.tenantId(), revenue.id(), "EDIT_REJECTED",
                    revenue.totalRevenue(), existing.proposedRevenue(),
                    decisionNote.isBlank() ? existing.reason() : decisionNote,
                    existing.requestedBy(), principal.userId(), now
            ));
            auditNotification.recordAudit(
                    principal.tenantId(), principal.userId(), "REVENUE_EDIT_REJECTED", "REVENUE_EDIT_REQUEST",
                    requestId.toString(), "SUCCESS",
                    Map.of("revenueId", revenue.id().toString(), "decisionNote", decisionNote)
            );
        }

        String branchName = identityPort.findBranchById(principal.tenantId(), existing.branchId())
                .map(BranchSummaryDto::name).orElse("");
        auditNotification.sendNotification(
                principal.tenantId(), existing.requestedBy(), "REVENUE_EDIT_DECIDED",
                "APPROVED".equals(nextStatus) ? "Đã duyệt điều chỉnh doanh thu" : "Từ chối điều chỉnh doanh thu",
                "Yêu cầu sửa doanh thu " + branchName + " ngày " + revenue.revenueDate()
                        + ("APPROVED".equals(nextStatus) ? " đã được Chủ hệ thống phê duyệt." : " đã bị từ chối.")
        );

        return toEditRequestDto(decided, finalRevenue, branchName, userNames(principal.tenantId()));
    }

    @Transactional(readOnly = true)
    public List<RevenueChangeLogDto> getRevenueHistory(AuthenticatedPrincipal principal, UUID revenueId) {
        if (!RevenuePolicy.canViewRevenue(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Bạn không có quyền xem lịch sử thay đổi doanh thu.");
        }
        BranchDailyRevenue rev = store.findRevenueById(principal.tenantId(), revenueId)
                .orElseThrow(() -> AppException.notFound("REVENUE_NOT_FOUND", "Không tìm thấy bản ghi doanh thu."));
        if ("MANAGER".equalsIgnoreCase(principal.role())
                && (principal.defaultBranchId() == null || !principal.defaultBranchId().equals(rev.branchId()))) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn chỉ có thể xem lịch sử doanh thu chi nhánh mình phụ trách.");
        }
        Map<UUID, String> names = userNames(principal.tenantId());
        return store.findChangeLogsByRevenue(principal.tenantId(), revenueId).stream()
                .map(l -> new RevenueChangeLogDto(
                        l.id().toString(),
                        l.revenueId().toString(),
                        l.action(),
                        l.oldValue(),
                        l.newValue(),
                        l.reason(),
                        names.getOrDefault(l.actorId(), "Người dùng"),
                        l.approvedBy() != null ? names.getOrDefault(l.approvedBy(), "Chủ hệ thống") : null,
                        l.createdAt().toString()
                ))
                .toList();
    }

    @Transactional
    public OverdueCheckResultDto checkAndNotifyOverdue(AuthenticatedPrincipal principal) {
        if (!RevenuePolicy.canManageRevenue(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Bạn không có quyền chạy kiểm tra cảnh báo chậm chốt doanh thu.");
        }
        UUID tenantId = principal.tenantId();
        LocalDate today = todayForTenant(tenantId);
        Instant now = Instant.now(clock);
        List<BranchDailyRevenue> openList = store.findOpenRevenues(tenantId);
        Map<UUID, String> branches = branchNames(tenantId);

        List<UserIdentityDto> accountants = identityPort.findActiveUsersByRoles(tenantId, List.of("ACCOUNTANT"));
        List<UserIdentityDto> owners = identityPort.findActiveUsersByRoles(tenantId, List.of("OWNER"));

        int triggered = 0;
        List<OverdueRevenueAlertDto> alerts = new ArrayList<>();

        for (BranchDailyRevenue r : openList) {
            long daysOpen = RevenuePolicy.daysOpenSince(r.revenueDate(), today);
            String tier = RevenuePolicy.overdueAlertTier(r.status(), r.revenueDate(), today);
            if ("NONE".equals(tier)) continue;

            String branchName = branches.getOrDefault(r.branchId(), "Chi nhánh");
            String msg = "OWNER_AND_ACCOUNTANT".equals(tier)
                    ? "Doanh thu " + branchName + " ngày " + r.revenueDate() + " đã quá " + daysOpen + " ngày chưa chốt khóa (Cảnh báo Chủ hệ thống)."
                    : "Doanh thu " + branchName + " ngày " + r.revenueDate() + " đã mở " + daysOpen + " ngày chưa chốt khóa.";

            alerts.add(new OverdueRevenueAlertDto(
                    r.id().toString(), r.branchId().toString(), branchName,
                    r.revenueDate().toString(), r.totalRevenue(), daysOpen, tier, msg
            ));

            if ("OWNER_AND_ACCOUNTANT".equals(tier) && !r.alert7dSent()) {
                for (UserIdentityDto acc : accountants) {
                    auditNotification.sendDeduplicatedNotification(
                            tenantId, acc.id(), "REVENUE_OVERDUE_7D",
                            "Cảnh báo khẩn: Doanh thu quá 7 ngày chưa chốt", msg,
                            r.id().toString(), "REV_OVERDUE_7D:" + r.id() + ":" + acc.id()
                    );
                }
                for (UserIdentityDto owner : owners) {
                    auditNotification.sendDeduplicatedNotification(
                            tenantId, owner.id(), "REVENUE_OVERDUE_7D",
                            "Cảnh báo Chủ hệ thống: Doanh thu quá 7 ngày chưa chốt", msg,
                            r.id().toString(), "REV_OVERDUE_7D:" + r.id() + ":" + owner.id()
                    );
                }
                store.markOverdueAlerts(tenantId, r.id(), true, true, now);
                auditNotification.recordAudit(
                        tenantId, principal.userId(), "REVENUE_OVERDUE_7D_ALERT", "BRANCH_REVENUE",
                        r.id().toString(), "SUCCESS", Map.of("daysOpen", daysOpen, "branchId", r.branchId().toString())
                );
                triggered++;
            } else if ("ACCOUNTANT_ONLY".equals(tier) && !r.alert3dSent()) {
                for (UserIdentityDto acc : accountants) {
                    auditNotification.sendDeduplicatedNotification(
                            tenantId, acc.id(), "REVENUE_OVERDUE_3D",
                            "Nhắc nhở: Doanh thu quá 3 ngày chưa chốt khóa", msg,
                            r.id().toString(), "REV_OVERDUE_3D:" + r.id() + ":" + acc.id()
                    );
                }
                store.markOverdueAlerts(tenantId, r.id(), true, false, now);
                auditNotification.recordAudit(
                        tenantId, principal.userId(), "REVENUE_OVERDUE_3D_ALERT", "BRANCH_REVENUE",
                        r.id().toString(), "SUCCESS", Map.of("daysOpen", daysOpen, "branchId", r.branchId().toString())
                );
                triggered++;
            }
        }

        return new OverdueCheckResultDto(triggered, alerts);
    }

    @Transactional(readOnly = true)
    public RevenueSummaryDto getSummary(
            AuthenticatedPrincipal principal,
            LocalDate fromParam,
            LocalDate toParam,
            UUID branchIdFilter
    ) {
        if (!RevenuePolicy.canViewRevenue(principal.role())) {
            throw AppException.forbidden("FORBIDDEN", "Chỉ Chủ hệ thống, Kế toán hoặc Quản lý chi nhánh Cafe mới có quyền xem sổ doanh thu.");
        }
        UUID effectiveBranchFilter = branchIdFilter;
        if ("MANAGER".equalsIgnoreCase(principal.role())) {
            if (principal.defaultBranchId() == null) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Tài khoản quản lý chưa được gán chi nhánh.");
            }
            if (branchIdFilter != null && !branchIdFilter.equals(principal.defaultBranchId())) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Quản lý chỉ được xem doanh thu chi nhánh phụ trách.");
            }
            effectiveBranchFilter = principal.defaultBranchId();
        }
        UUID tenantId = principal.tenantId();
        LocalDate today = todayForTenant(tenantId);
        LocalDate to = toParam != null ? toParam : today;
        LocalDate from = fromParam != null ? fromParam : to.minusDays(29);
        if (from.isAfter(to)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Ngày bắt đầu không được sau ngày kết thúc.");
        }

        List<BranchSummaryDto> allBranches = identityPort.findBranchesByTenant(tenantId);
        final UUID branchScope = effectiveBranchFilter;
        List<BranchSummaryDto> scopedBranches = branchScope != null
                ? allBranches.stream().filter(b -> b.id().equals(branchScope)).toList()
                : allBranches;
        Map<UUID, String> branchNameMap = allBranches.stream()
                .collect(Collectors.toMap(BranchSummaryDto::id, BranchSummaryDto::name, (a, b) -> a));
        Map<UUID, String> userNameMap = userNames(tenantId);

        List<BranchDailyRevenue> revenues = store.findRevenuesInRange(tenantId, branchScope, from, to);

        BigDecimal totalRev = BigDecimal.ZERO;
        BigDecimal lockedRev = BigDecimal.ZERO;
        BigDecimal openRev = BigDecimal.ZERO;
        int totalOrders = 0;
        int lockedCount = 0;
        int openCount = 0;

        Map<UUID, BigDecimal> revByBranch = new HashMap<>();
        Map<UUID, BigDecimal> lockedRevByBranch = new HashMap<>();
        Map<UUID, BigDecimal> openRevByBranch = new HashMap<>();
        Map<UUID, Integer> ordersByBranch = new HashMap<>();
        Map<LocalDate, DailyAccumulator> byDate = new TreeMap<>();

        for (BranchDailyRevenue r : revenues) {
            BigDecimal amt = r.totalRevenue() != null ? r.totalRevenue() : BigDecimal.ZERO;
            totalRev = totalRev.add(amt);
            totalOrders += r.orderCount();
            revByBranch.merge(r.branchId(), amt, BigDecimal::add);
            ordersByBranch.merge(r.branchId(), r.orderCount(), Integer::sum);

            DailyAccumulator acc = byDate.computeIfAbsent(r.revenueDate(), d -> new DailyAccumulator());
            acc.total = acc.total.add(amt);
            acc.orders += r.orderCount();

            if (RevenuePolicy.isLocked(r.status())) {
                lockedRev = lockedRev.add(amt);
                lockedCount++;
                lockedRevByBranch.merge(r.branchId(), amt, BigDecimal::add);
                acc.locked = acc.locked.add(amt);
            } else {
                openRev = openRev.add(amt);
                openCount++;
                openRevByBranch.merge(r.branchId(), amt, BigDecimal::add);
                acc.open = acc.open.add(amt);
            }
        }

        List<UserIdentityDto> activeUsers = identityPort.findActiveUsersByTenant(tenantId);
        Map<UUID, UserIdentityDto> userById = activeUsers.stream()
                .collect(Collectors.toMap(UserIdentityDto::id, u -> u, (a, b) -> a));

        boolean includeLaborCost = RevenuePolicy.canViewLaborCost(principal.role());
        Map<UUID, BigDecimal> payrollByBranch = includeLaborCost
                ? computePayrollCostByBranch(from, to, branchScope, userById)
                : Map.of();
        BigDecimal totalPayroll = includeLaborCost
                ? payrollByBranch.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                : BigDecimal.ZERO;

        BigDecimal laborPercent = includeLaborCost
                ? RevenuePolicy.calculateLaborCostPercent(totalPayroll, totalRev)
                : null;
        String laborStatus = includeLaborCost
                ? RevenuePolicy.classifyLaborCostStatus(laborPercent)
                : "HIDDEN";

        // Overdue alerts (all OPEN revenues >= 3 days, scoped by branchScope if specified)
        List<OverdueRevenueAlertDto> overdueAlerts = store.findOpenRevenues(tenantId).stream()
                .filter(r -> branchScope == null || branchScope.equals(r.branchId()))
                .filter(r -> !"NONE".equals(RevenuePolicy.overdueAlertTier(r.status(), r.revenueDate(), today)))
                .map(r -> {
                    long daysOpen = RevenuePolicy.daysOpenSince(r.revenueDate(), today);
                    String tier = RevenuePolicy.overdueAlertTier(r.status(), r.revenueDate(), today);
                    String bName = branchNameMap.getOrDefault(r.branchId(), "Chi nhánh");
                    String msg = "OWNER_AND_ACCOUNTANT".equals(tier)
                            ? "Quá " + daysOpen + " ngày chưa chốt khóa (" + bName + " - " + r.revenueDate() + ")"
                            : "Mở " + daysOpen + " ngày chưa chốt (" + bName + " - " + r.revenueDate() + ")";
                    return new OverdueRevenueAlertDto(
                            r.id().toString(), r.branchId().toString(), bName,
                            r.revenueDate().toString(), r.totalRevenue(), daysOpen, tier, msg
                    );
                })
                .toList();

        List<DailySeriesPointDto> series = byDate.entrySet().stream()
                .map(e -> new DailySeriesPointDto(
                        e.getKey().toString(), e.getValue().total, e.getValue().locked,
                        e.getValue().open, e.getValue().orders
                ))
                .toList();

        Map<UUID, List<UserIdentityDto>> staffByBranch = activeUsers.stream()
                .filter(u -> u.defaultBranchId() != null)
                .collect(Collectors.groupingBy(UserIdentityDto::defaultBranchId));

        List<BranchRevenueBreakdownDto> branchBreakdowns = scopedBranches.stream()
                .map(b -> {
                    BigDecimal bRev = revByBranch.getOrDefault(b.id(), BigDecimal.ZERO);
                    BigDecimal bLocked = lockedRevByBranch.getOrDefault(b.id(), BigDecimal.ZERO);
                    BigDecimal bOpen = openRevByBranch.getOrDefault(b.id(), BigDecimal.ZERO);
                    BigDecimal bPay = includeLaborCost ? payrollByBranch.getOrDefault(b.id(), BigDecimal.ZERO) : BigDecimal.ZERO;
                    BigDecimal bLabor = includeLaborCost ? RevenuePolicy.calculateLaborCostPercent(bPay, bRev) : null;
                    String bLaborStatus = includeLaborCost ? RevenuePolicy.classifyLaborCostStatus(bLabor) : "HIDDEN";
                    List<BranchStaffMemberDto> staffDtos = staffByBranch.getOrDefault(b.id(), List.of()).stream()
                            .sorted(Comparator.comparing(UserIdentityDto::fullName))
                            .map(u -> new BranchStaffMemberDto(
                                    u.id().toString(),
                                    u.employeeCode(),
                                    u.fullName(),
                                    u.jobTitle(),
                                    u.displayNameWithTitle(),
                                    u.role(),
                                    u.employmentType(),
                                    u.hourlyRate(),
                                    u.branchLocked()
                            ))
                            .toList();
                    return new BranchRevenueBreakdownDto(
                            b.id().toString(),
                            b.name(),
                            b.address(),
                            b.branchType(),
                            b.closingTime() != null ? HH_MM.format(b.closingTime()) : null,
                            b.geofenceRadiusMeters(),
                            b.approvedBssids() != null ? b.approvedBssids().size() : 0,
                            bRev,
                            bLocked,
                            bOpen,
                            ordersByBranch.getOrDefault(b.id(), 0),
                            bPay,
                            bLabor,
                            bLaborStatus,
                            staffDtos.size(),
                            staffDtos
                    );
                })
                .toList();

        List<DailyRevenueDto> revenueDtos = revenues.stream()
                .map(r -> toDailyRevenueDto(r, branchNameMap.getOrDefault(r.branchId(), ""), userNameMap, today))
                .toList();

        return new RevenueSummaryDto(
                from.toString(),
                to.toString(),
                totalRev,
                lockedRev,
                openRev,
                totalOrders,
                lockedCount,
                openCount,
                totalPayroll,
                laborPercent,
                laborStatus,
                overdueAlerts,
                series,
                branchBreakdowns,
                revenueDtos
        );
    }

    private Map<UUID, BigDecimal> computePayrollCostByBranch(
            LocalDate from,
            LocalDate to,
            UUID branchIdFilter,
            Map<UUID, UserIdentityDto> userById
    ) {
        Map<UUID, BigDecimal> payrollByBranch = new HashMap<>();
        PayrollQueryPort payrollQuery = payrollQueryProvider.getIfAvailable();
        if (payrollQuery == null) {
            return payrollByBranch;
        }
        List<PayrollQueryPort.Report> reports;
        try {
            reports = payrollQuery.report(from, to, branchIdFilter);
        } catch (Exception ignored) {
            return payrollByBranch;
        }
        if (reports == null || reports.isEmpty()) {
            return payrollByBranch;
        }

        Set<UUID> seenPayslipIds = new HashSet<>();
        for (PayrollQueryPort.Report report : reports) {
            UUID targetBranch = report.managingBranch();
            if (targetBranch == null) {
                UserIdentityDto u = userById.get(report.employeeId());
                if (u != null) targetBranch = u.defaultBranchId();
            }
            if (report.completeSlip() != null && report.completeSlip().netAmount() != null) {
                if (report.payslipId() == null || seenPayslipIds.add(report.payslipId())) {
                    if (targetBranch != null) {
                        payrollByBranch.merge(targetBranch, report.completeSlip().netAmount(), BigDecimal::add);
                    }
                }
            } else if (report.entries() != null && !report.entries().isEmpty()) {
                UserIdentityDto u = userById.get(report.employeeId());
                BigDecimal rate = u != null ? u.hourlyRate() : null;
                if (rate != null && rate.compareTo(BigDecimal.ZERO) > 0) {
                    for (PayrollQueryPort.Entry e : report.entries()) {
                        UUID entryBranch = e.branch() != null ? e.branch() : targetBranch;
                        if (entryBranch == null) continue;
                        double weightedHours = (e.regularSeconds()
                                + e.otSeconds() * 1.5
                                + e.nightSeconds() * 1.3) / 3600.0;
                        BigDecimal est = rate.multiply(BigDecimal.valueOf(weightedHours))
                                .setScale(0, RoundingMode.HALF_UP);
                        payrollByBranch.merge(entryBranch, est, BigDecimal::add);
                    }
                }
            }
        }
        return payrollByBranch;
    }

    private LocalDate todayForTenant(UUID tenantId) {
        ZoneId zone = identityPort.findOrganizationZone(tenantId);
        return LocalDate.now(clock.withZone(zone));
    }

    private Map<UUID, String> branchNames(UUID tenantId) {
        return identityPort.findBranchesByTenant(tenantId).stream()
                .collect(Collectors.toMap(BranchSummaryDto::id, BranchSummaryDto::name, (a, b) -> a));
    }

    private Map<UUID, String> userNames(UUID tenantId) {
        return identityPort.findActiveUsersByTenant(tenantId).stream()
                .collect(Collectors.toMap(UserIdentityDto::id, UserIdentityDto::displayNameWithTitle, (a, b) -> a));
    }

    private DailyRevenueDto toDailyRevenueDto(
            BranchDailyRevenue r, String branchName, Map<UUID, String> userNames, LocalDate today
    ) {
        long daysOpen = RevenuePolicy.isLocked(r.status()) ? 0L : RevenuePolicy.daysOpenSince(r.revenueDate(), today);
        String tier = RevenuePolicy.overdueAlertTier(r.status(), r.revenueDate(), today);
        return new DailyRevenueDto(
                r.id().toString(),
                r.branchId().toString(),
                branchName,
                r.revenueDate().toString(),
                r.totalRevenue(),
                r.orderCount(),
                r.status(),
                daysOpen,
                tier,
                r.alert3dSent(),
                r.alert7dSent(),
                r.note(),
                userNames.getOrDefault(r.recordedBy(), "Kế toán"),
                r.lockedBy() != null ? userNames.getOrDefault(r.lockedBy(), "Kế toán") : null,
                r.lockedAt() != null ? r.lockedAt().toString() : null,
                r.version()
        );
    }

    private RevenueEditRequestDto toEditRequestDto(
            RevenueEditRequest req, BranchDailyRevenue rev, String branchName, Map<UUID, String> userNames
    ) {
        return new RevenueEditRequestDto(
                req.id().toString(),
                req.revenueId().toString(),
                req.branchId().toString(),
                branchName,
                rev != null ? rev.revenueDate().toString() : "",
                rev != null ? rev.totalRevenue() : BigDecimal.ZERO,
                req.proposedRevenue(),
                req.proposedOrderCount(),
                req.reason(),
                req.status(),
                userNames.getOrDefault(req.requestedBy(), "Kế toán"),
                req.decidedBy() != null ? userNames.getOrDefault(req.decidedBy(), "Chủ hệ thống") : null,
                req.decisionNote(),
                req.decidedAt() != null ? req.decidedAt().toString() : null,
                req.version(),
                req.createdAt().toString()
        );
    }

    private static final class DailyAccumulator {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal locked = BigDecimal.ZERO;
        BigDecimal open = BigDecimal.ZERO;
        int orders = 0;
    }
}
