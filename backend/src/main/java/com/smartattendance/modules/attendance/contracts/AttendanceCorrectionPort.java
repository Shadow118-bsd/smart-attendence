package com.smartattendance.modules.attendance.contracts;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The approval workflow calls this in its decision transaction. */
public interface AttendanceCorrectionPort {
    void decide(UUID tenant, UUID correction, UUID approver, long expectedVersion, boolean approved);
    void decide(UUID tenant, UUID correction, UUID approver, long expectedVersion, boolean approved, String reason);
    void requestSupplement(UUID tenant, UUID correction, UUID approver, long expectedVersion);
    void confirmAbsence(UUID tenant, UUID user, UUID shift, UUID approver, UUID decision);
    Review review(UUID tenant, UUID correction, UUID approver);
    /** M2 supplies its canonical first appearance timestamp, including on retry. */
    void noticeVisible(UUID tenant, UUID user, UUID shift, Instant visibleAt);
    record Review(UUID id, UUID shift, String status, long version, boolean supplementRequested,
                  Instant recordedCheckIn, Instant recordedCheckOut, Instant proposedCheckIn, Instant proposedCheckOut,
                  String reason, String lateSubmissionReason, List<UUID> evidenceIds, Instant notificationVisibleAt,
                  Instant submittedAt, String decisionReason) {
        public Review { evidenceIds=List.copyOf(evidenceIds); }
    }
    /** Called in the approval owner's version-checked transaction. */
    void applyVerifiedInterval(UUID tenant, UUID decision, UUID alert, UUID approver,
                               Instant start, Instant end);
}
