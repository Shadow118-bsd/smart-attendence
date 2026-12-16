package com.smartattendance.modules.requests_approvals.internal.infrastructure;

import com.smartattendance.modules.requests_approvals.internal.application.port.RequestApprovalStorePort;
import com.smartattendance.modules.requests_approvals.internal.domain.HrRequestModels.*;
import com.smartattendance.shared.error.AppException;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Component
@Profile("!dev-stub")
class RequestApprovalPersistenceAdapter implements RequestApprovalStorePort {

    private final HrRequestJpaRepository requestRepo;
    private final ApprovalLogJpaRepository approvalLogRepo;
    private final EvidenceAttachmentJpaRepository evidenceRepo;

    RequestApprovalPersistenceAdapter(
            HrRequestJpaRepository requestRepo,
            ApprovalLogJpaRepository approvalLogRepo,
            EvidenceAttachmentJpaRepository evidenceRepo
    ) {
        this.requestRepo = requestRepo;
        this.approvalLogRepo = approvalLogRepo;
        this.evidenceRepo = evidenceRepo;
    }

    @Override
    public HrRequest saveRequest(HrRequest r) {
        HrRequestJpaEntity saved = requestRepo.saveAndFlush(new HrRequestJpaEntity(
                r.id(), r.tenantId(), r.userId(), r.requestType(),
                r.payload() != null ? r.payload() : Map.of(),
                r.status(), r.externalRefId(), r.dedupeKey(), r.createdAt()
        ));
        return toDomain(saved);
    }

    @Override
    public Optional<HrRequest> findRequestById(UUID tenantId, UUID requestId) {
        return requestRepo.findByTenantIdAndId(tenantId, requestId).map(this::toDomain);
    }

    @Override
    public boolean existsByDedupeKey(UUID tenantId, String dedupeKey) {
        return dedupeKey != null && !dedupeKey.isBlank() && requestRepo.existsByTenantIdAndDedupeKey(tenantId, dedupeKey);
    }

    @Override
    public List<HrRequest> findRequestsByUser(UUID tenantId, UUID userId) {
        return requestRepo.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId).stream()
                .map(this::toDomain).toList();
    }

    @Override
    public List<HrRequest> findPendingRequestsByTenant(UUID tenantId) {
        return requestRepo.findByTenantIdAndStatusOrderByCreatedAtDesc(tenantId, "PENDING").stream()
                .map(this::toDomain).toList();
    }

    @Override
    public List<HrRequest> findApprovedRequestsInRange(UUID tenantId, Instant from, Instant to) {
        return requestRepo.findByTenantIdAndStatusAndCreatedAtBetweenOrderByCreatedAtAsc(tenantId, "APPROVED", from, to)
                .stream().map(this::toDomain).toList();
    }

    @Override
    public List<HrRequest> findApprovedByUserAndType(UUID tenantId, UUID userId, String requestType) {
        return requestRepo.findByTenantIdAndUserIdAndRequestTypeAndStatus(tenantId, userId, requestType, "APPROVED")
                .stream().map(this::toDomain).toList();
    }

    @Override
    public List<HrRequest> findApprovedByTypes(UUID tenantId, java.util.Collection<String> requestTypes) {
        if (requestTypes == null || requestTypes.isEmpty()) return List.of();
        return requestRepo.findByTenantIdAndStatusAndRequestTypeInOrderByCreatedAtDesc(tenantId, "APPROVED", requestTypes)
                .stream().map(this::toDomain).toList();
    }

    @Override
    public HrRequest updateRequestStatusWithVersion(UUID tenantId, UUID requestId, String nextStatus, long expectedVersion) {
        HrRequestJpaEntity entity = requestRepo.findByTenantIdAndId(tenantId, requestId)
                .orElseThrow(() -> AppException.notFound("REQUEST_NOT_FOUND", "Không tìm thấy đơn từ."));
        if (entity.getVersion() != expectedVersion) {
            throw AppException.conflict("VERSION_CONFLICT", "Đơn từ vừa được người khác xử lý. Vui lòng tải lại.");
        }
        entity.setStatus(nextStatus);
        return toDomain(requestRepo.saveAndFlush(entity));
    }

    @Override
    public HrRequest updateRequestPayload(UUID tenantId, UUID requestId, Map<String, Object> nextPayload) {
        HrRequestJpaEntity entity = requestRepo.findByTenantIdAndId(tenantId, requestId)
                .orElseThrow(() -> AppException.notFound("REQUEST_NOT_FOUND", "Không tìm thấy đơn từ."));
        entity.setPayloadJson(nextPayload != null ? nextPayload : Map.of());
        return toDomain(requestRepo.saveAndFlush(entity));
    }

    @Override
    public ApprovalLog saveApprovalLog(ApprovalLog log) {
        ApprovalLogJpaEntity saved = approvalLogRepo.save(new ApprovalLogJpaEntity(
                log.id(), log.tenantId(), log.requestId(), log.approverId(),
                log.decision(), log.comment(), log.decidedAt()
        ));
        return new ApprovalLog(
                saved.getId(), saved.getTenantId(), saved.getRequestId(),
                saved.getApproverId(), saved.getDecision(), saved.getComment(), saved.getDecidedAt()
        );
    }

    @Override
    public List<ApprovalLog> findApprovalLogsByRequestIds(UUID tenantId, java.util.Collection<UUID> requestIds) {
        if (requestIds == null || requestIds.isEmpty()) return List.of();
        return approvalLogRepo.findByTenantIdAndRequestIdInOrderByDecidedAtDesc(tenantId, requestIds).stream()
                .map(l -> new ApprovalLog(
                        l.getId(), l.getTenantId(), l.getRequestId(),
                        l.getApproverId(), l.getDecision(), l.getComment(), l.getDecidedAt()
                )).toList();
    }

    @Override
    public EvidenceAttachment saveEvidence(EvidenceAttachment a) {
        EvidenceAttachmentJpaEntity saved = evidenceRepo.save(new EvidenceAttachmentJpaEntity(
                a.id(), a.tenantId(), a.userId(), a.mediaType(), a.fileName(), a.createdAt()
        ));
        return new EvidenceAttachment(
                saved.getId(), saved.getTenantId(), saved.getUserId(),
                saved.getMediaType(), saved.getFileName(), saved.getCreatedAt()
        );
    }

    @Override
    public Optional<EvidenceAttachment> findEvidenceByOwner(UUID tenantId, UUID userId, UUID evidenceId) {
        return evidenceRepo.findByTenantIdAndUserIdAndId(tenantId, userId, evidenceId)
                .map(e -> new EvidenceAttachment(
                        e.getId(), e.getTenantId(), e.getUserId(),
                        e.getMediaType(), e.getFileName(), e.getCreatedAt()
                ));
    }

    private HrRequest toDomain(HrRequestJpaEntity e) {
        return new HrRequest(
                e.getId(), e.getTenantId(), e.getUserId(), e.getRequestType(),
                e.getPayloadJson() != null ? e.getPayloadJson() : Map.of(),
                e.getStatus(), e.getVersion(), e.getExternalRefId(), e.getDedupeKey(), e.getCreatedAt()
        );
    }
}
