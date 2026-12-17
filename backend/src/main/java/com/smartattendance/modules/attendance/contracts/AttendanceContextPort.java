package com.smartattendance.modules.attendance.contracts;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Scheduling, branch and financial context supplied through module contracts. */
public interface AttendanceContextPort {
    Optional<Shift> assignedShift(UUID tenant, UUID user, UUID workShiftId);
    Optional<Branch> branch(UUID tenant, UUID branchId);

    /** Serialize this decision with correction approval and payroll locking in the caller's transaction. */
    boolean checkoutRequiresReview(UUID tenant, UUID user, UUID workShiftId, UUID sessionId);

    /** Add a review to the approver queue in the same transaction as the accepted event. */
    void enqueueLateCheckoutReview(UUID tenant, UUID user, UUID branch, UUID session, UUID event, Instant capturedAt);

    List<UUID> tenantsForAutoClose();
    void enqueueMissingCheckout(UUID tenant, UUID user, UUID branch, UUID shift, UUID session);
    /** Revalidate roster, leave and swap under the approval owner's transaction lock. */
    boolean eligibleForAbsence(UUID tenant, UUID user, UUID shift);
    /** Only the authenticated employee's relevant roster rows, grouped by their assigned branch. */
    java.util.Map<UUID,List<AttendanceQueryPort.RosterPair>> employeePresenceRoster(UUID tenant, UUID user, Instant asOf);
    /** Enqueue within the event transaction. Notify the employee at both stages and the manager on confirmation. */
    void enqueueGeofenceNotice(UUID tenant, UUID user, UUID branch, UUID shift, UUID alertId,
                               Instant capturedAt, boolean confirmed);
    UUID systemActor(UUID tenant);

    record Shift(UUID id, UUID branchId, Instant startsAt, Instant endsAt, String breakPolicy,
                 Instant fixedBreakStartsAt, Instant fixedBreakEndsAt, boolean heartbeatEnabled, boolean cancelled,
                 Policy policy) {
        public Shift(UUID id, UUID branchId, Instant startsAt, Instant endsAt, String breakPolicy,
                     Instant fixedBreakStartsAt, Instant fixedBreakEndsAt, boolean heartbeatEnabled, boolean cancelled) {
            this(id, branchId, startsAt, endsAt, breakPolicy, fixedBreakStartsAt, fixedBreakEndsAt,
                    heartbeatEnabled, cancelled, new Policy(3, null, null, null, null, null));
        }
    }

    record Policy(int heartbeatIntervalMinutes, Integer lateGraceMinutes, Integer earlyLeaveGraceMinutes,
                  Integer maxBreakMinutes, Integer maxTempOutMinutes, Integer requiredWorkMinutes) {}

    record Branch(double latitude, double longitude, int radiusMeters, Set<String> activeBssids,
                  Integer maxTempOutCount, Integer maxTempOutMinutes) {
        public Branch { activeBssids=Set.copyOf(activeBssids); }

        public Branch(double latitude, double longitude, int radiusMeters, Set<String> activeBssids) {
            this(latitude, longitude, radiusMeters, activeBssids, null, null);
        }
    }
}
