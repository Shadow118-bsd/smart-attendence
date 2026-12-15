package com.smartattendance.modules.cafe_revenue.internal.presentation;

import com.smartattendance.modules.cafe_revenue.internal.application.CafeRevenueService;
import com.smartattendance.modules.cafe_revenue.internal.presentation.CafeRevenueDtos.*;
import com.smartattendance.shared.ApiEnvelope;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/revenues")
@Profile("!dev-stub")
public class CafeRevenueController {

    private final CafeRevenueService service;

    public CafeRevenueController(CafeRevenueService service) {
        this.service = service;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<DailyRevenueDto>> upsertDailyRevenue(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody UpsertRevenueRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(service.upsertDailyRevenue(principal, req), "live"));
    }

    @PostMapping("/{id}/lock")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<DailyRevenueDto>> lockRevenue(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) LockRevenueRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.lockRevenue(principal, id, req), "live"));
    }

    @PostMapping("/{id}/edit-requests")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<RevenueEditRequestDto>> requestEditLocked(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody CreateRevenueEditRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(service.requestEditLockedRevenue(principal, id, req), "live"));
    }

    @GetMapping("/edit-requests")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<List<RevenueEditRequestDto>>> listEditRequests(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) String status
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.listEditRequests(principal, status), "live"));
    }

    @PostMapping("/edit-requests/{requestId}/decision")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN')")
    public ResponseEntity<ApiEnvelope<RevenueEditRequestDto>> decideEditRequest(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID requestId,
            @Valid @RequestBody DecideRevenueEditRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.decideEditRequest(principal, requestId, req), "live"));
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<List<RevenueChangeLogDto>>> getRevenueHistory(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.getRevenueHistory(principal, id), "live"));
    }

    @PostMapping("/check-overdue")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<OverdueCheckResultDto>> checkOverdue(
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.checkAndNotifyOverdue(principal), "live"));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<RevenueSummaryDto>> getSummary(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID branchId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.getSummary(principal, from, to, branchId), "live"));
    }
}
