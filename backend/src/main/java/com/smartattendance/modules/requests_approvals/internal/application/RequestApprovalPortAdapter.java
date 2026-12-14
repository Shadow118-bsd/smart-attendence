package com.smartattendance.modules.requests_approvals.internal.application;

import com.smartattendance.modules.requests_approvals.contracts.ApprovedRequestContractDto;
import com.smartattendance.modules.requests_approvals.contracts.RequestApprovalPort;
import com.smartattendance.modules.requests_approvals.internal.application.port.RequestApprovalStorePort;
import com.smartattendance.modules.requests_approvals.internal.domain.HrRequestDecisionPolicy;
import com.smartattendance.modules.requests_approvals.internal.domain.HrRequestModels.HrRequest;
import com.smartattendance.shared.TimeOrderedUuid;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Profile("!dev-stub")
public class RequestApprovalPortAdapter implements RequestApprovalPort {

    private final RequestApprovalStorePort store;
    private final Clock clock;

    public RequestApprovalPortAdapter(RequestApprovalStorePort store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApprovedRequestContractDto> findApprovedRequests(UUID tenantId, Instant from, Instant to) {
        return store.findApprovedRequestsInRange(tenantId, from, to).stream()
                .map(r -> new ApprovedRequestContractDto(
                        r.id(), r.tenantId(), r.userId(), r.requestType(),
                        r.payload(), r.externalRefId(), r.createdAt()
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasApprovedLeaveForShift(
            UUID tenantId, UUID userId, UUID shiftId, Instant shiftStart, Instant shiftEnd
    ) {
        List<HrRequest> approvedLeaves = store.findApprovedByUserAndType(tenantId, userId, "LEAVE");
        for (HrRequest leave : approvedLeaves) {
            Map<String, Object> payload = leave.payload();
            if (payload == null) continue;
            Object reqShift = payload.get("workShiftId");
            if (shiftId != null && reqShift != null && shiftId.toString().equals(String.valueOf(reqShift))) {
                return true;
            }
            Instant start = parseInstantSafe(payload.get("startAt"));
            Instant end = parseInstantSafe(payload.get("endAt"));
            if (start != null && end != null && shiftStart != null && shiftEnd != null) {
                if (start.isBefore(shiftEnd) && shiftStart.isBefore(end)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasApprovedCorrectionForShift(UUID tenantId, UUID userId, UUID shiftId, UUID sessionId) {
        List<HrRequest> corrections = store.findApprovedByUserAndType(tenantId, userId, "CORRECTION");
        for (HrRequest c : corrections) {
            Map<String, Object> payload = c.payload();
            if (payload == null) continue;
            if (shiftId != null && shiftId.toString().equals(String.valueOf(payload.get("workShiftId")))) {
                return true;
            }
            if (sessionId != null && sessionId.toString().equals(String.valueOf(payload.get("sessionId")))) {
                return true;
            }
        }
        return false;
    }

    @Override
    @Transactional
    public boolean enqueueSystemRequest(
            UUID tenantId,
            UUID userId,
            String requestType,
            UUID externalRefId,
            String dedupeKey,
            Map<String, Object> payload
    ) {
        String normalizedType = HrRequestDecisionPolicy.normalizeSystemRequestType(requestType);
        if (normalizedType == null) {
            throw new IllegalArgumentException("Unsupported system requestType: " + requestType);
        }
        if (dedupeKey != null && !dedupeKey.isBlank() && store.existsByDedupeKey(tenantId, dedupeKey)) {
            return false;
        }
        Instant now = Instant.now(clock);
        store.saveRequest(new HrRequest(
                TimeOrderedUuid.create(now),
                tenantId,
                userId,
                normalizedType,
                payload != null ? payload : Map.of(),
                "PENDING",
                0L,
                externalRefId,
                dedupeKey,
                now
        ));
        return true;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean ownsEvidence(UUID tenantId, UUID userId, UUID evidenceId) {
        return evidenceId != null && store.findEvidenceByOwner(tenantId, userId, evidenceId).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean ownsPhoto(UUID tenantId, UUID userId, UUID evidenceId) {
        return evidenceId != null && store.findEvidenceByOwner(tenantId, userId, evidenceId)
                .filter(e -> "PHOTO".equalsIgnoreCase(e.mediaType()))
                .isPresent();
    }

    private Instant parseInstantSafe(Object value) {
        if (value == null) return null;
        try {
            return Instant.parse(String.valueOf(value).trim());
        } catch (Exception ex) {
            return null;
        }
    }
}
