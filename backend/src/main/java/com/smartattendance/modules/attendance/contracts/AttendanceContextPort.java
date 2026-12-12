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
    UUID systemActor(UUID tenant);

    record Shift(UUID id, UUID branchId, Instant startsAt, Instant endsAt, String breakPolicy,
                 Instant fixedBreakStartsAt, Instant fixedBreakEndsAt, boolean heartbeatEnabled, boolean cancelled) {}

    record Branch(double latitude, double longitude, int radiusMeters, Set<String> activeBssids) {}
}
