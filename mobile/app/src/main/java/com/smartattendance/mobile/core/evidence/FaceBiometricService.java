package com.smartattendance.mobile.core.evidence;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.os.SystemClock;

import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.*;

import java.io.File;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FaceBiometricService implements AutoCloseable {
    public enum Status {
        FACE_VERIFIED,
        FACE_POSE_INVALID,
        LIVENESS_FAILED,
        FACE_NOT_DETECTED
    }

    public static final class FaceAnalysisResult {
        public final Status status;
        public final boolean livenessPassed;
        public final String message;
        public final List<Float> embeddingVector;
        public final Instant capturedAt;
        public final int maxAbsPoseDegrees;

        FaceAnalysisResult(
                Status status, String message, List<Float> vector, Instant time, int pose) {
            this.status = status;
            this.message = message;
            this.embeddingVector = vector;
            this.capturedAt = time;
            this.maxAbsPoseDegrees = pose;
            this.livenessPassed = status == Status.FACE_VERIFIED;
        }
    }

    public interface Listener {
        void hint(String text);

        void complete(FaceAnalysisResult result);
    }

    private final FaceDetector detector;
    private final SFaceEncoder encoder;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile Listener listener;
    private int step, direction, peakPose;
    private Integer track;
    private long start;

    public FaceBiometricService(Context context) {
        encoder = new SFaceEncoder(context);
        detector =
                FaceDetection.getClient(
                        new FaceDetectorOptions.Builder()
                                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                                .enableTracking()
                                .build());
    }

    public ImageAnalysis analyzer() {
        ImageAnalysis analysis =
                new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
        analysis.setAnalyzer(worker, this::frame);
        return analysis;
    }

    public void start(Listener callback) {
        step = 0;
        track = null;
        peakPose = 0;
        start = SystemClock.elapsedRealtime();
        direction = new SecureRandom().nextBoolean() ? 1 : -1;
        callback.hint("Nhìn thẳng, giữ một khuôn mặt trong khung hình.");
        listener = callback;
    }

    private void frame(ImageProxy proxy) {
        Listener active = listener;
        if (active == null) {
            proxy.close();
            return;
        }
        Instant captured = Instant.ofEpochMilli(System.currentTimeMillis());
        Bitmap raw = null, frame = null;
        try {
            if (SystemClock.elapsedRealtime() - start > 20000) throw new IllegalStateException();
            raw = proxy.toBitmap();
            Matrix rotation = new Matrix();
            rotation.postRotate(proxy.getImageInfo().getRotationDegrees());
            frame = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), rotation, true);
            List<Face> faces =
                    com.google.android.gms.tasks.Tasks.await(
                            detector.process(InputImage.fromBitmap(frame, 0)));
            if (faces.size() != 1) {
                if (step != 0 || faces.size() > 1) throw new IllegalStateException();
                return;
            }
            Face f = faces.get(0);
            if (f.getBoundingBox().width() < frame.getWidth() * 0.2 || f.getTrackingId() == null)
                return;
            if (track != null && !track.equals(f.getTrackingId()))
                throw new IllegalStateException();
            float yaw = f.getHeadEulerAngleY();
            int pose =
                    (int)
                            Math.ceil(
                                    Math.max(
                                            Math.abs(yaw),
                                            Math.max(
                                                    Math.abs(f.getHeadEulerAngleX()),
                                                    Math.abs(f.getHeadEulerAngleZ()))));
            if (pose > 30) throw new IllegalStateException();
            peakPose = Math.max(peakPose, pose);
            if (step == 0 && Math.abs(yaw) < 9) {
                track = f.getTrackingId();
                step++;
                active.hint(direction > 0 ? "Quay nhẹ mặt sang phải" : "Quay nhẹ mặt sang trái");
            } else if (step == 1 && direction * yaw > 12) {
                step++;
                active.hint("Quay nhẹ sang phía đối diện");
            } else if (step == 2 && direction * yaw < -12) {
                step++;
                active.hint("Nhìn thẳng và mở mắt để hoàn tất");
            } else if (step == 3
                    && Math.abs(yaw) < 9
                    && f.getLeftEyeOpenProbability() != null
                    && f.getRightEyeOpenProbability() != null
                    && f.getLeftEyeOpenProbability() > 0.6
                    && f.getRightEyeOpenProbability() > 0.6) {
                List<Float> vector = encoder.encode(frame, f);
                if (listener == active) {
                    listener = null;
                    active.complete(
                            new FaceAnalysisResult(
                                    Status.FACE_VERIFIED, "Đã quét", vector, captured, peakPose));
                }
            }
        } catch (Exception e) {
            if (listener == active) {
                listener = null;
                active.complete(
                        new FaceAnalysisResult(
                                Status.LIVENESS_FAILED,
                                "Lượt quét gián đoạn hoặc chưa đạt chất lượng. Hãy quét lại trong"
                                        + " ánh sáng rõ.",
                                null,
                                captured,
                                0));
            }
        } finally {
            if (frame != null && frame != raw) frame.recycle();
            if (raw != null) raw.recycle();
            proxy.close();
        }
    }

    public void close() {
        listener = null;
        worker.execute(
                () -> {
                    detector.close();
                    encoder.close();
                });
        worker.shutdown();
    }

    public static void deleteTempPhoto(String path) {
        if (path != null && !path.isEmpty()) new File(path).delete();
    }
}
