package com.smartattendance.modules.scheduling.internal.presentation;

import com.smartattendance.modules.scheduling.internal.application.SchedulingService;
import com.smartattendance.modules.scheduling.internal.presentation.SchedulingDtos.*;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Profile("!dev-stub")
public class SchedulingController {

    private final SchedulingService schedulingService;

    public SchedulingController(SchedulingService schedulingService) {
        this.schedulingService = schedulingService;
    }

    @GetMapping("/shifts/templates")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiEnvelope<List<ShiftTemplateDto>>> listTemplates(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) UUID branchId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                schedulingService.listTemplates(principal, branchId), "live"
        ));
    }

    @PostMapping("/shifts/templates")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<ShiftTemplateDto>> createTemplate(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody CreateShiftTemplateRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(schedulingService.createTemplate(principal, req), "live"));
    }

    @PostMapping("/shifts/roster/bulk")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<List<WorkShiftDto>>> bulkAssignRoster(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody BulkRosterRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(schedulingService.bulkAssignRoster(principal, req), "live"));
    }

    @PostMapping("/shifts/roster/split")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<List<WorkShiftDto>>> assignSplitShift(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @Valid @RequestBody AssignSplitShiftRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(schedulingService.assignSplitShift(principal, req), "live"));
    }

    @DeleteMapping("/shifts/{shiftId}")
    @PreAuthorize("hasAnyRole('OWNER','ADMIN','HR','MANAGER')")
    public ResponseEntity<ApiEnvelope<WorkShiftDto>> cancelShift(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID shiftId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                schedulingService.cancelWorkShift(principal, shiftId), "live"
        ));
    }

    @GetMapping("/shifts/my-upcoming")
    public ResponseEntity<ApiEnvelope<List<WorkShiftDto>>> getMyUpcoming(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                schedulingService.getMyUpcomingShifts(principal, from, to), "live"
        ));
    }

    @GetMapping("/branches/{branchId}/shifts")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiEnvelope<List<WorkShiftDto>>> getBranchShifts(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID branchId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                schedulingService.getBranchShifts(principal, branchId, from, to), "live"
        ));
    }

    @GetMapping("/shifts/weekly")
    public ResponseEntity<ApiEnvelope<List<WeeklyShiftItemDto>>> getWeeklyShifts(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                schedulingService.getWeeklyShifts(principal, weekStart), "live"
        ));
    }

    @GetMapping("/shifts/{shiftId}/swap-candidates")
    public ResponseEntity<ApiEnvelope<List<SwapCandidateDto>>> getSwapCandidates(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID shiftId
    ) {
        return ResponseEntity.ok(ApiEnvelope.ok(
                schedulingService.getSwapCandidates(principal, shiftId), "live"
        ));
    }

    @PostMapping("/shifts/{shiftId}/swap-requests")
    public ResponseEntity<ApiEnvelope<ShiftSwapResponseDto>> createSwapRequest(
            @AuthenticationPrincipal AuthenticatedPrincipal principal,
            @PathVariable UUID shiftId,
            @Valid @RequestBody ShiftSwapSubmitRequest req
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiEnvelope.ok(schedulingService.createSwapRequest(principal, shiftId, req), "live"));
    }
}
