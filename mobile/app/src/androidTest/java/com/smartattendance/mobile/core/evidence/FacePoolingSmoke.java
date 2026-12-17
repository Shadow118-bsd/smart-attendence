package com.smartattendance.mobile.core.evidence;

import android.content.Context;

// Exercise the packaged ONNX model offline, without a camera, identity or signed request.
public final class FacePoolingSmoke {
    public static void verify(Context context) {
        var window = new FaceFrameWindow();
        for (int i = 0; i < 4; i++) {
            float[] input = new float[112 * 112 * 3];
            for (int k = 0; k < input.length; k++) input[k] = (k % 240) + i;
            window.add(i, input);
        }
        try (var encoder = new SFaceEncoder(context)) {
            var vector = encoder.encode(window);
            double sum = 0;
            for (float v : vector) sum += v * v;
            if (window.full() || vector.size() != 128 || !(Math.abs(sum - 1) < 1e-5))
                throw new AssertionError("Invalid aggregated SFace embedding");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
