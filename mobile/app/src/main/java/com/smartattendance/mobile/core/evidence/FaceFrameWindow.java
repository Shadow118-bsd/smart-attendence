package com.smartattendance.mobile.core.evidence;

import java.util.Arrays;

// Implements: BR-002. Analyzer thread only. Owns the aligned inputs until the final hold.
final class FaceFrameWindow {
    private final float[][] frames = new float[FaceTemplate.COUNT][];
    private int size;
    private long lastNs;

    void add(long ns, float[] input) {
        if (size > 0 && (ns <= lastNs || ns - lastNs > EyeHold.MAX_GAP_NS)) clear();
        if (full()) {
            Arrays.fill(frames[0], 0);
            System.arraycopy(frames, 1, frames, 0, --size);
        }
        frames[size++] = input;
        lastNs = ns;
    }

    boolean full() { return size == frames.length; }
    float[] get(int index) { return frames[index]; }

    void clear() {
        while (size > 0) {
            Arrays.fill(frames[--size], 0);
            frames[size] = null;
        }
    }
}
