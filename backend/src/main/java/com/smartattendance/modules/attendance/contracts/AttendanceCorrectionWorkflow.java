package com.smartattendance.modules.attendance.contracts;

import java.time.Instant;
import java.util.UUID;

/** Integration with the device, approval and approved time adjustment owners. */
public interface AttendanceCorrectionWorkflow {
    boolean previousDeviceWasReplaced(UUID tenant, UUID user, UUID currentDevice);
    boolean ownsEvidence(UUID tenant, UUID user, UUID evidenceId);

    /** Enqueue using the correction id as the external reference in the caller's transaction. */
    void enqueue(Adjustment adjustment);
    boolean mayDecide(UUID tenant, UUID approver, UUID branch);

    /** Apply only after approval, atomically with the correction decision and audit. */
    void applyApprovedAdjustment(Adjustment adjustment);

    record Adjustment(UUID tenant, UUID user, UUID correction, UUID shift, UUID session, UUID branch,
                      Instant requestedCheckIn, Instant requestedCheckOut) {}
}
