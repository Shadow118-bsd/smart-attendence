package com.smartattendance.mobile.core.evidence;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.PointF;
import android.media.Image;

import androidx.camera.core.ImageProxy;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import com.google.mlkit.vision.face.FaceLandmark;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/**
 * Google MLKit Face Biometric Service (v2):
 * - Kiểm tra góc xoay đầu (Head Euler Y/Z <= 30 độ) -> FACE_POSE_INVALID
 * - Kiểm tra Eye Liveness (mở mắt)
 * - Sinh vector hình học chuẩn hóa gửi lên Backend 1:1 Matching / Enrollment
 * - Hỗ trợ Zero-Trash deleteTempPhoto()
 */
public class FaceBiometricService {

    public enum Status {
        FACE_VERIFIED,
        FACE_POSE_INVALID,
        LIVENESS_FAILED,
        FACE_NOT_DETECTED
    }

    public static class FaceAnalysisResult {
        public final Status status;
        public final boolean livenessPassed;
        public final String message;
        public final List<Double> embeddingVector;

        public FaceAnalysisResult(Status status, boolean livenessPassed, String message, List<Double> embeddingVector) {
            this.status = status;
            this.livenessPassed = livenessPassed;
            this.message = message;
            this.embeddingVector = embeddingVector;
        }
    }

    public interface FaceCallback {
        void onAnalyzed(FaceAnalysisResult result);
    }

    private final FaceDetector detector;

    public FaceBiometricService() {
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.15f)
                .build();
        this.detector = FaceDetection.getClient(options);
    }

    @SuppressLint("UnsafeOptInUsageError")
    public void analyzeImageProxy(ImageProxy imageProxy, FaceCallback callback) {
        Image mediaImage = imageProxy.getImage();
        if (mediaImage == null) {
            imageProxy.close();
            callback.onAnalyzed(new FaceAnalysisResult(Status.FACE_NOT_DETECTED, false, "Không lấy được khung hình Camera.", null));
            return;
        }
        InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());
        process(image, imageProxy::close, callback);
    }

    public void close() {
        detector.close();
    }

    public void analyzeBitmap(Bitmap bitmap, FaceCallback callback) {
        if (bitmap == null) {
            callback.onAnalyzed(new FaceAnalysisResult(Status.FACE_NOT_DETECTED, false, "Ảnh chụp trống.", null));
            return;
        }
        process(InputImage.fromBitmap(bitmap, 0), () -> {}, callback);
    }

    private void process(InputImage image, Runnable onComplete, FaceCallback callback) {
        detector.process(image)
                .addOnSuccessListener(faces -> {
                    onComplete.run();
                    if (faces == null || faces.isEmpty()) {
                        callback.onAnalyzed(new FaceAnalysisResult(Status.FACE_NOT_DETECTED, false,
                                "Không tìm thấy khuôn mặt. Vui lòng nhìn thẳng vào camera.", null));
                        return;
                    }
                    Face face = faces.get(0);
                    if (Math.abs(face.getHeadEulerAngleY()) > 30f || Math.abs(face.getHeadEulerAngleZ()) > 30f) {
                        callback.onAnalyzed(new FaceAnalysisResult(Status.FACE_POSE_INVALID, false,
                                "Vui lòng giữ khuôn mặt thẳng trực diện (góc nghiêng <= 30 độ).", null));
                        return;
                    }
                    Float leftEye = face.getLeftEyeOpenProbability();
                    Float rightEye = face.getRightEyeOpenProbability();
                    if (leftEye != null && rightEye != null && leftEye < 0.2f && rightEye < 0.2f) {
                        callback.onAnalyzed(new FaceAnalysisResult(Status.LIVENESS_FAILED, false,
                                "Xác thực sinh trắc thất bại: Vui lòng mở mắt.", null));
                        return;
                    }
                    List<Double> vector = extractNormalizedGeometryVector(face);
                    callback.onAnalyzed(new FaceAnalysisResult(Status.FACE_VERIFIED, true,
                            "Xác thực khuôn mặt đạt chuẩn.", vector));
                })
                .addOnFailureListener(e -> {
                    onComplete.run();
                    callback.onAnalyzed(new FaceAnalysisResult(Status.FACE_NOT_DETECTED, false,
                            "Lỗi MLKit: " + e.getMessage(), null));
                });
    }

    private List<Double> extractNormalizedGeometryVector(Face face) {
        float w = Math.max(1f, face.getBoundingBox().width());
        float h = Math.max(1f, face.getBoundingBox().height());
        FaceLandmark leftEye = face.getLandmark(FaceLandmark.LEFT_EYE);
        FaceLandmark rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE);
        FaceLandmark nose = face.getLandmark(FaceLandmark.NOSE_BASE);

        double eyeDistRatio = 0.35;
        if (leftEye != null && rightEye != null) {
            PointF l = leftEye.getPosition();
            PointF r = rightEye.getPosition();
            eyeDistRatio = Math.hypot(r.x - l.x, r.y - l.y) / w;
        }
        double noseYRatio = nose != null ? (nose.getPosition().y - face.getBoundingBox().top) / h : 0.55;
        return Arrays.asList(
                Math.round(eyeDistRatio * 1000.0) / 1000.0,
                Math.round(noseYRatio * 1000.0) / 1000.0,
                Math.round((w / h) * 1000.0) / 1000.0
        );
    }

    public static void deleteTempPhoto(String path) {
        if (path != null && !path.trim().isEmpty()) {
            File f = new File(path);
            if (f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }
}
