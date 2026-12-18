package com.smartattendance.integration;

import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionPort;
import com.smartattendance.modules.attendance.contracts.AttendanceQueryPort;
import com.smartattendance.modules.identity_tenant.contracts.BranchSummaryDto;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.requests_approvals.contracts.RequestApprovalPort;
import com.smartattendance.modules.scheduling.contracts.RosterPairDto;
import com.smartattendance.modules.scheduling.contracts.ShiftSchedulePort;
import com.smartattendance.shared.ApiEnvelope;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Composition-root read controller aggregating real-time branch presence from M2 scheduling/identity
 * and M3 AttendanceQueryPort with strict Branch ABAC.
 */
@RestController
@RequestMapping("/api/v1")
@Profile("!dev-stub")
public class ManagerLivePresenceController {

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm").withZone(DEFAULT_ZONE);

    private final TenantIdentityPort identityPort;
    private final ShiftSchedulePort shiftSchedulePort;
    private final RequestApprovalPort requestApprovalPort;
    private final ObjectProvider<AttendanceQueryPort> attendanceQueryProvider;
    private final ObjectProvider<AttendanceCorrectionPort> attendanceCorrectionProvider;
    private final Clock clock;

    public ManagerLivePresenceController(
            TenantIdentityPort identityPort,
            ShiftSchedulePort shiftSchedulePort,
            RequestApprovalPort requestApprovalPort,
            ObjectProvider<AttendanceQueryPort> attendanceQueryProvider,
            ObjectProvider<AttendanceCorrectionPort> attendanceCorrectionProvider,
            Clock clock
    ) {
        this.identityPort = identityPort;
        this.shiftSchedulePort = shiftSchedulePort;
        this.requestApprovalPort = requestApprovalPort;
        this.attendanceQueryProvider = attendanceQueryProvider;
        this.attendanceCorrectionProvider = attendanceCorrectionProvider;
        this.clock = clock;
    }

    public record LivePresenceItemDto(
            String initials,
            String fullName,
            String detailLine,
            String status,
            String statusLabel,
            String branchId,
            boolean warning,
            String alertId,
            String alertStartedAt,
            String alertLastOutsideAt,
            String alertEndedAt,
            boolean alertVerified
    ) {}

    public record VerifyGeofenceAlertRequest(
            Instant startedAt,
            Instant endedAt
    ) {}

    public record LivePresenceSummaryDto(
            int inShiftCount,
            int onBreakCount,
            int tempOutCount,
            int warningCount,
            String currentShiftLabel,
            List<LivePresenceItemDto> items
    ) {}

    @GetMapping("/manager/live-presence")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<LivePresenceSummaryDto>> getLivePresence(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) UUID branchId
    ) {
        List<BranchSummaryDto> visibleBranches = resolveVisibleBranches(principal, branchId);
        Instant now = Instant.now(clock);
        Instant windowStart = now.minus(12, ChronoUnit.HOURS);
        Instant windowEnd = now.plus(12, ChronoUnit.HOURS);

        AttendanceQueryPort attendanceQuery = attendanceQueryProvider.getIfAvailable();

        int inShift = 0;
        int onBreak = 0;
        int tempOut = 0;
        int warnings = 0;
        List<LivePresenceItemDto> items = new ArrayList<>();

        for (BranchSummaryDto branch : visibleBranches) {
            List<RosterPairDto> shifts = shiftSchedulePort.findBranchShiftsInWindow(
                    principal.tenantId(), branch.id(), windowStart, windowEnd
            );
            if (shifts.isEmpty()) continue;

            Set<UUID> userIds = shifts.stream().map(RosterPairDto::userId).collect(Collectors.toSet());
            Map<UUID, UserIdentityDto> users = identityPort.findUsersByIds(principal.tenantId(), userIds);

            Map<UUID, AttendanceQueryPort.Presence> presenceByShift = new HashMap<>();
            if (attendanceQuery != null) {
                List<AttendanceQueryPort.RosterPair> rosterPairs = shifts.stream()
                        .map(s -> new AttendanceQueryPort.RosterPair(
                                s.userId(), s.shiftId(), s.startsAt(), s.endsAt(),
                                !s.cancelled() && !requestApprovalPort.hasApprovedLeaveForShift(
                                        principal.tenantId(), s.userId(), s.shiftId(), s.startsAt(), s.endsAt()
                                )
                        ))
                        .toList();
                for (AttendanceQueryPort.Presence p : attendanceQuery.presence(principal.tenantId(), branch.id(), rosterPairs, now)) {
                    presenceByShift.put(p.shiftId(), p);
                }
            }

            for (RosterPairDto shift : shifts) {
                if (shift.cancelled()) continue;
                UserIdentityDto user = users.get(shift.userId());
                String fullName = user != null ? user.fullName() : "Nhân sự";
                AttendanceQueryPort.Presence p = presenceByShift.get(shift.shiftId());

                String status = "SCHEDULED";
                String statusLabel = "Chưa vào ca";
                String detailLine = branch.name() + " • Ca " + HH_MM.format(shift.startsAt()) + "-" + HH_MM.format(shift.endsAt());
                boolean isWarn = false;
                String alertId = null;
                String alertStartedAt = null;
                String alertLastOutsideAt = null;
                String alertEndedAt = null;
                boolean alertVerified = false;

                if (p != null) {
                    if (p.confirmedGeofenceAlert() != null) {
                        alertId = p.confirmedGeofenceAlert().toString();
                    }
                    if (p.alertStartedAt() != null) alertStartedAt = p.alertStartedAt().toString();
                    if (p.alertLastOutsideAt() != null) alertLastOutsideAt = p.alertLastOutsideAt().toString();
                    if (p.alertEndedAt() != null) alertEndedAt = p.alertEndedAt().toString();
                    alertVerified = p.alertVerified();
                }

                if (p != null && p.sessionStatus() != null) {
                    status = p.sessionStatus();
                    // BR-004. The first outside signal is private to the employee. Keep historical
                    // alert IDs for verification without labelling a returned employee as outside.
                    boolean outside = "OUT_OF_BOUNDS".equals(status) && p.confirmedGeofenceAlert() != null
                            && p.alertEndedAt() == null;
                    if ("OUT_OF_BOUNDS".equals(status) && !outside) status = "PRESENT";
                    if (p.signalLost() || outside || p.returnOverdue()) {
                        warnings++;
                        isWarn = true;
                        statusLabel = outside ? "Ngoài phạm vi" : (p.returnOverdue() ? "Quá giờ quay lại" : "Mất tín hiệu");
                    } else if ("ON_BREAK".equals(status)) {
                        onBreak++;
                        statusLabel = "Đang nghỉ giữa ca";
                    } else if ("TEMPORARILY_AWAY".equals(status)) {
                        tempOut++;
                        statusLabel = "Ra ngoài tạm thời";
                    } else if ("PRESENT".equals(status)) {
                        inShift++;
                        statusLabel = "Đang làm việc";
                    } else if ("CHECKED_OUT".equals(status)) {
                        statusLabel = "Đã kết thúc ca";
                    } else if ("NO_CHECK_IN".equals(status) || "SCHEDULED".equals(status)) {
                        statusLabel = "Chưa vào ca";
                    } else if ("PENDING_CORRECTION".equals(status)) {
                        statusLabel = "Chờ giải trình";
                    } else if ("ABSENCE_REVIEW".equals(status)) {
                        warnings++;
                        isWarn = true;
                        statusLabel = "Cần xác minh vắng mặt";
                    } else if ("ABSENT".equals(status)) {
                        warnings++;
                        isWarn = true;
                        statusLabel = "Vắng mặt";
                    } else {
                        statusLabel = "Chưa vào ca";
                    }
                    if (p.lastHeartbeatAt() != null) {
                        detailLine = branch.name() + " • Cập nhật " + HH_MM.format(p.lastHeartbeatAt());
                    }
                }

                items.add(new LivePresenceItemDto(
                        initials(fullName),
                        fullName,
                        detailLine,
                        status,
                        statusLabel,
                        branch.id().toString(),
                        isWarn,
                        alertId,
                        alertStartedAt,
                        alertLastOutsideAt,
                        alertEndedAt,
                        alertVerified
                ));
            }
        }

        String shiftLabel = visibleBranches.size() == 1
                ? "Theo dõi trực tiếp • " + visibleBranches.get(0).name()
                : "Theo dõi trực tiếp toàn hệ thống (" + visibleBranches.size() + " chi nhánh)";

        return ResponseEntity.ok(ApiEnvelope.ok(
                new LivePresenceSummaryDto(inShift, onBreak, tempOut, warnings, shiftLabel, items), "live"
        ));
    }

    @PostMapping("/manager/geofence-alerts/{alertId}/verify")
    @PreAuthorize("hasAnyRole('OWNER','MANAGER')")
    @Transactional
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> verifyGeofenceAlert(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID alertId,
            @RequestBody VerifyGeofenceAlertRequest req
    ) {
        AttendanceCorrectionPort correctionPort = attendanceCorrectionProvider.getIfAvailable();
        if (correctionPort == null) {
            throw AppException.badRequest("SERVICE_UNAVAILABLE", "Chức năng đối soát chấm công chưa được bật.");
        }
        if (req == null || req.startedAt() == null || req.endedAt() == null || !req.endedAt().isAfter(req.startedAt())) {
            throw AppException.badRequest("INVALID_DATE_RANGE", "Thời gian kết thúc phải sau thời gian bắt đầu.");
        }
        UUID decisionId = UUID.randomUUID();
        try {
            correctionPort.applyVerifiedInterval(
                    principal.tenantId(), decisionId, alertId, principal.userId(), req.startedAt(), req.endedAt()
            );
        } catch (RuntimeException ex) {
            String msg = ex.getMessage() == null ? "" : ex.getMessage();
            if (msg.contains("CORRECTION_NOT_FOUND")) {
                throw AppException.notFound("ALERT_NOT_FOUND", "Không tìm thấy cảnh báo vượt vùng đã xác nhận.");
            }
            if (msg.contains("FORBIDDEN")) {
                throw AppException.forbidden("FORBIDDEN", "Bạn không có quyền xác minh cảnh báo này.");
            }
            if (msg.contains("INVALID_REQUEST")) {
                throw AppException.unprocessable(
                        "VERIFICATION_REQUIRES_CHECKOUT",
                        "Nhân viên chưa check-out kết thúc ca hoặc khoảng thời gian nằm ngoài ca. Vui lòng xác minh trừ giờ sau khi ca kết thúc."
                );
            }
            throw ex;
        }
        return ResponseEntity.ok(ApiEnvelope.ok(
                Map.of("alertId", alertId.toString(), "decisionId", decisionId.toString(), "verified", true),
                "live"
        ));
    }

    private List<BranchSummaryDto> resolveVisibleBranches(AuthenticatedPrincipal principal, UUID branchIdFilter) {
        if (branchIdFilter != null) {
            if (!identityPort.canAccessBranch(principal.tenantId(), principal.role(), principal.defaultBranchId(), branchIdFilter)) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền theo dõi chi nhánh này.");
            }
            BranchSummaryDto branch = identityPort.findBranchById(principal.tenantId(), branchIdFilter)
                    .orElseThrow(() -> AppException.notFound("BRANCH_NOT_FOUND", "Không tìm thấy chi nhánh."));
            return List.of(branch);
        }

        List<BranchSummaryDto> all = identityPort.findBranchesByTenant(principal.tenantId());
        if (principal.isTenantWide()) {
            return all;
        }
        return all.stream().filter(b -> b.id().equals(principal.defaultBranchId())).toList();
    }

    private String initials(String fullName) {
        if (fullName == null || fullName.isBlank()) return "NV";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.ROOT);
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase(Locale.ROOT);
    }
}
