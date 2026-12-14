package com.smartattendance.modules.scheduling.internal.domain;

import com.smartattendance.modules.scheduling.internal.domain.SchedulingModels.WorkShift;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;

/**
 * Pure domain policies for shift scheduling:
 * - Overlap prevention (BR-007)
 * - Clopening Guard (FR-003): prevents assigning an opening shift with < 8h rest right after an overnight/late closing shift
 *   while preserving valid same-day split shifts (e.g., 07:00-11:00 and 18:00-22:00).
 * - Fixed break window Instant resolution (including midnight-crossing shifts).
 */
public final class ShiftOverlapPolicy {

    public static final long CLOPENING_MIN_REST_HOURS = 8L;
    public static final int DEFAULT_MIN_REST_MINUTES = 480;
    private static final Set<String> BREAK_POLICIES = Set.of("NONE", "FIXED_WINDOW", "FLEXIBLE_DURATION");
    private static final Set<String> SHIFT_PATTERNS = Set.of(
            "FIXED", "ROTATING", "SPLIT_SHIFT", "MINI_SHIFT", "OPEN_SHIFT", "FLEXTIME"
    );
    private static final Set<String> NON_ACTIVE_STATUSES = Set.of("CANCELLED");

    private ShiftOverlapPolicy() {}

    public record FixedBreakWindow(Instant startsAt, Instant endsAt) {}

    public static boolean isValidBreakPolicy(String raw) {
        return raw != null && BREAK_POLICIES.contains(raw.trim().toUpperCase(Locale.ROOT));
    }

    public static String normalizeShiftPattern(String raw) {
        if (raw == null || raw.isBlank()) return "FIXED";
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return SHIFT_PATTERNS.contains(up) ? up : null;
    }

    public static boolean intervalsOverlap(Instant startA, Instant endA, Instant startB, Instant endB) {
        return startA.isBefore(endB) && startB.isBefore(endA);
    }

    public static boolean hasOverlap(Instant candidateStart, Instant candidateEnd, Collection<WorkShift> existing) {
        for (WorkShift shift : existing) {
            if (isCancelled(shift)) continue;
            if (intervalsOverlap(candidateStart, candidateEnd, shift.scheduledStartAt(), shift.scheduledEndAt())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Clopening Guard (FR-003):
     * Rejects consecutive shifts with < 8h rest when the earlier shift crosses midnight or ends in early-morning
     * / late-closing hours (22:00..06:30 local time), while permitting same-day split shifts (e.g. 07:00-11:00 & 18:00-22:00).
     */
    public static boolean violatesClopeningGuard(
            Instant candidateStart,
            Instant candidateEnd,
            Collection<WorkShift> existing,
            ZoneId zone
    ) {
        return violatesClopeningGuard(candidateStart, candidateEnd, existing, zone, DEFAULT_MIN_REST_MINUTES);
    }

    public static boolean violatesClopeningGuard(
            Instant candidateStart,
            Instant candidateEnd,
            Collection<WorkShift> existing,
            ZoneId zone,
            int minRestMinutes
    ) {
        int thresholdMinutes = Math.max(0, minRestMinutes);
        for (WorkShift shift : existing) {
            if (isCancelled(shift)) continue;
            if (intervalsOverlap(candidateStart, candidateEnd, shift.scheduledStartAt(), shift.scheduledEndAt())) {
                continue;
            }
            Instant earlierStart;
            Instant earlierEnd;
            Instant laterStart;
            if (!shift.scheduledEndAt().isAfter(candidateStart)) {
                earlierStart = shift.scheduledStartAt();
                earlierEnd = shift.scheduledEndAt();
                laterStart = candidateStart;
            } else {
                earlierStart = candidateStart;
                earlierEnd = candidateEnd;
                laterStart = shift.scheduledStartAt();
            }

            long gapMinutes = Duration.between(earlierEnd, laterStart).toMinutes();
            if (gapMinutes >= thresholdMinutes) {
                continue;
            }

            ZonedDateTime startLocal = earlierStart.atZone(zone);
            ZonedDateTime endLocal = earlierEnd.atZone(zone);
            boolean crossesMidnight = !endLocal.toLocalDate().equals(startLocal.toLocalDate());
            LocalTime endClock = endLocal.toLocalTime();
            boolean lateClosingOrNight = crossesMidnight
                    || !endClock.isBefore(LocalTime.of(22, 0))
                    || endClock.isBefore(LocalTime.of(6, 30));

            if (lateClosingOrNight) {
                return true;
            }
        }
        return false;
    }

    public static FixedBreakWindow resolveFixedBreak(
            Instant shiftStart,
            Instant shiftEnd,
            LocalTime breakStart,
            LocalTime breakEnd,
            ZoneId zone
    ) {
        if (breakStart == null || breakEnd == null) {
            return null;
        }
        ZonedDateTime startZdt = shiftStart.atZone(zone);
        LocalDate startDate = startZdt.toLocalDate();

        ZonedDateTime bStart = ZonedDateTime.of(startDate, breakStart, zone);
        if (bStart.toInstant().isBefore(shiftStart)) {
            bStart = bStart.plusDays(1);
        }
        ZonedDateTime bEnd = ZonedDateTime.of(bStart.toLocalDate(), breakEnd, zone);
        if (!bEnd.isAfter(bStart)) {
            bEnd = bEnd.plusDays(1);
        }
        if (bEnd.toInstant().isAfter(shiftEnd)) {
            return null;
        }
        return new FixedBreakWindow(bStart.toInstant(), bEnd.toInstant());
    }

    private static boolean isCancelled(WorkShift shift) {
        return shift.status() != null && NON_ACTIVE_STATUSES.contains(shift.status().toUpperCase(Locale.ROOT));
    }
}
