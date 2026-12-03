package com.smartattendance.mobile.features.attendance;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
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

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.common.util.concurrent.ListenableFuture;
import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.FaceBiometricService;
import com.smartattendance.mobile.core.evidence.LocationAntiSpoofService;
import com.smartattendance.mobile.core.evidence.MultiBranchAttendanceVerifier;
import com.smartattendance.mobile.core.evidence.WifiBssidService;
import com.smartattendance.mobile.core.local.WorkShiftEntity;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.network.Slice2Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityFaceVerificationBinding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 03 / Face 3-Factor Verification (Dark Mode Camera UI)
 * + BottomSheets 04 (Vé điểm danh điện tử 6 dòng) & 05 (Cảnh báo Zero-Trash).
 */
public class FaceVerificationActivity extends AppCompatActivity {
    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_SHIFT_ID = "shift_id";
    public static final String EXTRA_BRANCH_ID = "branch_id";
    public static final String EXTRA_SHIFT_TITLE = "shift_title";
    public static final String EXTRA_REASON = "reason";
    public static final String MODE_CHECK_IN = "CHECK_IN";
    public static final String MODE_ENROLL = "ENROLL";
    public static final String MODE_TEMP_OUT = "TEMP_OUT";

    private ActivityFaceVerificationBinding binding;
    private ImageCapture imageCapture;
    private ExecutorService cameraExecutor;
    private FaceBiometricService faceService;
    private LocationAntiSpoofService locationService;
    private WifiBssidService wifiService;
    private SecureSessionManager sessionManager;
    private AttendanceRepository attendanceRepository;
    private Slice1Api slice1Api;
    private String mode = MODE_CHECK_IN;
    private String shiftTitle = "Ca làm việc hôm nay";
    private String lastGpsSummary = "Đã xác thực • Không giả lập";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityFaceVerificationBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackFace.setOnClickListener(v -> finish());

        mode = getIntent().getStringExtra(EXTRA_MODE);
        if (mode == null) mode = MODE_CHECK_IN;
        String extraTitle = getIntent().getStringExtra(EXTRA_SHIFT_TITLE);
        if (extraTitle != null && !extraTitle.isEmpty()) shiftTitle = extraTitle;

        if (MODE_ENROLL.equals(mode)) {
            binding.tvActionTitle.setText("Đăng ký khuôn mặt mẫu");
            binding.btnConfirmVerify.setText("Lưu khuôn mặt mẫu");
        } else if (MODE_TEMP_OUT.equals(mode)) {
            binding.tvActionTitle.setText("Xác thực FaceID ra ngoài tạm");
            binding.btnConfirmVerify.setText("Xác nhận & Báo ra ngoài");
        } else {
            binding.tvActionTitle.setText("Xác thực vào ca (3 yếu tố)");
            binding.btnConfirmVerify.setText("Xác nhận Check-in ngay");
        }

        sessionManager = new SecureSessionManager(this);
        slice1Api = ApiClient.createSlice1Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        Slice2Api slice2Api = ApiClient.createSlice2Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        attendanceRepository = new AttendanceRepository(this, slice2Api, sessionManager);
        faceService = new FaceBiometricService();
        locationService = new LocationAntiSpoofService(this);
        wifiService = new WifiBssidService(this);
        cameraExecutor = Executors.newSingleThreadExecutor();

        startCamera();
        previewLocalFactors();
        binding.btnConfirmVerify.setOnClickListener(v -> captureAndProcess());
    }

    private void previewLocalFactors() {
        WifiBssidService.WifiSnapshot wifi = wifiService.collectWifiSnapshot();
        Slice1Api.BranchDto branch = sessionManager.resolveBranch(getIntent().getStringExtra(EXTRA_BRANCH_ID));
        binding.tvWifiDetail.setText(wifi.connected ? "Đã kết nối " + wifi.ssid : "Chưa kết nối Wi-Fi nơi làm việc");
        setPillState(binding.tvWifiStatus, wifi.connected);

        locationService.getCurrentLocation(loc -> runOnUiThread(() -> {
            if (branch != null && !loc.isMock && (loc.latitude != 0.0 || loc.longitude != 0.0)) {
                double dist = MultiBranchAttendanceVerifier.calculateHaversineMeters(
                        loc.latitude, loc.longitude, branch.latitude, branch.longitude);
                boolean ok = dist <= branch.geofenceRadiusMeters;
                lastGpsSummary = Math.round(dist) + "m • Không giả lập";
                binding.tvGpsDetail.setText(Math.round(dist) + "m / " + branch.geofenceRadiusMeters + "m • Không giả lập");
                setPillState(binding.tvGpsStatus, ok);
            } else {
                lastGpsSummary = loc.isMock ? "Phát hiện giả lập" : "Chưa xác định";
                binding.tvGpsDetail.setText(loc.isMock ? "Phát hiện vị trí giả lập" : "Chưa lấy được tọa độ GPS");
                setPillState(binding.tvGpsStatus, false);
            }
        }));
    }

    private void setPillState(TextView pill, boolean passed) {
        pill.setText(passed ? "• Đạt" : "• Chưa đạt");
        pill.setBackgroundResource(passed ? R.drawable.bg_pill_success : R.drawable.bg_pill_warning);
        pill.setTextColor(ContextCompat.getColor(this, passed ? R.color.success_dark : R.color.warning_dark));
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());
                imageCapture = new ImageCapture.Builder().build();
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, imageCapture);
            } catch (Exception e) {
                binding.tvCameraHint.setText("Không thể mở camera trên thiết bị này.");
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void captureAndProcess() {
        if (imageCapture == null) return;
        binding.btnConfirmVerify.setEnabled(false);
        binding.tvCameraHint.setText("Đang kiểm tra khuôn mặt và vị trí...");

        imageCapture.takePicture(cameraExecutor, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(@NonNull ImageProxy imageProxy) {
                faceService.analyzeImageProxy(imageProxy, faceResult -> {
                    if (faceResult.status != FaceBiometricService.Status.FACE_VERIFIED) {
                        runOnUiThread(() -> {
                            binding.btnConfirmVerify.setEnabled(true);
                            setPillState(binding.tvFaceStatus, false);
                            binding.tvFaceDetail.setText(faceResult.message);
                            showErrorBottomSheet(faceResult.message);
                        });
                        return;
                    }

                    runOnUiThread(() -> {
                        setPillState(binding.tvFaceStatus, true);
                        binding.tvFaceDetail.setText("Khuôn mặt rõ nét • Đạt chuẩn");
                    });

                    if (MODE_ENROLL.equals(mode)) {
                        enrollFace(faceResult);
                    } else if (MODE_TEMP_OUT.equals(mode)) {
                        submitTempOut();
                    } else {
                        submitCheckIn(faceResult);
                    }
                });
            }

            @Override
            public void onError(@NonNull ImageCaptureException exception) {
                runOnUiThread(() -> {
                    binding.btnConfirmVerify.setEnabled(true);
                    showErrorBottomSheet("Không chụp được khung hình camera. Vui lòng thử lại.");
                });
            }
        });
    }

    private void submitTempOut() {
        String reason = getIntent().getStringExtra(EXTRA_REASON);
        attendanceRepository.performSessionAction("TEMP_OUT", reason, new AttendanceRepository.ActionCallback() {
            @Override
            public void onSuccess(String message) {
                runOnUiThread(() -> {
                    Toast.makeText(FaceVerificationActivity.this, message, Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                });
            }

            @Override
            public void onSavedOffline(String message) {
                runOnUiThread(() -> {
                    Toast.makeText(FaceVerificationActivity.this, message, Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    binding.btnConfirmVerify.setEnabled(true);
                    showErrorBottomSheet(message);
                });
            }
        });
    }

    private void enrollFace(FaceBiometricService.FaceAnalysisResult faceResult) {
        slice1Api.enrollFace(new Slice1Api.FaceEnrollRequest(faceResult.livenessPassed, faceResult.embeddingVector, "mlkit-v1"))
                .enqueue(new Callback<ApiEnvelope<Slice1Api.FaceEnrollData>>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiEnvelope<Slice1Api.FaceEnrollData>> call,
                                           @NonNull Response<ApiEnvelope<Slice1Api.FaceEnrollData>> response) {
                        runOnUiThread(() -> {
                            binding.btnConfirmVerify.setEnabled(true);
                            if (response.isSuccessful()) {
                                sessionManager.setFaceEnrolled(true);
                                Toast.makeText(FaceVerificationActivity.this, "Đăng ký khuôn mặt mẫu thành công!", Toast.LENGTH_SHORT).show();
                                finish();
                            } else {
                                showErrorBottomSheet("Không thể đăng ký khuôn mặt lúc này. Vui lòng thử lại.");
                            }
                        });
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiEnvelope<Slice1Api.FaceEnrollData>> call, @NonNull Throwable t) {
                        runOnUiThread(() -> {
                            binding.btnConfirmVerify.setEnabled(true);
                            showErrorBottomSheet("Mất kết nối mạng khi đăng ký khuôn mặt.");
                        });
                    }
                });
    }

    private void submitCheckIn(FaceBiometricService.FaceAnalysisResult faceResult) {
        String shiftId = getIntent().getStringExtra(EXTRA_SHIFT_ID);
        String branchId = getIntent().getStringExtra(EXTRA_BRANCH_ID);
        WorkShiftEntity shift = shiftId != null
                ? new WorkShiftEntity(shiftId, branchId, shiftTitle, "", "", false, "NONE", true, "SCHEDULED")
                : null;

        WifiBssidService.WifiSnapshot wifi = wifiService.collectWifiSnapshot();
        locationService.getCurrentLocation(loc -> attendanceRepository.checkIn(
                shift, loc, faceResult, null, new AttendanceRepository.ActionCallback() {
                    @Override
                    public void onSuccess(String message) {
                        runOnUiThread(() -> showTicketBottomSheet(wifi.ssid, false));
                    }

                    @Override
                    public void onSavedOffline(String message) {
                        runOnUiThread(() -> showTicketBottomSheet(wifi.ssid, true));
                    }

                    @Override
                    public void onError(String message) {
                        runOnUiThread(() -> {
                            binding.btnConfirmVerify.setEnabled(true);
                            showErrorBottomSheet(message);
                        });
                    }
                }));
    }

    private void showTicketBottomSheet(String wifiSsid, boolean offlineMode) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_attendance_ticket, null);
        dialog.setContentView(view);
        dialog.setCancelable(false);

        TextView tvTitle = view.findViewById(R.id.tvTicketTitle);
        TextView tvBadge = view.findViewById(R.id.tvTicketBadge);
        TextView tvEmployee = view.findViewById(R.id.tvTicketEmployee);
        TextView tvShift = view.findViewById(R.id.tvTicketShift);
        TextView tvTime = view.findViewById(R.id.tvTicketTime);
        TextView tvWifi = view.findViewById(R.id.tvTicketWifi);
        TextView tvGps = view.findViewById(R.id.tvTicketGps);
        TextView tvSessionCode = view.findViewById(R.id.tvTicketSessionCode);

        tvTitle.setText(offlineMode ? "Đã ghi nhận vào ca (Lưu tạm)" : "Check-in vào ca thành công");
        tvBadge.setText(offlineMode
                ? "• LƯU TẠM OFFLINE • TỰ ĐỘNG ĐỒNG BỘ"
                : "• ĐÚNG GIỜ • ĐANG GHI NHẬN HIỆN DIỆN");
        tvEmployee.setText(sessionManager.getUserName() + " (" + sessionManager.getUserCode() + ")");
        tvShift.setText(shiftTitle);
        tvTime.setText(new SimpleDateFormat("dd/MM/yyyy • HH:mm:ss", Locale.getDefault()).format(new Date()));
        tvWifi.setText((wifiSsid != null ? wifiSsid : "Đã xác thực") + " (Hợp lệ)");
        tvGps.setText(lastGpsSummary);
        String sessId = sessionManager.getActiveSessionId();
        if (sessId == null || sessId.isEmpty()) sessId = sessionManager.getActiveClientSessionId();
        String shortCode = (sessId != null && sessId.length() >= 8) ? sessId.substring(0, 8).toUpperCase(Locale.ROOT) : "SESS-LOCAL";
        tvSessionCode.setText("#" + shortCode);

        view.findViewById(R.id.btnTicketDone).setOnClickListener(v -> {
            dialog.dismiss();
            finish();
        });
        dialog.show();
    }

    private void showErrorBottomSheet(String errorMessage) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_attendance_error, null);
        dialog.setContentView(view);

        TextView tvErr = view.findViewById(R.id.tvErrorMessage);
        tvErr.setText("• " + errorMessage);

        view.findViewById(R.id.btnOpenWifiSettings).setOnClickListener(v -> {
            dialog.dismiss();
            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        view.findViewById(R.id.btnRetryVerify).setOnClickListener(v -> {
            dialog.dismiss();
            previewLocalFactors();
        });
        dialog.show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (cameraExecutor != null) cameraExecutor.shutdown();
        if (faceService != null) faceService.close();
    }
}
