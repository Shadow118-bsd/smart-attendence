package com.smartattendance.mobile.core.evidence;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// Implements: FR-002 / FR-004. Local aggregation revision only, same signed SFace model.
final class FaceTemplate {
    static final String VERSION = "mean-l2-4-loo-v1";
    static final int COUNT = 4;
    private static final int DIM = 128;
    private static final double MIN_CONSISTENCY = .85;

    private FaceTemplate() {}

    // Consumes and erases the individual embeddings. Never return a partial template.
    static List<Float> aggregate(float[][] samples) {
        double[] sum = new double[DIM];
        try {
            if (samples.length != COUNT) return null;
            for (float[] sample : samples) {
                if (sample == null || sample.length != DIM) return null;
                double norm = 0;
                for (float value : sample) norm += (double) value * value;
                if (!(norm > 0) || !Double.isFinite(norm)) return null;
                norm = Math.sqrt(norm);
                for (int i = 0; i < DIM; i++) {
                    sample[i] /= norm;
                    sum[i] += sample[i];
                }
            }
            for (float[] sample : samples) {
                double dot = 0, norm = 0;
                for (int i = 0; i < DIM; i++) {
                    double peers = sum[i] - sample[i];
                    dot += sample[i] * peers;
                    norm += peers * peers;
                }
                if (norm == 0 || dot < MIN_CONSISTENCY * Math.sqrt(norm)) return null;
            }
            double norm = 0;
            for (double value : sum) norm += value * value;
            norm = Math.sqrt(norm);
            if (norm == 0) return null;
            List<Float> result = new ArrayList<>(DIM);
            for (double value : sum) result.add((float) (value / norm));
            return result;
        } finally {
            Arrays.fill(sum, 0);
            for (float[] sample : samples) if (sample != null) Arrays.fill(sample, 0);
        }
    }
}
