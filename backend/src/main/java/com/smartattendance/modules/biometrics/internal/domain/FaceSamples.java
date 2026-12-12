package com.smartattendance.modules.biometrics.internal.domain;

import com.smartattendance.modules.biometrics.contracts.FaceEvidence;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

import static com.smartattendance.modules.biometrics.contracts.BiometricFailure.Code.INVALID_FACE_EVIDENCE;
import com.smartattendance.modules.biometrics.contracts.BiometricFailure;

public final class FaceSamples {
    public static final int MAX_DIMENSIONS = 2048;
    public static final Pattern VERSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,49}");
    private static final double MATCH_THRESHOLD = 0.85; // BR-001

    private FaceSamples() {}

    public static byte[] serialize(FaceEvidence face) {
        if (face == null || face.captureId() == null || face.capturedAt() == null
                || face.modelVersion() == null || !VERSION.matcher(face.modelVersion()).matches()
                || !Boolean.TRUE.equals(face.livenessPassed()) || face.maxAbsPoseDegrees() == null
                || face.maxAbsPoseDegrees() < 0 || face.maxAbsPoseDegrees() > 30
                || face.signature() == null || !face.signature().matches("[A-Za-z0-9_-]{1,100}")) {
            throw new BiometricFailure(INVALID_FACE_EVIDENCE);
        }
        Instant capturedAt = face.capturedAt();
        if (capturedAt.isBefore(Instant.EPOCH) || !capturedAt.isBefore(Instant.parse("9999-01-01T00:00:00Z"))
                || capturedAt.getNano() % 1_000_000 != 0) {
            throw new BiometricFailure(INVALID_FACE_EVIDENCE);
        }
        List<Float> vector = face.embedding();
        if (vector == null || vector.size() < 2 || vector.size() > MAX_DIMENSIONS) {
            throw new BiometricFailure(INVALID_FACE_EVIDENCE);
        }
        ByteBuffer bytes = ByteBuffer.allocate(vector.size() * Float.BYTES);
        boolean nonzero = false;
        for (Float coordinate : vector) {
            if (coordinate == null || !Float.isFinite(coordinate)) {
                throw new BiometricFailure(INVALID_FACE_EVIDENCE);
            }
            bytes.putFloat(coordinate);
            nonzero |= coordinate != 0;
        }
        if (!nonzero) {
            throw new BiometricFailure(INVALID_FACE_EVIDENCE);
        }
        return bytes.array();
    }

    public static boolean match(byte[] reference, byte[] candidate) {
        if (reference.length != candidate.length) {
            return false;
        }
        ByteBuffer left = ByteBuffer.wrap(reference);
        ByteBuffer right = ByteBuffer.wrap(candidate);
        double dot = 0;
        double normLeft = 0;
        double normRight = 0;
        while (left.hasRemaining()) {
            double a = left.getFloat();
            double b = right.getFloat();
            dot += a * b;
            normLeft += a * a;
            normRight += b * b;
        }
        return dot / (Math.sqrt(normLeft) * Math.sqrt(normRight)) >= MATCH_THRESHOLD;
    }
}
