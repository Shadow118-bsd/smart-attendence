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

    public enum Guidance { STANDARD, BACKGROUND, MULTIPLE, RESTART, HOLD_EYES, OPEN_EYES, UNCLEAR_EYES, SLOW_CAMERA }

    public interface Listener {
        void hint(String text);

        default void progress(int step, String message, boolean warning, boolean help, Guidance guidance, int eyeProgress) {
            hint(message);
        }

        void complete(FaceAnalysisResult result);
    }

    private final FaceDetector detector;
    private final SFaceEncoder encoder;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final SecureRandom random = new SecureRandom();
    private volatile Session session;

    // Implements: BR-001. The front preview mirrors the analysis image exactly once.
    enum ScanMode {
        SESSION_ACTION(false, false), REPLACE(false, true),
        ENROLL(true, true), ATTENDANCE(true, true);

        final boolean continuous;
        private final boolean mirrored;

        ScanMode(boolean continuous, boolean mirrored) {
            this.continuous = continuous;
            this.mirrored = mirrored;
        }

        float yaw(float raw) {
            return mirrored ? FaceScanStateMachine.previewYaw(raw) : raw;
        }
    }

    private final class Session {
        final Listener callback;
        final boolean continuous;
        final ScanMode mode;
        final FaceScanStateMachine scan;
        final FaceFrameWindow frames = new FaceFrameWindow();
        String lastMessage;
        int lastStep;
        Guidance lastGuidance;
        int lastProgress;

        Session(Listener callback, ScanMode mode) {
            this.callback = callback;
            this.mode = mode;
            this.continuous = mode.continuous;
            scan = new FaceScanStateMachine(continuous, SystemClock.elapsedRealtime(), random::nextBoolean);
        }

        void publish() {
            if (session != this) return;
            Guidance guidance = scan.restarting() ? Guidance.RESTART : switch (scan.hint()) {
                case FaceScanStateMachine.BACKGROUND -> Guidance.BACKGROUND;
                case FaceScanStateMachine.MULTIPLE -> Guidance.MULTIPLE;
                case FaceScanStateMachine.HOLD_EYES -> Guidance.HOLD_EYES;
                case FaceScanStateMachine.OPEN_EYES -> Guidance.OPEN_EYES;
                case FaceScanStateMachine.UNCLEAR_EYES -> Guidance.UNCLEAR_EYES;
                case FaceScanStateMachine.SLOW_CAMERA -> Guidance.SLOW_CAMERA;
                default -> Guidance.STANDARD;
            };
            if (scan.displayStep() == lastStep && scan.hint().equals(lastMessage)
                    && guidance == lastGuidance && lastProgress == scan.eyeProgress()) return;
            lastProgress = scan.eyeProgress();
            lastStep = scan.displayStep();
            lastMessage = scan.hint();
            lastGuidance = guidance;
            callback.progress(lastStep, lastMessage, scan.warning(), scan.needsHelp(), guidance, lastProgress);
        }
    }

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

    public synchronized void start(Listener callback) {
        cancel();
        session = new Session(callback, ScanMode.SESSION_ACTION);
        session.publish();
    }

    public synchronized void startAttendanceScan(Listener callback) {
        cancel();
        session = new Session(callback, ScanMode.ATTENDANCE);
        session.publish();
    }

    public synchronized void startEnrollment(Listener callback, boolean replacement) {
        cancel();
        session = new Session(callback, replacement ? ScanMode.REPLACE : ScanMode.ENROLL);
        session.publish();
    }

    public synchronized void cancel() {
        Session previous = session;
        session = null;
        if (previous != null) worker.execute(previous.frames::clear);
    }

    private synchronized void finish(Session active, FaceAnalysisResult result) {
        active.frames.clear();
        if (session != active) return;
        session = null;
        active.callback.complete(result);
    }

    // CameraX owns the image. Keep its proxy open until ML Kit and encoding finish.
    @androidx.camera.core.ExperimentalGetImage
    private InputImage cameraInput(ImageProxy proxy, int rotation) {
        android.media.Image image = proxy.getImage();
        return image == null ? null : InputImage.fromMediaImage(image, rotation);
    }

    private static Bitmap upright(Bitmap raw, int degrees) {
        if (degrees == 0) return raw;
        Matrix rotation = new Matrix();
        rotation.postRotate(degrees);
        return Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), rotation, true);
    }

    @androidx.annotation.OptIn(markerClass = androidx.camera.core.ExperimentalGetImage.class)
    private void frame(ImageProxy proxy) {
        Session active = session;
        if (active == null) {
            proxy.close();
            return;
        }
        Instant captured = Instant.ofEpochMilli(System.currentTimeMillis());
        Bitmap raw = null, frame = null;
        try {
            FaceScanStateMachine scan = active.scan;
            int rotation = proxy.getImageInfo().getRotationDegrees();
            // FR-002 / FR-004: continuous scans only need a bitmap for SFace.
            InputImage input = active.continuous ? cameraInput(proxy, rotation) : null;
            if (input == null) {
                raw = proxy.toBitmap();
                frame = upright(raw, rotation);
                input = InputImage.fromBitmap(frame, 0);
            }
            boolean swap = rotation == 90 || rotation == 270;
            int frameWidth = swap ? proxy.getHeight() : proxy.getWidth();
            int frameHeight = swap ? proxy.getWidth() : proxy.getHeight();
            List<Face> faces = com.google.android.gms.tasks.Tasks.await(detector.process(input));
            long now = SystemClock.elapsedRealtime();
            // FR-002: every multi-face frame remains blocked, including a tiny background face.
            if (active.continuous && faces.size() > 1) {
                FaceScene scene = new FaceScene(frameWidth, frameHeight);
                for (Face face : faces) {
                    var bounds = face.getBoundingBox();
                    scene.add(bounds.width(), bounds.exactCenterX(), bounds.exactCenterY());
                }
                scan.multiple(now, scene.possibleBackground());
            } else if (faces.size() != 1) {
                scan.missing(now, faces.size() > 1);
            } else {
                Face f = faces.get(0);
                var box = f.getBoundingBox();
                float width = (float) box.width() / frameWidth;
                String adjustment = null;
                if (width < 0.2f) adjustment = "Đưa điện thoại lại gần hơn";
                else if (active.continuous) {
                    if (width > 0.85f || box.height() > frameHeight * 0.9f)
                        adjustment = "Đưa điện thoại ra xa một chút";
                    else if (!FaceScene.centered(box.exactCenterX() / frameWidth,
                            box.exactCenterY() / frameHeight))
                        adjustment = "Đưa khuôn mặt vào giữa khung";
                }
                float yaw = active.mode.yaw(f.getHeadEulerAngleY());
                int pose = (int) Math.ceil(Math.max(Math.abs(yaw),
                        Math.max(Math.abs(f.getHeadEulerAngleX()), Math.abs(f.getHeadEulerAngleZ()))));
                Float left = f.getLeftEyeOpenProbability();
                Float right = f.getRightEyeOpenProbability();
                EyeHold.State eyes;
                if (active.continuous) {
                    eyes = EyeHold.classify(left, right);
                } else {
                    // Keep the existing eye threshold for session actions and replacements.
                    eyes = left != null && right != null && left > 0.6 && right > 0.6
                            ? EyeHold.State.OPEN : EyeHold.State.CLOSED;
                }
                // Camera timestamps measure capture intervals independently of ML Kit latency.
                long ns = proxy.getImageInfo().getTimestamp();
                boolean passed = scan.face(now, f.getTrackingId(), yaw, pose, eyes, adjustment, ns);
                if (scan.collecting() && session == active) {
                    try {
                        if (frame == null) {
                            raw = proxy.toBitmap();
                            frame = upright(raw, rotation);
                        }
                        active.frames.add(ns, encoder.prepare(frame, f));
                        if (passed && active.frames.full()) {
                            List<Float> vector = encoder.encode(active.frames);
                            finish(active, new FaceAnalysisResult(Status.FACE_VERIFIED, "Đã quét",
                                    vector, captured, scan.peakPose()));
                            return;
                        }
                    } catch (SFaceEncoder.PoorFrame poor) {
                        scan.poorFrame(poor.getMessage());
                    }
                }
            }
            if (!scan.collecting()) active.frames.clear();
            if (scan.failed()) throw new IllegalStateException();
            active.publish();
        } catch (Exception e) {
            finish(active, new FaceAnalysisResult(Status.LIVENESS_FAILED,
                    active.continuous ? "Không thể xử lý hình ảnh. Vui lòng thử lại."
                            : "Lượt quét gián đoạn hoặc chưa đạt chất lượng. Hãy quét lại trong ánh sáng rõ.",
                    null, captured, 0));
        } finally {
            if (frame != null && frame != raw) frame.recycle();
            if (raw != null) raw.recycle();
            proxy.close();
        }
    }

    public void close() {
        cancel();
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
