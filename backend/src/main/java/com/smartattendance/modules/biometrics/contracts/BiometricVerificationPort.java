package com.smartattendance.modules.biometrics.contracts;

import java.time.Instant;
import java.util.UUID;

/** Verify a fresh capture for an authenticated attendance mutation in its existing transaction. */
public interface BiometricVerificationPort {
    void verify(Attempt attempt);

    record Attempt(UUID tenantId, UUID userId, UUID deviceId, Operation operation, UUID eventId,
                   Instant capturedAt, FaceEvidence evidence) {}

    enum Operation { ENROLL, CHECK_IN, CHECK_OUT, TEMP_OUT, TEMP_IN }
}
