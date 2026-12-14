package com.smartattendance.modules.audit_notifications.contracts;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AuditLogEntryDto(
        UUID id,
        UUID actorId,
        String action,
        String resourceType,
        String resourceId,
        String result,
        Map<String, Object> context,
        Instant createdAt
) {}
