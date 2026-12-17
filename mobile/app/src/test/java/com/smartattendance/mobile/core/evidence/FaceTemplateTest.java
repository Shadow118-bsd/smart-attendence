package com.smartattendance.mobile.core.evidence;

import org.junit.Test;
import static org.junit.Assert.*;

public class FaceTemplateTest {
    private float[][] samples() {
        float[][] frames = new float[4][128];
        for (int i = 0; i < frames.length; i++) frames[i][0] = i + 1;
        return frames;
    }

    @Test public void equalWeightsAndUnitResult() {
        var frames = samples();
        frames[0][1] = .3f;
        frames[3][1] = -1.2f;
        var vector = FaceTemplate.aggregate(frames);
        assertEquals(128, vector.size());
        assertEquals(1f, vector.get(0), 1e-6);
        assertEquals(0f, vector.get(1), 1e-6);
    }

    @Test public void excludesSelfFromConsistencyCheck() {
        var frames = samples();
        frames[0][1] = .65f; // cosine 0.838 against peers, higher if included
        assertNull(FaceTemplate.aggregate(frames));
        frames = samples();
        frames[0][1] = .61f;
        assertNotNull(FaceTemplate.aggregate(frames));
    }

    @Test public void rejectBadEvidence() {
        assertNull(FaceTemplate.aggregate(new float[3][128]));
        var frames = samples();
        for (float bad : new float[]{0, -1, Float.NaN, Float.POSITIVE_INFINITY}) {
            frames = samples();
            frames[2][0] = bad;
            assertNull(FaceTemplate.aggregate(frames));
        }
        frames = samples();
        frames[2] = new float[127];
        assertNull(FaceTemplate.aggregate(frames));
    }
}
