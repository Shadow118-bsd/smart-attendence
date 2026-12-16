package com.smartattendance.mobile.core.evidence;

// Implements: FR-002. Guidance only. Never select a face for enrollment from a group.
final class FaceScene {
    private final int width, height;
    private int largest, second;
    private boolean centered;

    FaceScene(int width, int height) {
        this.width = width;
        this.height = height;
    }

    static boolean centered(float x, float y) {
        return Math.abs(x - 0.5f) <= 0.22f && Math.abs(y - 0.5f) <= 0.22f;
    }

    void add(int faceWidth, float centerX, float centerY) {
        if (faceWidth > largest) {
            second = largest;
            largest = faceWidth;
            centered = centered(centerX / width, centerY / height);
        } else {
            second = Math.max(second, faceWidth);
        }
    }

    boolean possibleBackground() {
        // The largest extra face must be below both 10% of the frame and 30% of the main face.
        return centered && largest * 5 >= width && second > 0
                && second * 10 < width && second * 10 < largest * 3;
    }
}
