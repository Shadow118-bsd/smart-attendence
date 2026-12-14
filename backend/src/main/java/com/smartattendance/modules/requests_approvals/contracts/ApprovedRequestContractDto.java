package com.smartattendance.modules.requests_approvals.contracts;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ApprovedRequestContractDto(
        UUID id,
        UUID tenantId,
        UUID userId,
        String requestType,
        Map<String, Object> payload,
        UUID externalRefId,
        Instant createdAt
) {}
