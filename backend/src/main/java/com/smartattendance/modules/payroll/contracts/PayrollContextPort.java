package com.smartattendance.modules.payroll.contracts;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/**
 * M2 supplies a complete, versioned and deterministically ordered snapshot in the caller's transaction.
 * Include swapped shifts and all workplaces, even for a branch filter. Reconcile monthly reports
 * with whole agreed weekly cycles. Lock source revisions when locking=true. Never use remote IO here.
 */
public interface PayrollContextPort {
    Snapshot load(PayrollAccess.Actor actor, LocalDate start, LocalDate end, UUID branch, boolean locking);
    /** Current local month, only this employee, including cycles that intersect the month. */
    Snapshot personal(PayrollAccess.Actor actor, Instant now);
    Set<UUID> branchesForAssignments(UUID tenant, Set<UUID> users, LocalDate from, LocalDate to);
    void audit(UUID tenant, UUID actor, String action, UUID resource, Instant at, String result, String context);
    void enqueue(UUID tenant, UUID user, UUID payslip);

    record Snapshot(String revision, ZoneId zone, boolean complete, List<Cycle> cycles) {
        public Snapshot { if (cycles!=null) cycles=List.copyOf(cycles); }
        @Override public List<Cycle> cycles() { return cycles == null ? null : List.copyOf(cycles); }
        @Override public String toString() { return "Snapshot[redacted]"; }
    }
    record Cycle(UUID user, UUID managingBranch, LocalDate from, LocalDate to, LocalDate due,
                 String employmentType, List<Shift> shifts, List<Adjustment> adjustments, List<String> blockers) {
        public Cycle {
            shifts=List.copyOf(shifts);
            if (adjustments!=null) adjustments=List.copyOf(adjustments);
            blockers=List.copyOf(blockers);
        }
        @Override public List<Adjustment> adjustments() {
            return adjustments == null ? null : List.copyOf(adjustments);
        }
    }
    /** Each shift is one scheduled segment. group identifies the whole flat-rate shift.
     * Include every segment of a group intersecting the cycle, also across a week boundary.
     * Standard denominators cover the entire position month and entire group across periods.
     * Supply verified OT, paid leave, unpaid exceptions, grace credits and FLEXTIME decisions.
     * Missing marks may be excused only by confirmed absence or full leave. */
    record Shift(UUID id, UUID group, UUID branch, Instant start, Instant end, long monthSeconds,
                 long groupSeconds, long segmentSeconds, boolean excused, boolean unpaidBreaks,
                 boolean flexible, boolean confirmedShortfall, BigDecimal premiumHourlyRate,
                 List<Window> windows, List<DayRate> days, List<String> blockers) {
        public Shift {
            windows=List.copyOf(windows);
            days=List.copyOf(days);
            blockers=List.copyOf(blockers);
        }
    }
    enum Kind { PAID_LEAVE, CREDIT, UNPAID, OT }
    record Window(Instant start, Instant end, Kind kind) {}
    record DayRate(LocalDate date, String dayType, boolean previousDaytimeOvertime,
                   int nightPercent, int overtimePercent, int nightOvertimePercent) {}
    /** Empty list explicitly confirms no deductions/additions. Null means unconfirmed. */
    record Adjustment(String source, String label, BigDecimal amount, boolean deduction) {
        @Override public String toString() { return "Adjustment[redacted]"; }
    }
}
