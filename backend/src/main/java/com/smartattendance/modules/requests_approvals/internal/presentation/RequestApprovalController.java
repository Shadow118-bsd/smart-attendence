package com.smartattendance.modules.requests_approvals.internal.presentation;

import com.smartattendance.modules.requests_approvals.internal.application.RequestApprovalService;
import com.smartattendance.modules.requests_approvals.internal.presentation.RequestApprovalDtos.*;
import com.smartattendance.shared.ApiEnvelope;
import com.smartattendance.shared.security.AuthenticatedPrincipal;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Profile("!dev-stub")
public class RequestApprovalController {

    private final RequestApprovalService service;

    public RequestApprovalController(RequestApprovalService service) {
        this.service = service;
    }

    @PostMapping("/requests")
    public ResponseEntity<ApiEnvelope<HrRequestDto>> submitRequest(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody SubmitRequestPayload req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(service.submitRequest(principal, req), "live"));
    }

    @GetMapping("/requests/my")
    public ResponseEntity<ApiEnvelope<List<HrRequestDto>>> getMyRequests(
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.getMyRequests(principal), "live"));
    }

    @PostMapping("/requests/{id}/cancel")
    public ResponseEntity<ApiEnvelope<HrRequestDto>> cancelRequest(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(service.cancelMyRequest(principal, id), "live"));
    }

    @GetMapping("/approvals/pending")
    @PreAuthorize("hasAnyRole('OWNER','HR','ACCOUNTANT','MANAGER')")
    public ResponseEntity<ApiEnvelope<List<HrRequestDto>>> getPendingApprovals(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) UUID branchId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                service.getPendingApprovals(principal, branchId), "live"
        ));
    }

    @PostMapping("/approvals/{id}/decision")
    @PreAuthorize("hasAnyRole('OWNER','HR','ACCOUNTANT','MANAGER')")
    public ResponseEntity<ApiEnvelope<HrRequestDto>> decideApproval(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody ApprovalDecisionRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                service.decideRequest(principal, id, req), "live"
        ));
    }

    @GetMapping("/approvals/manual-adjustments")
    @PreAuthorize("hasAnyRole('OWNER','HR','ACCOUNTANT','MANAGER')")
    public ResponseEntity<ApiEnvelope<List<ManualAdjustmentAuditDto>>> listManualAdjustments(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) UUID branchId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                service.listManualAdjustments(principal, branchId), "live"
        ));
    }

    @PostMapping("/approvals/manual-adjustments/{id}/review")
    @PreAuthorize("hasAnyRole('OWNER','ACCOUNTANT')")
    public ResponseEntity<ApiEnvelope<ManualAdjustmentAuditDto>> reviewManualAdjustment(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody ReviewManualAdjustmentRequest req
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                service.reviewManualAdjustment(principal, id, req), "live"
        ));
    }

    @PostMapping("/evidence")
    public ResponseEntity<ApiEnvelope<EvidenceAttachmentDto>> registerEvidence(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody RegisterEvidenceRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(service.registerEvidence(principal, req), "live"));
    }
}
