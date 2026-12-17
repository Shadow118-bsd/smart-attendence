package com.smartattendance.mobile.features.attendance;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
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
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.network.Slice2Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityFaceVerificationBinding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Màn hình 03 / Face 3-Factor Verification (Dark Mode Camera UI) + BottomSheets 04 (Vé điểm danh
 * điện tử 6 dòng) & 05 (Cảnh báo Zero-Trash).
 */
public class FaceVerificationActivity extends AppCompatActivity {
    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_SHIFT_ID = "shift_id";
    public static final String EXTRA_BRANCH_ID = "branch_id";
    public static final String EXTRA_SHIFT_TITLE = "shift_title";
    public static final String EXTRA_REASON = "reason";
    public static final String MODE_CHECK_IN = "CHECK_IN";
    public static final String MODE_CHECK_OUT = "CHECK_OUT";
    public static final String MODE_ENROLL = "ENROLL";
    public static final String MODE_TEMP_OUT = "TEMP_OUT";

    // Implements: FR-004. Carry the selected shift's policy through the camera flow.
    public static Intent checkInIntent(android.content.Context context, WorkShiftEntity shift) {
        return new Intent(context, FaceVerificationActivity.class)
                .putExtra(EXTRA_MODE, MODE_CHECK_IN)
                .putExtra(EXTRA_SHIFT_ID, shift.shiftId)
                .putExtra(EXTRA_BRANCH_ID, shift.branchId)
                .putExtra(EXTRA_SHIFT_TITLE, shift.title)
                .putExtra("scheduledStartAt", shift.scheduledStartAt)
                .putExtra("scheduledEndAt", shift.scheduledEndAt)
                .putExtra("crossesMidnight", shift.crossesMidnight)
                .putExtra("breakPolicy", shift.breakPolicy)
                .putExtra("heartbeatEnabled", shift.heartbeatEnabled)
                .putExtra("shiftStatus", shift.status);
    }

    WorkShiftEntity checkInShift() {
        Intent intent = getIntent();
        String shiftId = intent.getStringExtra(EXTRA_SHIFT_ID);
        String branchId = intent.getStringExtra(EXTRA_BRANCH_ID);
        if (android.text.TextUtils.isEmpty(shiftId) || android.text.TextUtils.isEmpty(branchId)
                || !intent.hasExtra("heartbeatEnabled")) return null;
        return new WorkShiftEntity(shiftId, branchId, intent.getStringExtra(EXTRA_SHIFT_TITLE),
                intent.getStringExtra("scheduledStartAt"), intent.getStringExtra("scheduledEndAt"),
                intent.getBooleanExtra("crossesMidnight", false), intent.getStringExtra("breakPolicy"),
                intent.getBooleanExtra("heartbeatEnabled", false), intent.getStringExtra("shiftStatus"));
    }

    private ActivityFaceVerificationBinding binding;
    private boolean cameraReady;

    private FaceBiometricService faceService;
    private LocationAntiSpoofService locationService;
    private WifiBssidService wifiService;
    private SecureSessionManager sessionManager;
    private AttendanceRepository attendanceRepository;

    private String mode = MODE_CHECK_IN;
    private String shiftTitle = "Ca làm việc hôm nay";
    private String lastGpsSummary = "Đã xác thực • Không giả lập";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Implements: FR-004. Only explicit shift entry and exit may auto-start a scan.
        mode = getIntent().getStringExtra(EXTRA_MODE);
        if (MODE_CHECK_IN.equals(mode) || MODE_CHECK_OUT.equals(mode)) {
            if (savedInstanceState != null) {
                // Never replay a one-touch request after activity recreation.
                finish();
                return;
            }
            new AttendanceScanScreen(this, MODE_CHECK_OUT.equals(mode));
            return;
        }
        binding = ActivityFaceVerificationBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackFace.setOnClickListener(v -> finish());

        if (mode == null) {
            String rejection = CheckInWindow.rejection(this, checkInShift(), java.time.Instant.now());
            if (rejection != null) {
                Toast.makeText(this, rejection, Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            mode = MODE_CHECK_IN;
        }
        String extraTitle = getIntent().getStringExtra(EXTRA_SHIFT_TITLE);
        if (extraTitle != null && !extraTitle.isEmpty()) shiftTitle = extraTitle;

        if (MODE_ENROLL.equals(mode)) {
            startActivity(new Intent(this, FaceEnrollmentActivity.class));
            finish();
            return;
        } else if ("TEMP_IN".equals(mode)) {
            binding.tvActionTitle.setText("Xác thực quay lại");
            binding.btnConfirmVerify.setText("Quét khuôn mặt");
        } else if (MODE_TEMP_OUT.equals(mode)) {
            binding.tvActionTitle.setText("Xác thực FaceID ra ngoài tạm");
            binding.btnConfirmVerify.setText("Xác nhận & Báo ra ngoài");
        } else {
            binding.tvActionTitle.setText("Xác thực vào ca (3 yếu tố)");
            binding.btnConfirmVerify.setText("Xác nhận Check-in ngay");
        }

        sessionManager = new SecureSessionManager(this);
        Slice2Api slice2Api =
                ApiClient.createSlice2Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        attendanceRepository = new AttendanceRepository(this, slice2Api, sessionManager);
        faceService = new FaceBiometricService(this);
        locationService = new LocationAntiSpoofService(this);
        wifiService = new WifiBssidService(this);

        var permissionLauncher =
                registerForActivityResult(
                        new androidx.activity.result.contract.ActivityResultContracts
                                .RequestMultiplePermissions(),
                        result -> {
                            startCamera();
                            previewLocalFactors();
                        });
        permissionLauncher.launch(
                new String[] {
                    android.Manifest.permission.CAMERA,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.ACCESS_FINE_LOCATION
                });
        binding.btnConfirmVerify.setOnClickListener(v -> captureAndProcess());
    }

    private void previewLocalFactors() {
        WifiBssidService.WifiSnapshot wifi = wifiService.collectWifiSnapshot();
        Slice1Api.BranchDto branch =
                sessionManager.resolveBranch(getIntent().getStringExtra(EXTRA_BRANCH_ID));
        binding.tvWifiDetail.setText(
                wifi.connected ? "Đã kết nối " + wifi.ssid : "Chưa kết nối Wi-Fi nơi làm việc");
        setPillState(binding.tvWifiStatus, wifi.connected);

        locationService.getCurrentLocation(
                loc ->
                        runOnUiThread(
                                () -> {
                                    if (branch != null
                                            && !loc.isMock
                                            && (loc.latitude != 0.0 || loc.longitude != 0.0)) {
                                        double dist =
                                                MultiBranchAttendanceVerifier
                                                        .calculateHaversineMeters(
                                                                loc.latitude,
                                                                loc.longitude,
                                                                branch.latitude,
                                                                branch.longitude);
                                        boolean ok = dist <= branch.geofenceRadiusMeters;
                                        lastGpsSummary = Math.round(dist) + "m • Không giả lập";
                                        binding.tvGpsDetail.setText(
                                                Math.round(dist)
                                                        + "m / "
                                                        + branch.geofenceRadiusMeters
                                                        + "m • Không giả lập");
                                        setPillState(binding.tvGpsStatus, ok);
                                    } else {
                                        lastGpsSummary =
                                                loc.isMock ? "Phát hiện giả lập" : "Chưa xác định";
                                        binding.tvGpsDetail.setText(
                                                loc.isMock
                                                        ? "Phát hiện vị trí giả lập"
                                                        : "Chưa lấy được tọa độ GPS");
                                        setPillState(binding.tvGpsStatus, false);
                                    }
                                }));
    }

    private void setPillState(TextView pill, boolean passed) {
        pill.setText(passed ? "• Đạt" : "• Chưa đạt");
        pill.setBackgroundResource(
                passed ? R.drawable.bg_pill_success : R.drawable.bg_pill_warning);
        pill.setTextColor(
                ContextCompat.getColor(this, passed ? R.color.success_dark : R.color.warning_dark));
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(
                () -> {
                    try {
                        ProcessCameraProvider provider = future.get();
                        Preview preview = new Preview.Builder().build();
                        preview.setSurfaceProvider(binding.previewView.getSurfaceProvider());

                        provider.unbindAll();
                        provider.bindToLifecycle(
                                this,
                                CameraSelector.DEFAULT_FRONT_CAMERA,
                                preview,
                                faceService.analyzer());
                        cameraReady = true;
                    } catch (Exception e) {
                        binding.tvCameraHint.setText("Không thể mở camera trên thiết bị này.");
                    }
                },
                ContextCompat.getMainExecutor(this));
    }

    private void captureAndProcess() {
        if (!cameraReady) {
            showErrorBottomSheet(
                    "Camera chưa sẵn sàng. Kiểm tra quyền camera hoặc gửi giải trình.");
            return;
        }
        binding.btnConfirmVerify.setEnabled(false);
        faceService.start(
                new FaceBiometricService.Listener() {
                    public void hint(String message) {
                        runOnUiThread(() -> binding.tvCameraHint.setText(message));
                    }

                    public void complete(FaceBiometricService.FaceAnalysisResult sample) {
                        runOnUiThread(
                                () -> {
                                    if (!sample.livenessPassed) {
                                        binding.btnConfirmVerify.setEnabled(true);
                                        showErrorBottomSheet(sample.message);
                                        return;
                                    }
                                    if (MODE_CHECK_IN.equals(mode)) {
                                        submitCheckIn(sample);
                                        return;
                                    }
                                    if (MODE_TEMP_OUT.equals(mode)) submitAction(sample, null);
                                    else
                                        locationService.getCurrentLocation(
                                                loc -> submitAction(sample, loc));
                                });
                    }
                });
    }

    private final FaceRetry faceRetry = new FaceRetry();

    private void submitAction(
            FaceBiometricService.FaceAnalysisResult sample,
            LocationAntiSpoofService.LocationSnapshot loc) {
        String reason = getIntent().getStringExtra(EXTRA_REASON);
        attendanceRepository.performSessionAction(
                mode,
                reason,
                sample,
                loc,
                new AttendanceRepository.ActionCallback() {
                    @Override
                    public void onSuccess(String message) {
                        runOnUiThread(
                                () -> {
                                    Toast.makeText(
                                                    FaceVerificationActivity.this,
                                                    message,
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                    setResult(RESULT_OK);
                                    finish();
                                });
                    }

                    @Override
                    public void onSavedOffline(String message) {
                        runOnUiThread(
                                () -> {
                                    Toast.makeText(
                                                    FaceVerificationActivity.this,
                                                    message,
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                    setResult(RESULT_OK);
                                    finish();
                                });
                    }

                    @Override
                    public void onFaceMismatch() {
                        runOnUiThread(() -> onError(faceRetry.message(FaceVerificationActivity.this)));
                    }

                    @Override
                    public void onError(String message) {
                        runOnUiThread(
                                () -> {
                                    binding.btnConfirmVerify.setEnabled(true);
                                    showErrorBottomSheet(message);
                                });
                    }
                });
    }

    private void submitCheckIn(FaceBiometricService.FaceAnalysisResult faceResult) {
        WorkShiftEntity shift = checkInShift();

        WifiBssidService.WifiSnapshot wifi = wifiService.collectWifiSnapshot();
        locationService.getCurrentLocation(
                loc ->
                        attendanceRepository.checkIn(
                                shift,
                                loc,
                                faceResult,
                                null,
                                new AttendanceRepository.ActionCallback() {
                                    @Override
                                    public void onSuccess(String message) {
                                        runOnUiThread(
                                                () -> showTicketBottomSheet(wifi.ssid, false));
                                    }

                                    @Override
                                    public void onSavedOffline(String message) {
                                        runOnUiThread(() -> showTicketBottomSheet(wifi.ssid, true));
                                    }

                                    @Override
                                    public void onError(String message) {
                                        runOnUiThread(
                                                () -> {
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

        tvTitle.setText(
                offlineMode
                        ? "Đã lưu trên điện thoại. Chờ máy chủ xác nhận."
                        : "Check-in vào ca thành công");
        tvBadge.setText(
                offlineMode
                        ? "• LƯU TẠM OFFLINE • TỰ ĐỘNG ĐỒNG BỘ"
                        : "• ĐÚNG GIỜ • ĐANG GHI NHẬN HIỆN DIỆN");
        tvEmployee.setText(
                sessionManager.getUserName() + " (" + sessionManager.getUserCode() + ")");
        tvShift.setText(shiftTitle);
        tvTime.setText(
                new SimpleDateFormat("dd/MM/yyyy • HH:mm:ss", Locale.getDefault())
                        .format(new Date()));
        tvWifi.setText((wifiSsid != null ? wifiSsid : "Đã xác thực") + " (Hợp lệ)");
        tvGps.setText(lastGpsSummary);
        String sessId = sessionManager.getActiveSessionId();
        if (sessId == null || sessId.isEmpty()) sessId = sessionManager.getActiveClientSessionId();
        String shortCode =
                (sessId != null && sessId.length() >= 8)
                        ? sessId.substring(0, 8).toUpperCase(Locale.ROOT)
                        : "SESS-LOCAL";
        tvSessionCode.setText("#" + shortCode);

        view.findViewById(R.id.btnTicketDone)
                .setOnClickListener(
                        v -> {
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

        view.findViewById(R.id.btnOpenWifiSettings)
                .setOnClickListener(
                        v -> {
                            dialog.dismiss();
                            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
                        });
        view.findViewById(R.id.btnRetryVerify)
                .setOnClickListener(
                        v -> {
                            dialog.dismiss();
                            previewLocalFactors();
                        });
        dialog.show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (faceService != null) faceService.close();
    }
}
