package com.smartattendance.modules.requests_approvals.contracts;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Public contract exposed by requests_approvals to payroll and M2-M3 integration adapters.
 */
public interface RequestApprovalPort {

    List<ApprovedRequestContractDto> findApprovedRequests(UUID tenantId, Instant from, Instant to);

    boolean hasApprovedLeaveForShift(UUID tenantId, UUID userId, UUID shiftId, Instant shiftStart, Instant shiftEnd);

    boolean hasApprovedCorrectionForShift(UUID tenantId, UUID userId, UUID shiftId, UUID sessionId);

    /**
     * Idempotently enqueues a system/M3-originated request in the caller's transaction
     * (e.g., CORRECTION, LATE_CHECKOUT_REVIEW, LOCKED_PERIOD_ADJUSTMENT).
     * Returns true if newly enqueued, false if deduplicated by dedupeKey.
     */
    boolean enqueueSystemRequest(
            UUID tenantId,
            UUID userId,
            String requestType,
            UUID externalRefId,
            String dedupeKey,
            Map<String, Object> payload
    );

    boolean ownsEvidence(UUID tenantId, UUID userId, UUID evidenceId);

    boolean ownsPhoto(UUID tenantId, UUID userId, UUID evidenceId);
}
