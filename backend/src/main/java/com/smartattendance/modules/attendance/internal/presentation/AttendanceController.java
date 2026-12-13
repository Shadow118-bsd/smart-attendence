package com.smartattendance.modules.attendance.internal.presentation;

import com.smartattendance.modules.attendance.contracts.AttendanceQueryPort.SessionSummary;
import com.smartattendance.modules.attendance.contracts.AttendanceCorrectionPort.Review;
import com.smartattendance.modules.attendance.internal.application.AttendanceCorrections;
import com.smartattendance.modules.attendance.internal.application.AttendanceLedger.AttendanceResult;
import com.smartattendance.modules.attendance.internal.application.AttendanceLedger.Violation;
import com.smartattendance.modules.attendance.internal.application.AttendanceService;
import com.smartattendance.modules.attendance.internal.application.AttendanceService.Action;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.Event;
import com.smartattendance.shared.ApiEnvelope;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.HandlerMapping;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@Profile("!dev-stub")
@ConditionalOnProperty(name = "app.biometrics.enabled", havingValue = "true")
@RequestMapping(path = "/api/v1/attendance", produces = MediaType.APPLICATION_JSON_VALUE)
class AttendanceController {
    private final AttendanceService attendance;
    private final AttendanceCorrections corrections;

    AttendanceController(AttendanceService attendance, AttendanceCorrections corrections) {
        this.attendance = attendance;
        this.corrections = corrections;
    }

    @PostMapping(path = "/corrections", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiEnvelope<AttendanceCorrections.Submission> correct(Principal principal, @RequestHeader("X-Device-Id") UUID device,
                                                         @RequestHeader("Idempotency-Key") UUID key,
                                                         @RequestBody AttendanceCorrections.Request body) {
        return ApiEnvelope.ok(corrections.submit(principal, device, key, body), "live");
    }

    @GetMapping("/active-session")
    ApiEnvelope<SessionSummary> active(Principal principal, @RequestHeader("X-Device-Id") UUID device) {
        return ApiEnvelope.ok(attendance.activeForDevice(principal, device), "live");
    }

    @GetMapping("/violations")
    ApiEnvelope<List<Violation>> violations(Principal principal, @RequestHeader("X-Device-Id") UUID device) {
        return ApiEnvelope.ok(attendance.violations(principal, device), "live");
    }

    @PostMapping("/corrections/{id}/supplement")
    ApiEnvelope<Void> supplement(Principal principal, @RequestHeader("X-Device-Id") UUID device,
                                 @PathVariable UUID id, @RequestBody AttendanceCorrections.Supplement body) {
        corrections.supply(principal, device, id, body);
        return ApiEnvelope.ok(null, "live");
    }

    @GetMapping("/corrections/{id}")
    ApiEnvelope<Review> correction(Principal principal, @RequestHeader("X-Device-Id") UUID device, @PathVariable UUID id) {
        return ApiEnvelope.ok(corrections.ownReview(principal, device, id), "live");
    }

    @PostMapping(path = {"/check-in", "/check-out", "/temp-out", "/temp-in", "/break/start", "/break/end", "/heartbeat"},
            consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiEnvelope<AttendanceResult> mutate(Principal principal, @RequestHeader("X-Device-Id") UUID device,
                                         @RequestHeader(value = "Idempotency-Key", required = false) UUID key,
                                         @RequestBody Action action, jakarta.servlet.http.HttpServletRequest request) {
        String path = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        Event event = switch (path) {
            case "/api/v1/attendance/check-in" -> Event.CHECK_IN;
            case "/api/v1/attendance/check-out" -> Event.CHECK_OUT;
            case "/api/v1/attendance/temp-out" -> Event.TEMP_OUT;
            case "/api/v1/attendance/temp-in" -> Event.TEMP_IN;
            case "/api/v1/attendance/break/start" -> Event.BREAK_START;
            case "/api/v1/attendance/break/end" -> Event.BREAK_END;
            case "/api/v1/attendance/heartbeat" -> Event.HEARTBEAT;
            default -> throw new IllegalStateException("Unmapped attendance route");
        };
        return ApiEnvelope.ok(attendance.apply(principal, device, event, key, action), "live");
    }
}
