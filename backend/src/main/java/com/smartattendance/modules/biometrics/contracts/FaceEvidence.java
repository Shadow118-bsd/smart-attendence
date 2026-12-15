package com.smartattendance.modules.biometrics.contracts;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FaceEvidence(UUID captureId, Instant capturedAt, String modelVersion, List<Float> embedding,
                           Boolean livenessPassed, Integer maxAbsPoseDegrees, String signature) {
    public FaceEvidence {
        // Let FaceSamples report invalid coordinates through the existing API error contract.
        if (embedding != null) embedding = new java.util.ArrayList<>(embedding);
    }
    @Override
    public List<Float> embedding() {
        return embedding == null ? null : java.util.Collections.unmodifiableList(embedding);
    }
    @Override
    public String toString() {
        return "FaceEvidence[redacted]";
    }
}
