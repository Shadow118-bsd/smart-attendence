package com.smartattendance.modules.biometrics.internal.presentation;

import com.smartattendance.modules.biometrics.contracts.FaceEvidence;
import com.smartattendance.modules.biometrics.internal.application.BiometricsService;
import com.smartattendance.shared.ApiEnvelope;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.UUID;

@RestController
@Profile("!dev-stub")
@ConditionalOnProperty(name = "app.biometrics.enabled", havingValue = "true")
@RequestMapping(path = "/api/v1/biometrics", produces = MediaType.APPLICATION_JSON_VALUE)
class BiometricsController {
    private final BiometricsService biometrics;

    BiometricsController(BiometricsService biometrics) {
        this.biometrics = biometrics;
    }

    @GetMapping("/status")
    ApiEnvelope<BiometricsService.Status> status(Principal principal, @RequestHeader("X-Device-Id") UUID device) {
        return ApiEnvelope.ok(biometrics.status(principal, device), "live");
    }

    @PostMapping(path = "/enroll", consumes = MediaType.APPLICATION_JSON_VALUE)
    ApiEnvelope<BiometricsService.Enrollment> enroll(Principal principal, @RequestHeader("X-Device-Id") UUID device,
                                                     @RequestHeader("Idempotency-Key") UUID request,
                                                     @RequestBody EnrollRequest body) {
        return ApiEnvelope.ok(biometrics.enroll(principal, device, request, body.face()), "live");
    }

    record EnrollRequest(FaceEvidence face) {}
}
