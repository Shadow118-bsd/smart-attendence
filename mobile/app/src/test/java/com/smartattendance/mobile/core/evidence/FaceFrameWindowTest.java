package com.smartattendance.mobile.core.evidence;

import static org.junit.Assert.*;

import org.junit.Test;

public class FaceFrameWindowTest {
    @Test public void lastFourOnlyAndScrub() {
        var frames = new FaceFrameWindow();
        float[][] input = {{1}, {2}, {3}, {4}, {5}};
        for (int i = 0; i < 5; i++) {
            frames.add(i, input[i]);
            assertEquals(i >= 3, frames.full());
        }
        assertEquals(0, input[0][0], 0);
        assertEquals(2, frames.get(0)[0], 0);
        frames.clear();
        assertFalse(frames.full());
        for (float[] frame : input) assertEquals(0, frame[0], 0);
    }

    @Test public void gapOrDuplicateRestartsCollection() {
        for (long next : new long[]{0, 2, 500_000_003}) {
            var frames = new FaceFrameWindow();
            for (int i = 0; i < 3; i++) frames.add(i, new float[]{1});
            frames.add(next, new float[]{1});
            assertFalse(frames.full());
        }
    }
}
