package com.smartattendance.mobile.core.evidence;

import static org.junit.Assert.*;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class SignedFaceTest {
    @Test
    public void canonicalEvidenceMatchesM3WireFormatAfterQueueRoundTrip() throws Exception {
        SignedFace face = new SignedFace();
        face.captureId = "00000000-0000-0000-0000-000000000005";
        face.capturedAt = "1970-01-01T00:00:01.234Z";
        face.embedding = Arrays.asList(1f, -0.5f);
        face.modelVersion = "sface-2021dec-mlkit5-v1";
        face.livenessPassed = true;
        face.maxAbsPoseDegrees = 21;
        var gson = new com.google.gson.Gson();
        var restored = gson.fromJson(gson.toJson(face), SignedFace.class);
        String canonical =
                new String(
                        restored.canonical("tenant", "user", "device", "CHECK_OUT", "event"),
                        StandardCharsets.UTF_8);
        assertEquals(
                String.join(
                        "\n",
                        "smartattendance-face-v1",
                        "tenant",
                        "user",
                        "device",
                        "CHECK_OUT",
                        "event",
                        face.captureId,
                        "1234",
                        face.modelVersion,
                        "true",
                        "21",
                        "83dd752cc4341589e9dd38fa9a2fd6e90372245ecd9c710f7458d09dfc97e9da"),
                canonical);
        assertFalse(
                Arrays.equals(
                        restored.canonical("tenant", "user", "device", "CHECK_IN", "event"),
                        restored.canonical("tenant", "user", "device", "CHECK_OUT", "event")));
    }
}
