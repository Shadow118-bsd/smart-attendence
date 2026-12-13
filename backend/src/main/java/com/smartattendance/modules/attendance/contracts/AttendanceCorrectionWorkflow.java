package com.smartattendance.modules.attendance.contracts;

import java.time.Instant;
import java.util.UUID;

/** Integration with the device, approval and approved time adjustment owners. */
public interface AttendanceCorrectionWorkflow {
    boolean previousDeviceWasReplaced(UUID tenant, UUID user, UUID currentDevice);
    boolean ownsEvidence(UUID tenant, UUID user, UUID evidenceId);
    /** Both ownership in this tenant and verified photo type are required for the primary photo. */
    boolean ownsPhoto(UUID tenant, UUID user, UUID evidenceId);

    /** First appearance of the correction notice in the app, supplied by its owner.
     * Empty when no notice has appeared. Reopening the app preserves the original instant. */
    java.util.Optional<Instant> firstCorrectionNoticeVisibleAt(UUID tenant, UUID user, UUID shift);

    /** Enqueue using the correction id as the external reference in the caller's transaction. */
    void enqueue(Adjustment adjustment);
    boolean mayDecide(UUID tenant, UUID approver, UUID branch);

    /** Serialize with payroll closing. Return true after routing a locked-period adjustment exactly once. */
    boolean forwardIfPeriodLocked(Adjustment adjustment);
    /** Under the period lock, enqueue a locked-period adjustment once by decisionId. */
    boolean forwardIntervalIfPeriodLocked(UUID tenant, UUID user, UUID shift, UUID session, UUID decisionId,
                                          UUID alert, UUID approver, Instant start, Instant end);

    record Adjustment(UUID tenant, UUID user, UUID correction, UUID shift, UUID session, UUID branch,
                      Instant requestedCheckIn, Instant requestedCheckOut) {}
}
