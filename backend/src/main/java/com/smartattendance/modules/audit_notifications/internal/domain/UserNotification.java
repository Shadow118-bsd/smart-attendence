package com.smartattendance.modules.audit_notifications.internal.domain;

import java.time.Instant;
import java.util.UUID;

public record UserNotification(
        UUID id,
        UUID tenantId,
        UUID userId,
        String type,
        String title,
        String body,
        String referenceId,
        String dedupeKey,
        Instant readAt,
        Instant createdAt
) {
    public static UserNotification create(
            UUID id,
            UUID tenantId,
            UUID userId,
            String type,
            String title,
            String body,
            String referenceId,
            String dedupeKey,
            Instant createdAt
    ) {
        String safeType = type == null ? "GENERAL" : (type.length() <= 40 ? type : type.substring(0, 40));
        String safeTitle = title == null ? "" : (title.length() <= 150 ? title : title.substring(0, 150));
        String safeRef = referenceId == null ? null : (referenceId.length() <= 120 ? referenceId : referenceId.substring(0, 120));
        String safeKey = dedupeKey == null ? null : (dedupeKey.length() <= 160 ? dedupeKey : dedupeKey.substring(0, 160));
        return new UserNotification(id, tenantId, userId, safeType, safeTitle, body != null ? body : "", safeRef, safeKey, null, createdAt);
    }
}
