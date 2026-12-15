package com.smartattendance.integration;

import com.smartattendance.modules.audit_notifications.contracts.AuditNotificationPort;
import com.smartattendance.modules.identity_tenant.contracts.TenantIdentityPort;
import com.smartattendance.modules.identity_tenant.contracts.UserIdentityDto;
import com.smartattendance.modules.payroll.contracts.PayrollAccess;
import com.smartattendance.modules.payroll.contracts.PayrollContextPort;
import com.smartattendance.modules.requests_approvals.contracts.ApprovedRequestContractDto;
import com.smartattendance.modules.requests_approvals.contracts.RequestApprovalPort;
import com.smartattendance.modules.scheduling.contracts.PayrollShiftDto;
import com.smartattendance.modules.scheduling.contracts.ShiftSchedulePort;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Composition-root adapter bridging M3 PayrollContextPort to M2 identity_tenant,
 * scheduling, requests_approvals, and audit_notifications contracts.
 */
class M2PayrollContextAdapter implements PayrollContextPort {

    private static final BigDecimal DEFAULT_PREMIUM_HOURLY_RATE = BigDecimal.valueOf(50_000);
    private static final long DEFAULT_MONTHLY_STANDARD_SECONDS = 22L * 8L * 3600L;

    private final TenantIdentityPort identityPort;
    private final ShiftSchedulePort shiftSchedulePort;
    private final RequestApprovalPort requestApprovalPort;
    private final AuditNotificationPort auditNotification;

    M2PayrollContextAdapter(
            TenantIdentityPort identityPort,
            ShiftSchedulePort shiftSchedulePort,
            RequestApprovalPort requestApprovalPort,
            AuditNotificationPort auditNotification
    ) {
        this.identityPort = identityPort;
        this.shiftSchedulePort = shiftSchedulePort;
        this.requestApprovalPort = requestApprovalPort;
        this.auditNotification = auditNotification;
    }

    @Override
    public Snapshot load(PayrollAccess.Actor actor, LocalDate start, LocalDate end, UUID branch, boolean locking) {
        ZoneId zone = identityPort.findOrganizationZone(actor.tenant());
        boolean monthlyRun = start.getDayOfMonth() == 1 && YearMonth.from(start).atEndOfMonth().equals(end);

        List<UserIdentityDto> users = identityPort.findActiveUsersByTenant(actor.tenant()).stream()
                .filter(u -> u.defaultBranchId() != null && actor.branches().contains(u.defaultBranchId()))
                .sorted(Comparator.comparing(UserIdentityDto::id))
                .toList();

        return buildSnapshot(actor.tenant(), zone, users, start, end, branch, monthlyRun);
    }

    @Override
    public Snapshot personal(PayrollAccess.Actor actor, Instant now) {
        ZoneId zone = identityPort.findOrganizationZone(actor.tenant());
        YearMonth month = YearMonth.from(now.atZone(zone));
        LocalDate start = month.atDay(1);
        LocalDate end = month.atEndOfMonth();

        UserIdentityDto self = identityPort.findUserById(actor.tenant(), actor.user())
                .filter(UserIdentityDto::active)
                .orElseThrow(() -> new SecurityException("Inactive user"));

        return buildSnapshot(actor.tenant(), zone, List.of(self), start, end, null, true);
    }

    @Override
    public Set<UUID> branchesForAssignments(UUID tenant, Set<UUID> users, LocalDate from, LocalDate to) {
        if (users == null || users.isEmpty()) return Set.of();
        ZoneId zone = identityPort.findOrganizationZone(tenant);
        Instant winStart = from.minusDays(1).atStartOfDay(zone).toInstant();
        Instant winEnd = to.plusDays(2).atStartOfDay(zone).toInstant();

        Map<UUID, UserIdentityDto> found = identityPort.findUsersByIds(tenant, users);
        if (found.size() != users.size()) {
            throw new SecurityException("Cross-tenant or unknown employee in payroll policy");
        }
        Set<UUID> branches = new TreeSet<>();
        for (UUID userId : new TreeSet<>(users)) {
            UserIdentityDto u = found.get(userId);
            if (u.defaultBranchId() != null) {
                branches.add(u.defaultBranchId());
            }
            for (PayrollShiftDto s : shiftSchedulePort.findEmployeePayrollShifts(tenant, userId, winStart, winEnd)) {
                if (!s.cancelled() && s.branchId() != null) {
                    branches.add(s.branchId());
                }
            }
        }
        return branches;
    }

    @Override
    public void audit(UUID tenant, UUID actor, String action, UUID resource, Instant at, String result, String context) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        if (context != null && !context.isBlank()) {
            ctx.put("detail", context);
        }
        auditNotification.recordAudit(tenant, actor, action, "PAYROLL", String.valueOf(resource), result, ctx);
    }

    @Override
    public void enqueue(UUID tenant, UUID user, UUID payslip) {
        auditNotification.sendDeduplicatedNotification(
                tenant,
                user,
                "PAYSLIP_PUBLISHED",
                "Phiếu lương mới đã được chốt",
                "Bảng công và phiếu lương kỳ mới của bạn đã được xác nhận. Mở mục Bảng công & Lương để xem chi tiết.",
                payslip.toString(),
                "PAYSLIP:" + payslip
        );
    }

    private Snapshot buildSnapshot(
            UUID tenantId,
            ZoneId zone,
            List<UserIdentityDto> users,
            LocalDate periodStart,
            LocalDate periodEnd,
            UUID branchFilter,
            boolean monthlyRun
    ) {
        // Compute widest query range (including full Monday-Sunday weeks intersecting the period)
        LocalDate queryStart = periodStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusDays(1);
        LocalDate queryEnd = periodEnd.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).plusDays(2);
        Instant rangeStart = queryStart.atStartOfDay(zone).toInstant();
        Instant rangeEnd = queryEnd.atStartOfDay(zone).toInstant();

        List<ApprovedRequestContractDto> approvedRequests = requestApprovalPort.findApprovedRequests(
                tenantId, rangeStart, rangeEnd
        );
        Map<UUID, List<ApprovedRequestContractDto>> approvedByUser = new LinkedHashMap<>();
        for (ApprovedRequestContractDto req : approvedRequests) {
            approvedByUser.computeIfAbsent(req.userId(), k -> new ArrayList<>()).add(req);
        }

        List<Cycle> cycles = new ArrayList<>();
        StringBuilder revBuilder = new StringBuilder();
        revBuilder.append(tenantId).append('|').append(zone.getId()).append('|')
                .append(periodStart).append('|').append(periodEnd).append('|')
                .append(branchFilter != null ? branchFilter : "").append(';');

        for (UserIdentityDto user : users) {
            String empType = normalizeEmploymentType(user.employmentType());
            boolean isMonthlyEmp = "MONTHLY_FIXED".equals(empType);
            if (!monthlyRun && isMonthlyEmp) {
                continue;
            }

            List<PayrollShiftDto> allUserShifts = shiftSchedulePort
                    .findEmployeePayrollShifts(tenantId, user.id(), rangeStart, rangeEnd).stream()
                    .filter(s -> !s.cancelled())
                    .sorted(Comparator.comparing(PayrollShiftDto::startsAt).thenComparing(PayrollShiftDto::id))
                    .toList();

            if (branchFilter != null) {
                boolean matchesBranch = Objects.equals(branchFilter, user.defaultBranchId())
                        || allUserShifts.stream().anyMatch(s -> Objects.equals(branchFilter, s.branchId()));
                if (!matchesBranch) {
                    continue;
                }
            }

            List<ApprovedRequestContractDto> userRequests = approvedByUser.getOrDefault(user.id(), List.of());
            List<LocalDate[]> windows = isMonthlyEmp
                    ? List.<LocalDate[]>of(new LocalDate[]{periodStart, periodEnd})
                    : weeklyCyclesIntersecting(periodStart, periodEnd);

            for (LocalDate[] bounds : windows) {
                LocalDate cycleFrom = bounds[0];
                LocalDate cycleTo = bounds[1];
                Instant cycleStartInst = cycleFrom.atStartOfDay(zone).toInstant();
                Instant cycleEndInst = cycleTo.plusDays(1).atStartOfDay(zone).toInstant();

                List<PayrollShiftDto> cycleShiftsRaw = allUserShifts.stream()
                        .filter(s -> s.endsAt().isAfter(cycleStartInst) && s.startsAt().isBefore(cycleEndInst))
                        .toList();

                if (cycleShiftsRaw.isEmpty()) {
                    continue;
                }

                long monthSeconds = computeMonthStandardSeconds(allUserShifts, cycleFrom, zone);
                List<Shift> mappedShifts = new ArrayList<>(cycleShiftsRaw.size());
                for (PayrollShiftDto raw : cycleShiftsRaw) {
                    mappedShifts.add(toPayrollShift(raw, monthSeconds, zone, userRequests));
                    revBuilder.append(user.id()).append(':').append(raw.id()).append('@').append(raw.version()).append(',');
                }

                for (ApprovedRequestContractDto req : userRequests) {
                    revBuilder.append('R').append(req.id()).append(',');
                }

                cycles.add(new Cycle(
                        user.id(),
                        user.defaultBranchId(),
                        cycleFrom,
                        cycleTo,
                        cycleTo,
                        empType,
                        mappedShifts,
                        List.of(),
                        List.of()
                ));
            }
        }

        String revision = sha256Hex(revBuilder.toString());
        return new Snapshot(revision, zone, true, cycles);
    }

    private Shift toPayrollShift(
            PayrollShiftDto raw,
            long monthSeconds,
            ZoneId zone,
            List<ApprovedRequestContractDto> userRequests
    ) {
        long rawDurationSeconds = Math.max(0L, Duration.between(raw.startsAt(), raw.endsAt()).getSeconds());
        boolean unpaidBreaks = raw.breakPolicy() != null && !"NONE".equalsIgnoreCase(raw.breakPolicy());
        long breakSeconds = 0L;
        List<Window> windows = new ArrayList<>();

        if ("FIXED_WINDOW".equalsIgnoreCase(raw.breakPolicy())
                && raw.fixedBreakStartsAt() != null
                && raw.fixedBreakEndsAt() != null
                && raw.fixedBreakEndsAt().isAfter(raw.fixedBreakStartsAt())) {
            Instant bStart = raw.fixedBreakStartsAt().isBefore(raw.startsAt()) ? raw.startsAt() : raw.fixedBreakStartsAt();
            Instant bEnd = raw.fixedBreakEndsAt().isAfter(raw.endsAt()) ? raw.endsAt() : raw.fixedBreakEndsAt();
            if (bEnd.isAfter(bStart)) {
                breakSeconds = Duration.between(bStart, bEnd).getSeconds();
                windows.add(new Window(bStart, bEnd, Kind.UNPAID));
            }
        }

        long segmentSeconds = raw.requiredWorkMinutes() != null && raw.requiredWorkMinutes() > 0
                ? raw.requiredWorkMinutes() * 60L
                : Math.max(60L, rawDurationSeconds - breakSeconds);

        boolean fullLeave = false;
        for (ApprovedRequestContractDto req : userRequests) {
            Instant reqStart = parseInstant(req.payload().get("startAt"));
            Instant reqEnd = parseInstant(req.payload().get("endAt"));
            if (reqStart == null || reqEnd == null || !reqEnd.isAfter(reqStart)) continue;
            if (!reqEnd.isAfter(raw.startsAt()) || !reqStart.isBefore(raw.endsAt())) continue;

            if ("LEAVE".equalsIgnoreCase(req.requestType())) {
                Instant overlapStart = reqStart.isAfter(raw.startsAt()) ? reqStart : raw.startsAt();
                Instant overlapEnd = reqEnd.isBefore(raw.endsAt()) ? reqEnd : raw.endsAt();
                if (overlapEnd.isAfter(overlapStart)) {
                    windows.add(new Window(overlapStart, overlapEnd, Kind.PAID_LEAVE));
                    if (!reqStart.isAfter(raw.startsAt()) && !reqEnd.isBefore(raw.endsAt())) {
                        fullLeave = true;
                    }
                }
            } else if ("OVERTIME".equalsIgnoreCase(req.requestType())) {
                windows.add(new Window(reqStart, reqEnd, Kind.OT));
            }
        }

        List<DayRate> dayRates = buildDayRates(raw.startsAt(), raw.endsAt(), zone);
        boolean flexible = "FLEXTIME".equalsIgnoreCase(raw.shiftPattern());

        return new Shift(
                raw.id(),
                raw.id(),
                raw.branchId(),
                raw.startsAt(),
                raw.endsAt(),
                monthSeconds > 0 ? monthSeconds : segmentSeconds,
                segmentSeconds,
                segmentSeconds,
                fullLeave,
                unpaidBreaks,
                flexible,
                false,
                DEFAULT_PREMIUM_HOURLY_RATE,
                windows,
                dayRates,
                List.of()
        );
    }

    private long computeMonthStandardSeconds(List<PayrollShiftDto> shifts, LocalDate referenceDate, ZoneId zone) {
        YearMonth ym = YearMonth.from(referenceDate);
        Instant monthStart = ym.atDay(1).atStartOfDay(zone).toInstant();
        Instant monthEnd = ym.atEndOfMonth().plusDays(1).atStartOfDay(zone).toInstant();
        long sum = 0L;
        for (PayrollShiftDto s : shifts) {
            if (!s.endsAt().isAfter(monthStart) || !s.startsAt().isBefore(monthEnd)) continue;
            long dur = Math.max(0L, Duration.between(s.startsAt(), s.endsAt()).getSeconds());
            if ("FIXED_WINDOW".equalsIgnoreCase(s.breakPolicy())
                    && s.fixedBreakStartsAt() != null
                    && s.fixedBreakEndsAt() != null
                    && s.fixedBreakEndsAt().isAfter(s.fixedBreakStartsAt())) {
                dur = Math.max(0L, dur - Duration.between(s.fixedBreakStartsAt(), s.fixedBreakEndsAt()).getSeconds());
            }
            long seg = s.requiredWorkMinutes() != null && s.requiredWorkMinutes() > 0
                    ? s.requiredWorkMinutes() * 60L
                    : dur;
            sum += seg;
        }
        return sum > 0 ? sum : DEFAULT_MONTHLY_STANDARD_SECONDS;
    }

    private static List<LocalDate[]> weeklyCyclesIntersecting(LocalDate start, LocalDate end) {
        List<LocalDate[]> result = new ArrayList<>();
        LocalDate monday = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        while (!monday.isAfter(end)) {
            LocalDate sunday = monday.plusDays(6);
            result.add(new LocalDate[]{monday, sunday});
            monday = monday.plusWeeks(1);
        }
        return result;
    }

    private static List<DayRate> buildDayRates(Instant start, Instant end, ZoneId zone) {
        LocalDate first = start.atZone(zone).toLocalDate();
        LocalDate last = end.minusMillis(1).atZone(zone).toLocalDate();
        if (last.isBefore(first)) last = first;
        Set<LocalDate> dates = new LinkedHashSet<>();
        LocalDate cursor = first;
        while (!cursor.isAfter(last)) {
            dates.add(cursor);
            cursor = cursor.plusDays(1);
        }
        List<DayRate> rates = new ArrayList<>(dates.size());
        for (LocalDate d : dates) {
            boolean sunday = d.getDayOfWeek() == DayOfWeek.SUNDAY;
            rates.add(new DayRate(
                    d,
                    sunday ? "WEEKLY_REST" : "NORMAL",
                    false,
                    30,
                    sunday ? 200 : 150,
                    sunday ? 270 : 210
            ));
        }
        return rates;
    }

    private static String normalizeEmploymentType(String raw) {
        return "HOURLY_SHIFT".equalsIgnoreCase(raw) ? "HOURLY_SHIFT" : "MONTHLY_FIXED";
    }

    private static Instant parseInstant(Object value) {
        if (value == null) return null;
        try {
            return Instant.parse(String.valueOf(value).trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
