package com.smartattendance.integration;

import com.smartattendance.modules.attendance.contracts.AttendancePayrollPort;
import com.smartattendance.modules.identity_tenant.contracts.BranchSummaryDto;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.scheduling.contracts.RosterPairDto;
import com.smartattendance.modules.scheduling.contracts.ShiftSchedulePort;
import com.smartattendance.shared.ApiEnvelope;
import com.smartattendance.shared.error.AppException;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Composition-root analytics controller aggregating actual employee work hours across all branches,
 * single branches, and individual employee timelines strictly via module contracts
 * (TenantIdentityPort + ShiftSchedulePort + AttendancePayrollPort).
 */
@RestController
@RequestMapping("/api/v1/analytics/work-hours")
@Profile("!dev-stub")
public class WorkHoursAnalyticsController {

    private static final long MAX_RANGE_DAYS = 366L;
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final TenantIdentityPort identityPort;
    private final ShiftSchedulePort shiftSchedulePort;
    private final ObjectProvider<AttendancePayrollPort> attendancePayrollProvider;
    private final Clock clock;

    public WorkHoursAnalyticsController(
            TenantIdentityPort identityPort,
            ShiftSchedulePort shiftSchedulePort,
            ObjectProvider<AttendancePayrollPort> attendancePayrollProvider,
            Clock clock
    ) {
        this.identityPort = identityPort;
        this.shiftSchedulePort = shiftSchedulePort;
        this.attendancePayrollProvider = attendancePayrollProvider;
        this.clock = clock;
    }

    public record BranchWorkHoursDto(
            String branchId,
            String branchName,
            int staffCount,
            int workedMinutes,
            int regularMinutes,
            int otMinutes,
            int nightMinutes,
            int scheduledShifts,
            int completedShifts
    ) {}

    public record DailyWorkHoursPointDto(
            String date,
            int workedMinutes,
            int regularMinutes,
            int otMinutes,
            int nightMinutes,
            int shiftCount
    ) {}

    public record EmployeeWorkHoursRowDto(
            String employeeId,
            String employeeCode,
            String fullName,
            String displayNameWithTitle,
            String branchId,
            String branchName,
            String role,
            String employmentType,
            BigDecimal hourlyRate,
            int workedMinutes,
            int regularMinutes,
            int otMinutes,
            int nightMinutes,
            int lateMinutes,
            int scheduledShifts,
            int completedShifts
    ) {}

    public record WorkHoursSummaryDto(
            String fromDate,
            String toDate,
            String scopeLabel,
            int totalWorkedMinutes,
            int totalRegularMinutes,
            int totalOtMinutes,
            int totalNightMinutes,
            int totalLateMinutes,
            int totalScheduledShifts,
            int totalCompletedShifts,
            List<BranchWorkHoursDto> branches,
            List<DailyWorkHoursPointDto> dailySeries,
            List<EmployeeWorkHoursRowDto> employees
    ) {}

    public record EmployeeWorkSessionDto(
            String shiftId,
            String workDate,
            String branchName,
            String scheduledRange,
            String actualRange,
            int workedMinutes,
            int regularMinutes,
            int otMinutes,
            int nightMinutes,
            int lateMinutes,
            String status,
            String statusLabel
    ) {}

    public record EmployeeWorkHoursDetailDto(
            String employeeId,
            String employeeCode,
            String fullName,
            String displayNameWithTitle,
            String branchId,
            String branchName,
            String role,
            String employmentType,
            BigDecimal hourlyRate,
            String fromDate,
            String toDate,
            int totalWorkedMinutes,
            int totalRegularMinutes,
            int totalOtMinutes,
            int totalNightMinutes,
            int totalLateMinutes,
            int scheduledShifts,
            int completedShifts,
            List<DailyWorkHoursPointDto> dailySeries,
            List<EmployeeWorkSessionDto> sessions
    ) {}

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','ACCOUNTANT','MANAGER')")
    public ResponseEntity<ApiEnvelope<WorkHoursSummaryDto>> getWorkHoursSummary(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID branchId
    ) {
        UUID tenantId = principal.tenantId();
        ZoneId zone = identityPort.findOrganizationZone(tenantId);
        LocalDate[] bounds = resolveBounds(from, to, zone);
        LocalDate start = bounds[0];
        LocalDate end = bounds[1];

        List<BranchSummaryDto> visibleBranches = resolveVisibleBranches(principal, branchId);
        Set<UUID> visibleBranchIds = visibleBranches.stream().map(BranchSummaryDto::id).collect(Collectors.toSet());
        Map<UUID, String> branchNames = visibleBranches.stream()
                .collect(Collectors.toMap(BranchSummaryDto::id, BranchSummaryDto::name, (a, b) -> a));

        boolean isManager = "MANAGER".equalsIgnoreCase(principal.role());
        List<UserIdentityDto> activeUsers = identityPort.findActiveUsersByTenant(tenantId).stream()
                .filter(u -> !"OWNER".equalsIgnoreCase(u.role()))
                .filter(u -> !isManager || "EMPLOYEE".equalsIgnoreCase(u.role()))
                .filter(u -> u.defaultBranchId() != null && visibleBranchIds.contains(u.defaultBranchId()))
                .sorted(Comparator.comparing(UserIdentityDto::fullName))
                .toList();
        Set<UUID> visibleUserIds = activeUsers.stream().map(UserIdentityDto::id).collect(Collectors.toSet());

        Map<UUID, Long> staffCountByBranch = activeUsers.stream()
                .collect(Collectors.groupingBy(UserIdentityDto::defaultBranchId, Collectors.counting()));

        Instant winStart = start.atStartOfDay(zone).toInstant();
        Instant winEnd = end.plusDays(1).atStartOfDay(zone).toInstant();

        Map<UUID, List<RosterPairDto>> shiftsByBranch = new LinkedHashMap<>();
        Set<UUID> allShiftIds = new HashSet<>();
        for (BranchSummaryDto b : visibleBranches) {
            List<RosterPairDto> branchShifts = shiftSchedulePort.findBranchShiftsInWindow(tenantId, b.id(), winStart, winEnd)
                    .stream()
                    .filter(s -> !s.cancelled())
                    .filter(s -> !s.startsAt().isBefore(winStart) && s.startsAt().isBefore(winEnd))
                    .toList();
            shiftsByBranch.put(b.id(), branchShifts);
            for (RosterPairDto s : branchShifts) {
                allShiftIds.add(s.shiftId());
            }
        }

        Map<UUID, AttendancePayrollPort.Session> sessionByShift = loadSessions(tenantId, allShiftIds);

        Map<UUID, HoursAcc> branchAccMap = new LinkedHashMap<>();
        for (BranchSummaryDto b : visibleBranches) {
            branchAccMap.put(b.id(), new HoursAcc());
        }
        Map<UUID, HoursAcc> empAccMap = new LinkedHashMap<>();
        for (UserIdentityDto u : activeUsers) {
            empAccMap.put(u.id(), new HoursAcc());
        }
        Map<LocalDate, HoursAcc> dailyMap = new TreeMap<>();
        HoursAcc totalAcc = new HoursAcc();

        for (BranchSummaryDto b : visibleBranches) {
            HoursAcc bAcc = branchAccMap.get(b.id());
            for (RosterPairDto shift : shiftsByBranch.getOrDefault(b.id(), List.of())) {
                if (isManager && !visibleUserIds.contains(shift.userId())) continue;
                LocalDate workDate = shift.startsAt().atZone(zone).toLocalDate();
                if (workDate.isBefore(start) || workDate.isAfter(end)) continue;

                AttendancePayrollPort.Session sess = sessionByShift.get(shift.shiftId());
                ComputedShiftMetrics m = computeShiftMetrics(shift, sess, zone);

                bAcc.add(m);
                totalAcc.add(m);
                dailyMap.computeIfAbsent(workDate, d -> new HoursAcc()).add(m);
                HoursAcc eAcc = empAccMap.computeIfAbsent(shift.userId(), id -> new HoursAcc());
                eAcc.add(m);
            }
        }

        List<BranchWorkHoursDto> branchDtos = visibleBranches.stream()
                .map(b -> {
                    HoursAcc a = branchAccMap.getOrDefault(b.id(), new HoursAcc());
                    return new BranchWorkHoursDto(
                            b.id().toString(),
                            b.name(),
                            staffCountByBranch.getOrDefault(b.id(), 0L).intValue(),
                            a.workedMin,
                            a.regularMin,
                            a.otMin,
                            a.nightMin,
                            a.scheduledShifts,
                            a.completedShifts
                    );
                })
                .toList();

        List<DailyWorkHoursPointDto> series = dailyMap.entrySet().stream()
                .map(e -> new DailyWorkHoursPointDto(
                        e.getKey().toString(),
                        e.getValue().workedMin,
                        e.getValue().regularMin,
                        e.getValue().otMin,
                        e.getValue().nightMin,
                        e.getValue().completedShifts
                ))
                .toList();

        List<EmployeeWorkHoursRowDto> empDtos = activeUsers.stream()
                .map(u -> {
                    HoursAcc a = empAccMap.getOrDefault(u.id(), new HoursAcc());
                    return new EmployeeWorkHoursRowDto(
                            u.id().toString(),
                            u.employeeCode(),
                            u.fullName(),
                            u.displayNameWithTitle(),
                            u.defaultBranchId() != null ? u.defaultBranchId().toString() : null,
                            u.defaultBranchId() != null ? branchNames.getOrDefault(u.defaultBranchId(), "") : "",
                            u.role(),
                            u.employmentType(),
                            u.hourlyRate(),
                            a.workedMin,
                            a.regularMin,
                            a.otMin,
                            a.nightMin,
                            a.lateMin,
                            a.scheduledShifts,
                            a.completedShifts
                    );
                })
                .sorted(Comparator.comparingInt(EmployeeWorkHoursRowDto::workedMinutes).reversed()
                        .thenComparing(EmployeeWorkHoursRowDto::fullName))
                .toList();

        String scopeLabel = visibleBranches.size() == 1
                ? visibleBranches.get(0).name()
                : "Toàn bộ hệ thống (" + visibleBranches.size() + " chi nhánh)";

        return ResponseEntity.ok(ApiEnvelope.ok(new WorkHoursSummaryDto(
                start.toString(),
                end.toString(),
                scopeLabel,
                totalAcc.workedMin,
                totalAcc.regularMin,
                totalAcc.otMin,
                totalAcc.nightMin,
                totalAcc.lateMin,
                totalAcc.scheduledShifts,
                totalAcc.completedShifts,
                branchDtos,
                series,
                empDtos
        ), "live"));
    }

    @GetMapping("/employees/{employeeId}")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','ACCOUNTANT','MANAGER')")
    public ResponseEntity<ApiEnvelope<EmployeeWorkHoursDetailDto>> getEmployeeWorkHours(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID employeeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        UUID tenantId = principal.tenantId();
        UserIdentityDto employee = identityPort.findUserById(tenantId, employeeId)
                .orElseThrow(() -> AppException.notFound("USER_NOT_FOUND", "Không tìm thấy nhân sự."));

        if (!principal.isTenantWide()) {
            if (!"EMPLOYEE".equalsIgnoreCase(employee.role())) {
                throw AppException.forbidden(
                        "FORBIDDEN",
                        "Quản lý chi nhánh chỉ được xem giờ công của nhân viên thuộc chi nhánh phụ trách."
                );
            }
            if (employee.defaultBranchId() == null
                    || !identityPort.canAccessBranch(tenantId, principal.role(), principal.defaultBranchId(), employee.defaultBranchId())) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền xem giờ công của nhân sự ngoài chi nhánh phụ trách.");
            }
        }

        ZoneId zone = identityPort.findOrganizationZone(tenantId);
        LocalDate[] bounds = resolveBounds(from, to, zone);
        LocalDate start = bounds[0];
        LocalDate end = bounds[1];

        List<BranchSummaryDto> allBranches = identityPort.findBranchesByTenant(tenantId);
        Map<UUID, String> branchNames = allBranches.stream()
                .collect(Collectors.toMap(BranchSummaryDto::id, BranchSummaryDto::name, (a, b) -> a));

        Instant winStart = start.atStartOfDay(zone).toInstant();
        Instant winEnd = end.plusDays(1).atStartOfDay(zone).toInstant();

        List<RosterPairDto> empShifts = new ArrayList<>();
        Map<UUID, UUID> shiftToBranch = new HashMap<>();
        Set<UUID> shiftIds = new HashSet<>();
        for (BranchSummaryDto b : allBranches) {
            for (RosterPairDto s : shiftSchedulePort.findBranchShiftsInWindow(tenantId, b.id(), winStart, winEnd)) {
                if (s.cancelled() || !employeeId.equals(s.userId())) continue;
                if (s.startsAt().isBefore(winStart) || !s.startsAt().isBefore(winEnd)) continue;
                empShifts.add(s);
                shiftToBranch.put(s.shiftId(), b.id());
                shiftIds.add(s.shiftId());
            }
        }
        empShifts.sort(Comparator.comparing(RosterPairDto::startsAt).reversed());

        Map<UUID, AttendancePayrollPort.Session> sessionByShift = loadSessions(tenantId, shiftIds);

        Map<LocalDate, HoursAcc> dailyMap = new TreeMap<>();
        HoursAcc totalAcc = new HoursAcc();
        List<EmployeeWorkSessionDto> sessionDtos = new ArrayList<>();

        for (RosterPairDto shift : empShifts) {
            LocalDate workDate = shift.startsAt().atZone(zone).toLocalDate();
            if (workDate.isBefore(start) || workDate.isAfter(end)) continue;

            AttendancePayrollPort.Session sess = sessionByShift.get(shift.shiftId());
            ComputedShiftMetrics m = computeShiftMetrics(shift, sess, zone);

            totalAcc.add(m);
            dailyMap.computeIfAbsent(workDate, d -> new HoursAcc()).add(m);

            UUID bId = shiftToBranch.get(shift.shiftId());
            String bName = bId != null ? branchNames.getOrDefault(bId, "") : "";
            String schedRange = HH_MM.format(shift.startsAt().atZone(zone)) + " – " + HH_MM.format(shift.endsAt().atZone(zone));
            String actualRange = formatActualRange(sess, zone);
            String rawStatus = sess != null && sess.status() != null ? sess.status() : "SCHEDULED";

            sessionDtos.add(new EmployeeWorkSessionDto(
                    shift.shiftId().toString(),
                    workDate.toString(),
                    bName,
                    schedRange,
                    actualRange,
                    m.workedMin,
                    m.regularMin,
                    m.otMin,
                    m.nightMin,
                    m.lateMin,
                    rawStatus,
                    formatSessionStatusLabel(rawStatus)
            ));
        }

        List<DailyWorkHoursPointDto> series = dailyMap.entrySet().stream()
                .map(e -> new DailyWorkHoursPointDto(
                        e.getKey().toString(),
                        e.getValue().workedMin,
                        e.getValue().regularMin,
                        e.getValue().otMin,
                        e.getValue().nightMin,
                        e.getValue().completedShifts
                ))
                .toList();

        return ResponseEntity.ok(ApiEnvelope.ok(new EmployeeWorkHoursDetailDto(
                employee.id().toString(),
                employee.employeeCode(),
                employee.fullName(),
                employee.displayNameWithTitle(),
                employee.defaultBranchId() != null ? employee.defaultBranchId().toString() : null,
                employee.defaultBranchId() != null ? branchNames.getOrDefault(employee.defaultBranchId(), "") : "",
                employee.role(),
                employee.employmentType(),
                employee.hourlyRate(),
                start.toString(),
                end.toString(),
                totalAcc.workedMin,
                totalAcc.regularMin,
                totalAcc.otMin,
                totalAcc.nightMin,
                totalAcc.lateMin,
                totalAcc.scheduledShifts,
                totalAcc.completedShifts,
                series,
                sessionDtos
        ), "live"));
    }

    private LocalDate[] resolveBounds(LocalDate from, LocalDate to, ZoneId zone) {
        LocalDate today = LocalDate.now(clock.withZone(zone));
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusDays(29);
        if (start.isAfter(end)) {
            throw AppException.badRequest("INVALID_DATE_RANGE", "Từ ngày không được sau Đến ngày.");
        }
        if (ChronoUnit.DAYS.between(start, end) > MAX_RANGE_DAYS) {
            throw AppException.badRequest("INVALID_DATE_RANGE", "Khoảng thời gian tra cứu tối đa 366 ngày.");
        }
        return new LocalDate[]{start, end};
    }

    private List<BranchSummaryDto> resolveVisibleBranches(AuthenticatedPrincipal principal, UUID branchIdFilter) {
        if (branchIdFilter != null) {
            if (!identityPort.canAccessBranch(principal.tenantId(), principal.role(), principal.defaultBranchId(), branchIdFilter)) {
                throw AppException.forbidden("BRANCH_ACCESS_DENIED", "Bạn không có quyền xem giờ công chi nhánh này.");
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

    private Map<UUID, AttendancePayrollPort.Session> loadSessions(UUID tenantId, Set<UUID> shiftIds) {
        if (shiftIds.isEmpty()) return Map.of();
        AttendancePayrollPort port = attendancePayrollProvider.getIfAvailable();
        if (port == null) return Map.of();
        Map<UUID, AttendancePayrollPort.Session> map = port.sessions(tenantId, shiftIds);
        return map != null ? map : Map.of();
    }

    private ComputedShiftMetrics computeShiftMetrics(
            RosterPairDto shift,
            AttendancePayrollPort.Session sess,
            ZoneId zone
    ) {
        if (sess == null || sess.start() == null) {
            return new ComputedShiftMetrics(0, 0, 0, 0, 0, 1, 0);
        }
        int lateMin = Math.max(0, sess.lateMinutes());
        if (sess.end() == null || !sess.end().isAfter(sess.start())) {
            return new ComputedShiftMetrics(0, 0, 0, 0, lateMin, 1, 0);
        }

        long grossSec = Duration.between(sess.start(), sess.end()).getSeconds();
        long unpaidSec = 0L;
        if (sess.intervals() != null) {
            for (AttendancePayrollPort.Interval iv : sess.intervals()) {
                if (iv != null && iv.start() != null && iv.end() != null && iv.end().isAfter(iv.start())) {
                    unpaidSec += Duration.between(iv.start(), iv.end()).getSeconds();
                }
            }
        }
        long netSec = Math.max(0L, grossSec - unpaidSec);
        int workedMin = (int) (netSec / 60L);
        int scheduledMin = (int) Math.max(0L, Duration.between(shift.startsAt(), shift.endsAt()).toMinutes());
        int otMin = scheduledMin > 0 ? Math.max(0, workedMin - scheduledMin) : 0;
        int regularMin = Math.max(0, workedMin - otMin);
        int nightMin = computeNightMinutes(sess.start(), sess.end(), zone);
        int completed = "CHECKED_OUT".equalsIgnoreCase(sess.status()) ? 1 : 0;

        return new ComputedShiftMetrics(workedMin, regularMin, otMin, nightMin, lateMin, 1, completed);
    }

    private static int computeNightMinutes(Instant start, Instant end, ZoneId zone) {
        if (start == null || end == null || !end.isAfter(start)) return 0;
        long nightSec = 0L;
        LocalDate d = start.atZone(zone).toLocalDate().minusDays(1);
        LocalDate endDay = end.atZone(zone).toLocalDate().plusDays(1);
        while (!d.isAfter(endDay)) {
            Instant nStart = ZonedDateTime.of(d, LocalTime.of(22, 0), zone).toInstant();
            Instant nEnd = ZonedDateTime.of(d.plusDays(1), LocalTime.of(6, 0), zone).toInstant();
            Instant ovStart = start.isAfter(nStart) ? start : nStart;
            Instant ovEnd = end.isBefore(nEnd) ? end : nEnd;
            if (ovEnd.isAfter(ovStart)) {
                nightSec += Duration.between(ovStart, ovEnd).getSeconds();
            }
            d = d.plusDays(1);
        }
        return (int) (nightSec / 60L);
    }

    private static String formatActualRange(AttendancePayrollPort.Session sess, ZoneId zone) {
        if (sess == null || sess.start() == null) return "Chưa chấm công";
        String inStr = HH_MM.format(sess.start().atZone(zone));
        String outStr = sess.end() != null ? HH_MM.format(sess.end().atZone(zone)) : "--:--";
        return inStr + " – " + outStr;
    }

    private static String formatSessionStatusLabel(String status) {
        if (status == null) return "Chưa vào ca";
        return switch (status.toUpperCase()) {
            case "CHECKED_OUT" -> "Đã hoàn tất";
            case "PRESENT" -> "Đang trong ca";
            case "ON_BREAK" -> "Đang nghỉ giữa ca";
            case "TEMPORARILY_AWAY" -> "Ra ngoài tạm";
            case "PENDING_CORRECTION" -> "Chờ giải trình";
            case "OUT_OF_BOUNDS" -> "Cảnh báo vị trí";
            default -> "Chưa chấm công";
        };
    }

    private record ComputedShiftMetrics(
            int workedMin, int regularMin, int otMin, int nightMin, int lateMin, int scheduledShifts, int completedShifts
    ) {}

    private static final class HoursAcc {
        int workedMin;
        int regularMin;
        int otMin;
        int nightMin;
        int lateMin;
        int scheduledShifts;
        int completedShifts;

        void add(ComputedShiftMetrics m) {
            this.workedMin += m.workedMin;
            this.regularMin += m.regularMin;
            this.otMin += m.otMin;
            this.nightMin += m.nightMin;
            this.lateMin += m.lateMin;
            this.scheduledShifts += m.scheduledShifts;
            this.completedShifts += m.completedShifts;
        }
    }
}
