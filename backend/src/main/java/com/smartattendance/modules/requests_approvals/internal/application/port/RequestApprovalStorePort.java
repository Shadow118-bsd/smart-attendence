package com.smartattendance.modules.requests_approvals.internal.application.port;

import com.smartattendance.modules.requests_approvals.internal.domain.HrRequestModels.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RequestApprovalStorePort {

    HrRequest saveRequest(HrRequest request);
    Optional<HrRequest> findRequestById(UUID tenantId, UUID requestId);
    boolean existsByDedupeKey(UUID tenantId, String dedupeKey);
    List<HrRequest> findRequestsByUser(UUID tenantId, UUID userId);
    List<HrRequest> findPendingRequestsByTenant(UUID tenantId);
    List<HrRequest> findApprovedRequestsInRange(UUID tenantId, Instant from, Instant to);
    List<HrRequest> findApprovedByUserAndType(UUID tenantId, UUID userId, String requestType);
    List<HrRequest> findApprovedByTypes(UUID tenantId, java.util.Collection<String> requestTypes);
    HrRequest updateRequestStatusWithVersion(UUID tenantId, UUID requestId, String nextStatus, long expectedVersion);
    HrRequest updateRequestPayload(UUID tenantId, UUID requestId, java.util.Map<String, Object> nextPayload);

    ApprovalLog saveApprovalLog(ApprovalLog log);
    List<ApprovalLog> findApprovalLogsByRequestIds(UUID tenantId, java.util.Collection<UUID> requestIds);

    EvidenceAttachment saveEvidence(EvidenceAttachment attachment);
    Optional<EvidenceAttachment> findEvidenceByOwner(UUID tenantId, UUID userId, UUID evidenceId);
}
