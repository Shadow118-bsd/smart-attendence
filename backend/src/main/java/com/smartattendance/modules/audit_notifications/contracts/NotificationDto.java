package com.smartattendance.modules.audit_notifications.contracts;

public record NotificationDto(
        String id,
        String type,
        String title,
        String body,
        String timeLabel,
        boolean unread,
        String referenceId
) {}
