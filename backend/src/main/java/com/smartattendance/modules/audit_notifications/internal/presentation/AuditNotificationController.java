package com.smartattendance.modules.audit_notifications.internal.presentation;

import com.smartattendance.modules.audit_notifications.contracts.AuditLogEntryDto;
import com.smartattendance.modules.audit_notifications.contracts.NotificationDto;
import com.smartattendance.modules.audit_notifications.internal.application.AuditNotificationService;
import com.smartattendance.shared.ApiEnvelope;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Profile("!dev-stub")
public class AuditNotificationController {

    private static final String MODE = "live";
    private final AuditNotificationService service;

    public AuditNotificationController(AuditNotificationService service) {
        this.service = service;
    }

    @GetMapping("/notifications")
    public ResponseEntity<ApiEnvelope<List<NotificationDto>>> getNotifications(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                service.listUserNotifications(principal.tenantId(), principal.userId(), limit), MODE
        ));
    }

    @PostMapping("/notifications/read-all")
    public ResponseEntity<ApiEnvelope<Map<String, Object>>> markAllRead(
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        int updated = service.markAllNotificationsRead(principal.tenantId(), principal.userId());
        return ResponseEntity.ok(ApiEnvelope.ok(Map.of("readAll", true, "updatedCount", updated), MODE));
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','ACCOUNTANT','MANAGER')")
    public ResponseEntity<ApiEnvelope<List<AuditLogEntryDto>>> getAuditLogs(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.listRecentAuditLogs(principal.tenantId(), limit), MODE));
    }
}
