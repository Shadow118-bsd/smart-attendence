package com.smartattendance.modules.requests_approvals.internal.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Pure Java domain models for requests_approvals (0% Spring / JPA dependencies).
 */
public final class HrRequestModels {

    private HrRequestModels() {}

    public record HrRequest(
            UUID id,
            UUID tenantId,
            UUID userId,
            String requestType,
            Map<String, Object> payload,
            String status,
            long version,
            UUID externalRefId,
            String dedupeKey,
            Instant createdAt
    ) {}

    public record ApprovalLog(
            UUID id,
            UUID tenantId,
            UUID requestId,
            UUID approverId,
            String decision,
            String comment,
            Instant decidedAt
    ) {}

    public record EvidenceAttachment(
            UUID id,
            UUID tenantId,
            UUID userId,
            String mediaType,
            String fileName,
            Instant createdAt
    ) {}
}
