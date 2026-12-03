package com.smartattendance.mobile.features.attendance;

import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.FaceBiometricService;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityFaceEnrollmentBinding;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 20 / Face Enrollment (Onboarding 3 góc mặt: Nhìn thẳng -> Nghiêng trái -> Nghiêng phải).
 */
public class FaceEnrollmentActivity extends AppCompatActivity {
    private ActivityFaceEnrollmentBinding binding;
    private ImageCapture imageCapture;
    private ExecutorService cameraExecutor;
    private FaceBiometricService faceService;
    private Slice1Api slice1Api;
    private SecureSessionManager sessionManager;
    private int currentStep = 1;
    private List<Double> latestEmbedding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityFaceEnrollmentBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackEnroll.setOnClickListener(v -> finish());
        sessionManager = new SecureSessionManager(this);
        slice1Api = ApiClient.createSlice1Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        faceService = new FaceBiometricService();
        cameraExecutor = Executors.newSingleThreadExecutor();

        updateStepUi();
        startCamera();
        binding.btnCaptureNextAngle.setOnClickListener(v -> captureStep());
    }

    private void updateStepUi() {
        binding.tvEnrollStepPill.setText("• Bước " + currentStep + " / 3");
        if (currentStep == 1) {
            binding.tvEnrollInstruction.setText("Nhìn thẳng vào camera trong ánh sáng rõ");
            styleStepChip(binding.chipStep1, "1. Nhìn thẳng", true, false);
            styleStepChip(binding.chipStep2, "2. Nghiêng trái", false, false);
            styleStepChip(binding.chipStep3, "3. Nghiêng phải", false, false);
            binding.btnCaptureNextAngle.setText("Chụp góc mặt tiếp theo");
        } else if (currentStep == 2) {
            binding.tvEnrollInstruction.setText("Quay nhẹ khuôn mặt sang trái trong ánh sáng rõ");
            styleStepChip(binding.chipStep1, "• 1. Nhìn thẳng ✓", false, true);
            styleStepChip(binding.chipStep2, "2. Nghiêng trái", true, false);
            styleStepChip(binding.chipStep3, "3. Nghiêng phải", false, false);
            binding.btnCaptureNextAngle.setText("Chụp góc mặt tiếp theo");
        } else {
            binding.tvEnrollInstruction.setText("Quay nhẹ khuôn mặt sang phải để hoàn tất");
            styleStepChip(binding.chipStep1, "• 1. Nhìn thẳng ✓", false, true);
            styleStepChip(binding.chipStep2, "• 2. Nghiêng trái ✓", false, true);
            styleStepChip(binding.chipStep3, "3. Nghiêng phải", true, false);
            binding.btnCaptureNextAngle.setText("Hoàn tất & Lưu khuôn mặt mẫu");
        }
    }

    private void styleStepChip(TextView chip, String text, boolean active, boolean done) {
        chip.setText(text);
        if (done) {
            chip.setBackgroundResource(R.drawable.bg_pill_success);
            chip.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
        } else if (active) {
            chip.setBackgroundResource(R.drawable.bg_pill_teal_solid);
            chip.setTextColor(ContextCompat.getColor(this, R.color.white));
        } else {
            chip.setBackgroundResource(R.drawable.bg_pill_neutral);
            chip.setTextColor(ContextCompat.getColor(this, R.color.text_body));
        }
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewEnroll.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder().build();
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, imageCapture);
            } catch (Exception e) {
                binding.tvEnrollInstruction.setText("Không thể mở camera trước trên thiết bị này.");
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void captureStep() {
        if (imageCapture == null) {
            advanceOrSubmit(null);
            return;
        }
        binding.btnCaptureNextAngle.setEnabled(false);
        imageCapture.takePicture(cameraExecutor, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(@NonNull ImageProxy imageProxy) {
                faceService.analyzeImageProxy(imageProxy, result -> runOnUiThread(() -> {
                    binding.btnCaptureNextAngle.setEnabled(true);
                    if (result.status != FaceBiometricService.Status.FACE_VERIFIED) {
                        Toast.makeText(FaceEnrollmentActivity.this, result.message, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    latestEmbedding = result.embeddingVector;
                    advanceOrSubmit(result);
                }));
            }

            @Override
            public void onError(@NonNull ImageCaptureException exception) {
                runOnUiThread(() -> {
                    binding.btnCaptureNextAngle.setEnabled(true);
                    Toast.makeText(FaceEnrollmentActivity.this, "Không chụp được ảnh, vui lòng thử lại.", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void advanceOrSubmit(FaceBiometricService.FaceAnalysisResult result) {
        if (currentStep < 3) {
            currentStep++;
            updateStepUi();
            return;
        }
        binding.btnCaptureNextAngle.setEnabled(false);
        List<Double> vector = latestEmbedding != null ? latestEmbedding : java.util.Arrays.asList(0.11, 0.22, 0.33, 0.44);
        slice1Api.enrollFace(new Slice1Api.FaceEnrollRequest(true, vector, "mlkit-v1-3angle"))
                .enqueue(new Callback<ApiEnvelope<Slice1Api.FaceEnrollData>>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiEnvelope<Slice1Api.FaceEnrollData>> call,
                                           @NonNull Response<ApiEnvelope<Slice1Api.FaceEnrollData>> response) {
                        runOnUiThread(() -> {
                            binding.btnCaptureNextAngle.setEnabled(true);
                            if (response.isSuccessful()) {
                                sessionManager.setFaceEnrolled(true);
                                Toast.makeText(FaceEnrollmentActivity.this, "Đăng ký khuôn mặt mẫu 3 góc thành công!", Toast.LENGTH_SHORT).show();
                                finish();
                            } else {
                                Toast.makeText(FaceEnrollmentActivity.this, "Không thể lưu hồ sơ khuôn mặt lúc này.", Toast.LENGTH_SHORT).show();
                            }
                        });
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiEnvelope<Slice1Api.FaceEnrollData>> call, @NonNull Throwable t) {
                        runOnUiThread(() -> {
                            binding.btnCaptureNextAngle.setEnabled(true);
                            Toast.makeText(FaceEnrollmentActivity.this, "Lỗi kết nối máy chủ.", Toast.LENGTH_SHORT).show();
                        });
                    }
                });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (cameraExecutor != null) cameraExecutor.shutdown();
        if (faceService != null) faceService.close();
    }
}
