package com.smartattendance.modules.scheduling.internal.application;

import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.contracts.BranchSummaryDto;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.scheduling.contracts.ShiftSwapRequestedEvent;
import com.smartattendance.modules.scheduling.internal.application.port.SchedulingStorePort;
import com.smartattendance.modules.scheduling.internal.domain.SchedulingModels.*;
import com.smartattendance.modules.scheduling.internal.domain.ShiftOverlapPolicy;
import com.smartattendance.modules.scheduling.internal.presentation.SchedulingDtos.*;
import com.smartattendance.shared.TimeOrderedUuid;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Shift templates, bulk weekly roster assignment (BR-007 + Clopening Guard),
 * upcoming/weekly shift queries, branch roster (TC-002), and shift swap requests.
 */
@Service
@Profile("!dev-stub")
public class SchedulingService {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm").withZone(DEFAULT_ZONE);
    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(DEFAULT_ZONE);

    private final SchedulingStorePort store;
    private final TenantIdentityPort identityPort;
    private final AuditNotificationPort auditNotification;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public SchedulingService(
            SchedulingStorePort store,
            TenantIdentityPort identityPort,
            AuditNotificationPort auditNotification,
            ApplicationEventPublisher eventPublisher,
            Clock clock
    ) {
        this.store = store;
        this.identityPort = identityPort;
        this.auditNotification = auditNotification;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ShiftTemplateDto> listTemplates(AuthenticatedPrincipal principal, UUID branchIdFilter) {
        List<ShiftTemplate> templates = store.findTemplatesByTenant(principal.tenantId());
        return templates.stream()
                .filter(t -> branchIdFilter == null || t.branchId() == null || branchIdFilter.equals(t.branchId()))
                .filter(t -> principal.isTenantWide() || t.branchId() == null || t.branchId().equals(principal.defaultBranchId()))
                .map(this::toTemplateDto)
                .toList();
    }

    @Transactional
    public ShiftTemplateDto createTemplate(AuthenticatedPrincipal principal, CreateShiftTemplateRequest req) {
        if (!ShiftOverlapPolicy.isValidBreakPolicy(req.breakPolicy())) {
            throw AppException.badRequest("VALIDATION_ERROR", "Chính sách nghỉ giữa ca phải là NONE, FIXED_WINDOW hoặc FLEXIBLE_DURATION.");
        }
        String shiftPattern = ShiftOverlapPolicy.normalizeShiftPattern(req.shiftPattern());
        if (shiftPattern == null) {
            throw AppException.badRequest("VALIDATION_ERROR", "Mô hình ca phải thuộc FIXED, ROTATING, SPLIT_SHIFT, MINI_SHIFT, OPEN_SHIFT hoặc FLEXTIME.");
        }
        int minRestMinutes = req.minRestMinutesBetweenShifts() != null
                ? req.minRestMinutesBetweenShifts()
                : ShiftOverlapPolicy.DEFAULT_MIN_REST_MINUTES;
        if (minRestMinutes < 0 || minRestMinutes > 1440) {
            throw AppException.badRequest("VALIDATION_ERROR", "Thời gian nghỉ tối thiểu giữa 2 ca phải từ 0 đến 1440 phút.");
        }
        String breakPolicy = req.breakPolicy().trim().toUpperCase(Locale.ROOT);
        if (!req.crossesMidnight() && !req.endTime().isAfter(req.startTime())) {
            throw AppException.badRequest("VALIDATION_ERROR", "Giờ kết thúc ca phải sau giờ bắt đầu (hoặc bật chế độ ca đêm qua 00:00).");
        }
        if ("FIXED_WINDOW".equals(breakPolicy) && (req.breakStartTime() == null || req.breakEndTime() == null)) {
            throw AppException.badRequest("VALIDATION_ERROR", "Ca nghỉ cố định cần cung cấp giờ bắt đầu và kết thúc nghỉ.");
        }

        UUID branchId = req.branchId();
        String branchType = req.branchType();
        if (branchId != null) {
            BranchSummaryDto branch = identityPort.findBranchById(principal.tenantId(), branchId)
                    .orElseThrow(() -> AppException.forbidden("BRANCH_ACCESS_DENIED", "Chi nhánh không hợp lệ hoặc ngoài phạm vi quản lý."));
            if (!identityPort.canAccessBranch(principal.tenantId(), principal.role(), principal.defaultBranchId(), branchId)) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền tạo mẫu ca cho chi nhánh này.");
            }
            if (branchType == null || branchType.isBlank()) {
                branchType = branch.branchType();
            }
        }
        if (branchType != null && !branchType.isBlank()) {
            branchType = branchType.trim().toUpperCase(Locale.ROOT);
            if (!Set.of("OFFICE", "CAFE").contains(branchType)) {
                throw AppException.badRequest("VALIDATION_ERROR", "Loại chi nhánh phải là OFFICE hoặc CAFE.");
            }
        } else {
            branchType = null;
        }

        int heartbeatInterval = req.heartbeatIntervalMinutes() != null && req.heartbeatIntervalMinutes() > 0
                ? req.heartbeatIntervalMinutes()
                : 3;
        boolean heartbeatEnabled = req.heartbeatEnabled() == null || req.heartbeatEnabled();

        Instant now = Instant.now(clock);
        ShiftTemplate saved = store.saveTemplate(new ShiftTemplate(
                TimeOrderedUuid.create(now),
                principal.tenantId(),
                branchId,
                branchType,
                req.name().trim(),
                shiftPattern,
                minRestMinutes,
                req.startTime(),
                req.endTime(),
                req.crossesMidnight(),
                breakPolicy,
                req.breakStartTime(),
                req.breakEndTime(),
                req.maxBreakMinutes() != null ? req.maxBreakMinutes() : 0,
                heartbeatEnabled,
                heartbeatInterval,
                req.lateGraceMinutes(),
                req.earlyLeaveGraceMinutes(),
                req.maxTempOutMinutes(),
                req.requiredWorkMinutes(),
                now
        ));

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "SHIFT_TEMPLATE_CREATED", "SHIFT_TEMPLATE",
                saved.id().toString(), "SUCCESS",
                Map.of("name", saved.name(), "breakPolicy", saved.breakPolicy(), "crossesMidnight", saved.crossesMidnight())
        );

        return toTemplateDto(saved);
    }

    @Transactional
    public List<WorkShiftDto> bulkAssignRoster(AuthenticatedPrincipal principal, BulkRosterRequest req) {
        Instant now = Instant.now(clock);
        Map<UUID, List<WorkShift>> stagedByUser = new HashMap<>();
        List<WorkShift> created = new ArrayList<>();

        for (RosterItemRequest item : req.items()) {
            if (!item.scheduledEndAt().isAfter(item.scheduledStartAt())) {
                throw AppException.badRequest("VALIDATION_ERROR", "Giờ kết thúc ca phải sau giờ bắt đầu.");
            }

            if (identityPort.findBranchById(principal.tenantId(), item.branchId()).isEmpty()
                    || !identityPort.canAccessBranch(principal.tenantId(), principal.role(), principal.defaultBranchId(), item.branchId())) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền xếp ca tại chi nhánh này.");
            }

            UserIdentityDto target = identityPort.findUserById(principal.tenantId(), item.userId())
                    .filter(UserIdentityDto::active)
                    .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy nhân sự đang hoạt động để xếp ca."));
            enforceShiftAssigneePolicy(principal, item.branchId(), target);

            int minRestMinutes = ShiftOverlapPolicy.DEFAULT_MIN_REST_MINUTES;
            if (item.shiftTemplateId() != null) {
                ShiftTemplate tpl = store.findTemplateById(principal.tenantId(), item.shiftTemplateId())
                        .orElseThrow(() -> AppException.notFound("SHIFT_TEMPLATE_NOT_FOUND", "Không tìm thấy mẫu ca làm việc."));
                minRestMinutes = tpl.minRestMinutesBetweenShifts();
            }

            Instant guardStart = item.scheduledStartAt().minus(24, ChronoUnit.HOURS);
            Instant guardEnd = item.scheduledEndAt().plus(24, ChronoUnit.HOURS);
            List<WorkShift> existing = new ArrayList<>(
                    store.findUserShiftsInRange(principal.tenantId(), item.userId(), guardStart, guardEnd)
            );
            existing.addAll(stagedByUser.getOrDefault(item.userId(), List.of()));

            String assignedPosition = normalizeAssignedPosition(item.assignedPosition(), target);

            List<WorkShift> sameWindowShifts = new ArrayList<>();
            List<WorkShift> otherWindowShifts = new ArrayList<>();
            for (WorkShift s : existing) {
                if ("CANCELLED".equalsIgnoreCase(s.status())) continue;
                if (s.scheduledStartAt().equals(item.scheduledStartAt())
                        && s.scheduledEndAt().equals(item.scheduledEndAt())) {
                    sameWindowShifts.add(s);
                } else {
                    otherWindowShifts.add(s);
                }
            }

            if (ShiftOverlapPolicy.hasOverlap(item.scheduledStartAt(), item.scheduledEndAt(), otherWindowShifts)) {
                WorkShift conflict = otherWindowShifts.stream()
                        .filter(s -> item.scheduledStartAt().isBefore(s.scheduledEndAt())
                                && item.scheduledEndAt().isAfter(s.scheduledStartAt()))
                        .findFirst()
                        .orElse(null);
                String conflictRange = conflict != null
                        ? " (" + HH_MM.format(conflict.scheduledStartAt()) + " - " + HH_MM.format(conflict.scheduledEndAt()) + ")"
                        : "";
                throw AppException.conflict(
                        "SHIFT_OVERLAP",
                        "Nhân sự đã có ca làm việc trùng khung giờ" + conflictRange + "."
                );
            }

            if (!sameWindowShifts.isEmpty()) {
                boolean duplicatePosition = sameWindowShifts.stream().anyMatch(s -> {
                    String existingPos = s.assignedPosition() != null ? s.assignedPosition().trim() : "";
                    String candPos = assignedPosition != null ? assignedPosition.trim() : "";
                    return existingPos.equalsIgnoreCase(candPos);
                });
                if (duplicatePosition) {
                    throw AppException.conflict("SHIFT_OVERLAP", "Nhân sự đã được xếp vào vị trí này trong cùng ca rồi.");
                }
                if (!Boolean.TRUE.equals(item.allowMultiPositionSameShift())) {
                    throw AppException.conflict(
                            "SHIFT_OVERLAP",
                            "Nhân sự đã có ca làm việc trùng khung giờ này. Bật '1 nhân viên làm nhiều vị trí 1 ca' để cho phép."
                    );
                }
                int maxPos = item.maxPositionsPerShift() == null
                        ? 2
                        : Math.max(2, Math.min(5, item.maxPositionsPerShift()));
                if (sameWindowShifts.size() >= maxPos) {
                    throw AppException.conflict(
                            "SHIFT_OVERLAP",
                            "Nhân sự đã đạt tối đa " + maxPos + " vị trí trong cùng 1 ca."
                    );
                }
            }

            if (ShiftOverlapPolicy.violatesClopeningGuard(item.scheduledStartAt(), item.scheduledEndAt(), otherWindowShifts, DEFAULT_ZONE, minRestMinutes)) {
                throw AppException.conflict("CLOPENING_VIOLATION", "Khoảng nghỉ sau ca đêm/ca tối muộn chưa đạt tối thiểu " + (minRestMinutes / 60) + " giờ.");
            }

            if (Boolean.FALSE.equals(item.allowMultiEmployeeSamePosition())
                    && assignedPosition != null
                    && !assignedPosition.isBlank()) {
                List<WorkShift> branchActive = store.findBranchShiftsInRange(
                        principal.tenantId(), item.branchId(), item.scheduledStartAt(), item.scheduledEndAt()
                );
                boolean occupiedByOther = branchActive.stream()
                        .filter(s -> !"CANCELLED".equalsIgnoreCase(s.status()))
                        .filter(s -> !s.userId().equals(item.userId()))
                        .filter(s -> item.scheduledStartAt().isBefore(s.scheduledEndAt())
                                && item.scheduledEndAt().isAfter(s.scheduledStartAt()))
                        .anyMatch(s -> s.assignedPosition() != null
                                && s.assignedPosition().trim().equalsIgnoreCase(assignedPosition.trim()));
                if (occupiedByOther) {
                    throw AppException.conflict(
                            "POSITION_OCCUPIED",
                            "Vị trí " + assignedPosition + " trong ca này đã có nhân viên khác đảm nhiệm. Bật 'Nhiều nhân viên 1 vị trí' trong Tùy chỉnh ca để cho phép."
                    );
                }
            }

            WorkShift saved = store.saveWorkShift(new WorkShift(
                    TimeOrderedUuid.create(now),
                    principal.tenantId(),
                    item.branchId(),
                    item.userId(),
                    item.shiftTemplateId(),
                    item.scheduledStartAt(),
                    item.scheduledEndAt(),
                    "SCHEDULED",
                    0L,
                    now,
                    null,
                    assignedPosition
            ));
            stagedByUser.computeIfAbsent(item.userId(), k -> new ArrayList<>()).add(saved);
            created.add(saved);
        }

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "ROSTER_BULK_ASSIGNED", "WORK_SHIFT",
                created.isEmpty() ? principal.tenantId().toString() : created.get(0).id().toString(),
                "SUCCESS", Map.of("assignedCount", created.size())
        );

        return mapWorkShiftDtos(principal.tenantId(), created);
    }

    /**
     * Assigns a Split Shift (2 customizable time windows on the same operational day)
     * sharing one splitGroupId in a single transaction.
     */
    @Transactional
    public List<WorkShiftDto> assignSplitShift(AuthenticatedPrincipal principal, AssignSplitShiftRequest req) {
        if (!req.segment1EndAt().isAfter(req.segment1StartAt())) {
            throw AppException.badRequest("VALIDATION_ERROR", "Giờ kết thúc khung 1 phải sau giờ bắt đầu khung 1.");
        }
        if (!req.segment2EndAt().isAfter(req.segment2StartAt())) {
            throw AppException.badRequest("VALIDATION_ERROR", "Giờ kết thúc khung 2 phải sau giờ bắt đầu khung 2.");
        }
        if (!req.segment2StartAt().isAfter(req.segment1EndAt())) {
            throw AppException.badRequest("VALIDATION_ERROR", "Khung giờ 2 của ca gãy phải bắt đầu sau khi khung giờ 1 kết thúc.");
        }
        if (identityPort.findBranchById(principal.tenantId(), req.branchId()).isEmpty()
                || !identityPort.canAccessBranch(principal.tenantId(), principal.role(), principal.defaultBranchId(), req.branchId())) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền xếp ca tại chi nhánh này.");
        }
        UserIdentityDto target = identityPort.findUserById(principal.tenantId(), req.userId())
                .filter(UserIdentityDto::active)
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy nhân sự đang hoạt động để xếp ca."));
        enforceShiftAssigneePolicy(principal, req.branchId(), target);

        int minRestMinutes = ShiftOverlapPolicy.DEFAULT_MIN_REST_MINUTES;
        if (req.shiftTemplateId() != null) {
            ShiftTemplate tpl = store.findTemplateById(principal.tenantId(), req.shiftTemplateId())
                    .orElseThrow(() -> AppException.notFound("SHIFT_TEMPLATE_NOT_FOUND", "Không tìm thấy mẫu ca làm việc."));
            minRestMinutes = tpl.minRestMinutesBetweenShifts();
        }

        Instant guardStart = req.segment1StartAt().minus(24, ChronoUnit.HOURS);
        Instant guardEnd = req.segment2EndAt().plus(24, ChronoUnit.HOURS);
        List<WorkShift> existing = store.findUserShiftsInRange(principal.tenantId(), req.userId(), guardStart, guardEnd);

        if (ShiftOverlapPolicy.hasOverlap(req.segment1StartAt(), req.segment1EndAt(), existing)
                || ShiftOverlapPolicy.hasOverlap(req.segment2StartAt(), req.segment2EndAt(), existing)) {
            throw AppException.conflict("SHIFT_OVERLAP", "Nhân sự đã có ca làm việc trùng với một trong hai khung giờ ca gãy.");
        }
        if (ShiftOverlapPolicy.violatesClopeningGuard(req.segment1StartAt(), req.segment1EndAt(), existing, DEFAULT_ZONE, minRestMinutes)
                || ShiftOverlapPolicy.violatesClopeningGuard(req.segment2StartAt(), req.segment2EndAt(), existing, DEFAULT_ZONE, minRestMinutes)) {
            throw AppException.conflict("CLOPENING_VIOLATION", "Khoảng nghỉ sau ca đêm/ca tối muộn chưa đạt tối thiểu " + (minRestMinutes / 60) + " giờ.");
        }

        Instant now = Instant.now(clock);
        UUID splitGroupId = TimeOrderedUuid.create(now);
        String assignedPosition = normalizeAssignedPosition(req.assignedPosition(), target);
        WorkShift seg1 = store.saveWorkShift(new WorkShift(
                TimeOrderedUuid.create(now), principal.tenantId(), req.branchId(), req.userId(),
                req.shiftTemplateId(), req.segment1StartAt(), req.segment1EndAt(),
                "SCHEDULED", 0L, now, splitGroupId, assignedPosition
        ));
        WorkShift seg2 = store.saveWorkShift(new WorkShift(
                TimeOrderedUuid.create(now), principal.tenantId(), req.branchId(), req.userId(),
                req.shiftTemplateId(), req.segment2StartAt(), req.segment2EndAt(),
                "SCHEDULED", 0L, now, splitGroupId, assignedPosition
        ));

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "SPLIT_SHIFT_ASSIGNED", "WORK_SHIFT",
                splitGroupId.toString(), "SUCCESS",
                Map.of("userId", req.userId().toString(), "branchId", req.branchId().toString(),
                        "segment1Id", seg1.id().toString(), "segment2Id", seg2.id().toString())
        );

        return mapWorkShiftDtos(principal.tenantId(), List.of(seg1, seg2));
    }

    private void enforceShiftAssigneePolicy(
            AuthenticatedPrincipal principal,
            UUID branchId,
            UserIdentityDto target
    ) {
        String targetRole = target.role() == null ? "EMPLOYEE" : target.role().trim().toUpperCase(Locale.ROOT);
        if ("OWNER".equals(targetRole)) {
            throw AppException.forbidden(
                    "FORBIDDEN",
                    "Không thể xếp ca làm việc cho Chủ hệ thống."
            );
        }
        if ("MANAGER".equalsIgnoreCase(principal.role())) {
            boolean isSelf = principal.userId().equals(target.id());
            boolean isBranchEmployee = "EMPLOYEE".equals(targetRole)
                    && target.defaultBranchId() != null
                    && target.defaultBranchId().equals(branchId);
            if (!isSelf && !isBranchEmployee) {
                throw AppException.forbidden(
                        "FORBIDDEN",
                        "Quản lý chi nhánh chỉ được xếp ca cho nhân viên thuộc chi nhánh mình hoặc cho chính bản thân (làm bù ca)."
                );
            }
        }
    }

    @Transactional(readOnly = true)
    public List<WorkShiftDto> getMyUpcomingShifts(AuthenticatedPrincipal principal, Instant from, Instant to) {
        Instant now = Instant.now(clock);
        Instant start = from != null ? from : now.minus(12, ChronoUnit.HOURS);
        Instant end = to != null ? to : now.plus(14, ChronoUnit.DAYS);
        List<WorkShift> shifts = store.findUserShiftsInRange(
                principal.tenantId(),
                principal.userId(),
                start,
                end
        ).stream().filter(s -> !"CANCELLED".equalsIgnoreCase(s.status())).toList();
        return mapWorkShiftDtos(principal.tenantId(), shifts);
    }

    @Transactional
    public WorkShiftDto cancelWorkShift(AuthenticatedPrincipal principal, UUID shiftId) {
        WorkShift existing = store.findWorkShiftById(principal.tenantId(), shiftId)
                .orElseThrow(() -> AppException.notFound("SHIFT_NOT_FOUND", "Không tìm thấy ca làm việc để xóa."));
        if (identityPort.findBranchById(principal.tenantId(), existing.branchId()).isEmpty()
                || !identityPort.canAccessBranch(principal.tenantId(), principal.role(), principal.defaultBranchId(), existing.branchId())) {
            throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền xóa ca tại chi nhánh này.");
        }
        if ("ACTIVE".equalsIgnoreCase(existing.status()) || "COMPLETED".equalsIgnoreCase(existing.status())) {
            throw AppException.unprocessable("INVALID_SHIFT_STATE", "Không thể xóa ca đã chấm công hoặc đã hoàn thành.");
        }
        List<WorkShift> cancelled = store.cancelWorkShiftOrSplitGroup(principal.tenantId(), shiftId);
        WorkShift first = cancelled.isEmpty() ? existing : cancelled.get(0);
        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "WORK_SHIFT_CANCELLED", "WORK_SHIFT",
                first.id().toString(), "SUCCESS",
                Map.of("branchId", first.branchId().toString(), "userId", first.userId().toString(),
                        "cancelledCount", cancelled.size())
        );
        return mapWorkShiftDtos(principal.tenantId(), List.of(first)).get(0);
    }

    /**
     * Branch roster query enforcing strict tenant + branch ABAC (TC-002: cross-tenant branch -> 403 FORBIDDEN).
     */
    @Transactional(noRollbackFor = AppException.class)
    public List<WorkShiftDto> getBranchShifts(
            AuthenticatedPrincipal principal,
            UUID branchId,
            Instant from,
            Instant to
    ) {
        if (identityPort.findBranchById(principal.tenantId(), branchId).isEmpty()
                || !identityPort.canAccessBranch(principal.tenantId(), principal.role(), principal.defaultBranchId(), branchId)) {
            auditNotification.recordAudit(
                    principal.tenantId(), principal.userId(), "BRANCH_SHIFTS_ACCESS_DENIED", "BRANCH",
                    branchId.toString(), "DENIED", Map.of("role", principal.role())
            );
            throw AppException.forbidden("FORBIDDEN", "Bạn không có quyền truy cập lịch ca của chi nhánh này.");
        }
        Instant now = Instant.now(clock);
        Instant start = from != null ? from : now.minus(1, ChronoUnit.DAYS);
        Instant end = to != null ? to : now.plus(14, ChronoUnit.DAYS);
        List<WorkShift> shifts = store.findBranchShiftsInRange(principal.tenantId(), branchId, start, end).stream()
                .filter(s -> !"CANCELLED".equalsIgnoreCase(s.status()))
                .toList();
        return mapWorkShiftDtos(principal.tenantId(), shifts);
    }

    @Transactional(readOnly = true)
    public List<WeeklyShiftItemDto> getWeeklyShifts(AuthenticatedPrincipal principal, LocalDate weekStart) {
        LocalDate baseMonday = weekStart != null
                ? weekStart
                : LocalDate.now(clock.withZone(DEFAULT_ZONE)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Instant from = baseMonday.atStartOfDay(DEFAULT_ZONE).toInstant();
        Instant to = baseMonday.plusDays(7).atStartOfDay(DEFAULT_ZONE).toInstant();

        List<WorkShift> shifts = store.findUserShiftsInRange(principal.tenantId(), principal.userId(), from, to).stream()
                .filter(s -> !"CANCELLED".equalsIgnoreCase(s.status()))
                .toList();
        Map<UUID, ShiftTemplate> templates = loadTemplates(principal.tenantId(), shifts);
        Map<UUID, String> branchNames = identityPort.findBranchesByTenant(principal.tenantId()).stream()
                .collect(Collectors.toMap(BranchSummaryDto::id, BranchSummaryDto::name, (a, b) -> a));

        return shifts.stream().map(s -> {
            ShiftTemplate tpl = s.shiftTemplateId() == null ? null : templates.get(s.shiftTemplateId());
            LocalDate localDate = s.scheduledStartAt().atZone(DEFAULT_ZONE).toLocalDate();
            int dayIndex = localDate.getDayOfWeek().getValue() - 1;
            String title = tpl != null ? tpl.name() : "Ca làm việc";
            String range = HH_MM.format(s.scheduledStartAt()) + " - " + HH_MM.format(s.scheduledEndAt());
            String note = tpl != null && tpl.crossesMidnight()
                    ? "Ca đêm qua 00:00"
                    : (tpl != null && "FIXED_WINDOW".equals(tpl.breakPolicy()) ? "Nghỉ trưa cố định" : "Theo lịch chi nhánh");
            return new WeeklyShiftItemDto(
                    s.id().toString(),
                    dayIndex,
                    vietnameseDayLabel(localDate.getDayOfWeek()),
                    String.format("%02d", localDate.getDayOfMonth()),
                    title,
                    range,
                    branchNames.getOrDefault(s.branchId(), "Chi nhánh"),
                    s.status(),
                    shiftStatusLabel(s.status()),
                    note,
                    "SCHEDULED".equalsIgnoreCase(s.status())
            );
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<SwapCandidateDto> getSwapCandidates(AuthenticatedPrincipal principal, UUID shiftId) {
        WorkShift shift = store.findWorkShiftById(principal.tenantId(), shiftId)
                .filter(s -> s.userId().equals(principal.userId()))
                .orElseThrow(() -> AppException.notFound("SHIFT_NOT_FOUND", "Không tìm thấy ca làm việc của bạn."));

        List<UserIdentityDto> colleagues = identityPort.findActiveUsersByBranch(principal.tenantId(), shift.branchId());
        Instant guardStart = shift.scheduledStartAt().minus(24, ChronoUnit.HOURS);
        Instant guardEnd = shift.scheduledEndAt().plus(24, ChronoUnit.HOURS);

        List<SwapCandidateDto> candidates = new ArrayList<>();
        for (UserIdentityDto col : colleagues) {
            if (col.id().equals(principal.userId())) continue;
            List<WorkShift> colShifts = store.findUserShiftsInRange(principal.tenantId(), col.id(), guardStart, guardEnd);
            boolean conflict = ShiftOverlapPolicy.hasOverlap(shift.scheduledStartAt(), shift.scheduledEndAt(), colShifts)
                    || ShiftOverlapPolicy.violatesClopeningGuard(shift.scheduledStartAt(), shift.scheduledEndAt(), colShifts, DEFAULT_ZONE);
            if (!conflict) {
                candidates.add(new SwapCandidateDto(
                        col.id().toString(),
                        initials(col.fullName()),
                        col.fullName(),
                        "Trống khung giờ này",
                        false
                ));
            }
        }
        return candidates;
    }

    @Transactional
    public ShiftSwapResponseDto createSwapRequest(
            AuthenticatedPrincipal principal,
            UUID shiftId,
            ShiftSwapSubmitRequest req
    ) {
        WorkShift shift = store.findWorkShiftById(principal.tenantId(), shiftId)
                .filter(s -> s.userId().equals(principal.userId()))
                .orElseThrow(() -> AppException.notFound("SHIFT_NOT_FOUND", "Không tìm thấy ca làm việc của bạn."));
        if (!"SCHEDULED".equalsIgnoreCase(shift.status())) {
            throw AppException.unprocessable("INVALID_SHIFT_STATE", "Chỉ có thể gửi yêu cầu đổi ca ở trạng thái đã lên lịch.");
        }

        UUID targetUserId = null;
        if (req.targetColleagueId() != null && !req.targetColleagueId().isBlank()) {
            try {
                targetUserId = UUID.fromString(req.targetColleagueId().trim());
            } catch (IllegalArgumentException ex) {
                throw AppException.badRequest("VALIDATION_ERROR", "Mã nhân sự nhận đổi ca không hợp lệ.");
            }
            if (targetUserId.equals(principal.userId())) {
                throw AppException.badRequest("VALIDATION_ERROR", "Không thể tự đổi ca với chính mình.");
            }
            identityPort.findUserById(principal.tenantId(), targetUserId)
                    .filter(UserIdentityDto::active)
                    .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy đồng nghiệp nhận đổi ca."));
        }

        Instant now = Instant.now(clock);
        ShiftSwap saved = store.saveShiftSwap(new ShiftSwap(
                TimeOrderedUuid.create(now),
                principal.tenantId(),
                shiftId,
                principal.userId(),
                targetUserId,
                req.reason().trim(),
                "PENDING",
                0L,
                now
        ));

        String summary = "Đổi ca " + HH_MM.format(shift.scheduledStartAt()) + "–" + HH_MM.format(shift.scheduledEndAt());
        eventPublisher.publishEvent(new ShiftSwapRequestedEvent(
                principal.tenantId(),
                saved.id(),
                shiftId,
                principal.userId(),
                targetUserId,
                shift.version(),
                summary,
                saved.reason()
        ));

        auditNotification.recordAudit(
                principal.tenantId(), principal.userId(), "SHIFT_SWAP_REQUESTED", "SHIFT_SWAP",
                saved.id().toString(), "SUCCESS",
                Map.of("workShiftId", shiftId.toString(), "hasTarget", targetUserId != null)
        );
        if (targetUserId != null) {
            auditNotification.sendNotification(
                    principal.tenantId(), targetUserId, "SHIFT_SWAP",
                    "Yêu cầu đổi ca làm việc",
                    "Đồng nghiệp muốn đổi ca vào lúc " + HH_MM.format(shift.scheduledStartAt()) + ". Lý do: " + saved.reason()
            );
        }

        return new ShiftSwapResponseDto(
                saved.id().toString(),
                saved.workShiftId().toString(),
                saved.targetUserId() == null ? null : saved.targetUserId().toString(),
                saved.status(),
                saved.version()
        );
    }

    private static String normalizeAssignedPosition(String requested, UserIdentityDto target) {
        if (requested != null && !requested.isBlank()) {
            String trimmed = requested.trim();
            return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
        }
        if (target != null && target.jobTitle() != null && !target.jobTitle().isBlank()) {
            String trimmed = target.jobTitle().trim();
            return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
        }
        return null;
    }

    private List<WorkShiftDto> mapWorkShiftDtos(UUID tenantId, List<WorkShift> shifts) {
        if (shifts.isEmpty()) return List.of();
        Map<UUID, ShiftTemplate> templates = loadTemplates(tenantId, shifts);
        Set<UUID> userIds = shifts.stream().map(WorkShift::userId).collect(Collectors.toSet());
        Map<UUID, UserIdentityDto> users = identityPort.findUsersByIds(tenantId, userIds);
        return shifts.stream().map(s -> {
            ShiftTemplate tpl = s.shiftTemplateId() == null ? null : templates.get(s.shiftTemplateId());
            UserIdentityDto user = users.get(s.userId());
            String title = tpl != null ? tpl.name() : (s.splitGroupId() != null ? "Ca Gãy" : "Ca làm việc");
            String effectivePos = (s.assignedPosition() != null && !s.assignedPosition().isBlank())
                    ? s.assignedPosition()
                    : (user != null && user.jobTitle() != null ? user.jobTitle() : "");
            String shiftPattern = tpl != null && tpl.shiftPattern() != null
                    ? tpl.shiftPattern()
                    : (s.splitGroupId() != null ? "SPLIT_SHIFT" : "FIXED");
            return new WorkShiftDto(
                    s.id().toString(),
                    s.branchId().toString(),
                    s.userId().toString(),
                    user != null ? user.displayNameWithTitle() : "Nhân sự",
                    user != null ? user.fullName() : "Nhân sự",
                    effectivePos,
                    shiftPattern,
                    title,
                    ISO_OFFSET.format(s.scheduledStartAt()),
                    ISO_OFFSET.format(s.scheduledEndAt()),
                    tpl != null && tpl.crossesMidnight(),
                    tpl != null ? tpl.breakPolicy() : "NONE",
                    tpl == null || tpl.heartbeatEnabled(),
                    s.status(),
                    s.splitGroupId() != null ? s.splitGroupId().toString() : null
            );
        }).toList();
    }

    private Map<UUID, ShiftTemplate> loadTemplates(UUID tenantId, List<WorkShift> shifts) {
        Set<UUID> ids = shifts.stream()
                .map(WorkShift::shiftTemplateId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return store.findTemplatesByIds(tenantId, ids);
    }

    private ShiftTemplateDto toTemplateDto(ShiftTemplate t) {
        return new ShiftTemplateDto(
                t.id().toString(),
                t.branchId() == null ? null : t.branchId().toString(),
                t.branchType(),
                t.name(),
                t.shiftPattern(),
                t.minRestMinutesBetweenShifts(),
                t.startTime().toString(),
                t.endTime().toString(),
                t.crossesMidnight(),
                t.breakPolicy(),
                t.breakStartTime() == null ? null : t.breakStartTime().toString(),
                t.breakEndTime() == null ? null : t.breakEndTime().toString(),
                t.maxBreakMinutes(),
                t.heartbeatEnabled(),
                t.heartbeatIntervalMinutes(),
                t.lateGraceMinutes(),
                t.earlyLeaveGraceMinutes(),
                t.maxTempOutMinutes(),
                t.requiredWorkMinutes()
        );
    }

    private String vietnameseDayLabel(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> "T2";
            case TUESDAY -> "T3";
            case WEDNESDAY -> "T4";
            case THURSDAY -> "T5";
            case FRIDAY -> "T6";
            case SATURDAY -> "T7";
            case SUNDAY -> "CN";
        };
    }

    private String shiftStatusLabel(String status) {
        return switch (status.toUpperCase(Locale.ROOT)) {
            case "ACTIVE" -> "Đang trong ca";
            case "COMPLETED" -> "Hoàn thành";
            case "MISSED" -> "Vắng mặt";
            case "CANCELLED" -> "Đã hủy";
            default -> "Đã lên lịch";
        };
    }

    private String initials(String fullName) {
        if (fullName == null || fullName.isBlank()) return "NV";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.ROOT);
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase(Locale.ROOT);
    }
}
