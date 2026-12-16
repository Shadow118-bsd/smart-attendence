package com.smartattendance.mobile.features.attendance;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.google.gson.Gson;
import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.*;
import com.smartattendance.mobile.core.network.*;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityFaceEnrollmentBinding;

import java.util.UUID;
import java.util.concurrent.*;

public class FaceEnrollmentActivity extends AppCompatActivity {
    private ActivityFaceEnrollmentBinding ui;
    private FaceBiometricService scanner;
    private SecureSessionManager session;
    private Slice1Api api;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private boolean ready, scanning, opening;
    private int generation;
    private String waitingKey;
    private boolean waitingReplacement;
    private final androidx.activity.result.ActivityResultLauncher<String> permission =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    granted -> {
                        if (granted) openCamera();
                        else cameraError("Hãy cấp quyền camera để quét mặt.");
                    });

    private static final class Pending {
        String requestId;
        boolean replacement;
        Slice1Api.FaceEnrollRequest body;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ActivityFaceEnrollmentBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        ui.btnBackEnroll.setOnClickListener(v -> finish());
        scanner = new FaceBiometricService(this);
        session = new SecureSessionManager(this);
        api = ApiClient.createSlice1Api(this, session, ApiClient.DEFAULT_BASE_URL);
        checkStatus(false);
    }

    private void cameraError(String message) {
        opening = false;
        waitingKey = null;
        hint(message);
        button("Thử lại", () -> checkStatus(true));
    }

    private void openCamera() {
        if (opening || ready) return;
        opening = true;
        var camera = ProcessCameraProvider.getInstance(this);
        camera.addListener(
                () -> {
                    try {
                        if (isFinishing() || isDestroyed()) return;
                        Preview preview = new Preview.Builder().build();
                        preview.setSurfaceProvider(ui.previewEnroll.getSurfaceProvider());
                        camera.get()
                                .bindToLifecycle(
                                        this,
                                        CameraSelector.DEFAULT_FRONT_CAMERA,
                                        preview,
                                        scanner.analyzer());
                        opening = false;
                        ready = true;
                        if (waitingKey != null) scan(waitingKey, waitingReplacement);
                    } catch (Exception e) {
                        cameraError("Không thể mở camera.");
                    }
                },
                ContextCompat.getMainExecutor(this));
    }

    private void hint(String message) {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            if (!scanning) {
                resetProgress();
            }
            ui.tvEnrollInstruction.setText(message);
        });
    }

    private void registered() {
        session.setFaceEnrolled(true);
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            ui.scanSteps.setVisibility(android.view.View.GONE);
            ui.eyeProgress.setVisibility(android.view.View.GONE);
            ui.tvEnrollInstruction.setText(R.string.face_enroll_registered);
            ui.tvEnrollStepPill.setText(R.string.face_enroll_complete);
            ui.scanHelp.setText(R.string.face_enroll_saved);
            ui.faceOval.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF34D399));
            button(getString(R.string.face_enroll_complete), this::finish);
        });
    }

    private void button(String label, Runnable action) {
        runOnUiThread(
                () -> {
                    if (isDestroyed() || isFinishing()) return;
                    ui.btnCaptureNextAngle.setText(label);
                    ui.btnCaptureNextAngle.setEnabled(true);
                    ui.btnCaptureNextAngle.setOnClickListener(v -> action.run());
                });
    }

    private void checkStatus(boolean begin) {
        final int current = generation;
        ui.btnCaptureNextAngle.setEnabled(false);
        io.execute(
                () -> {
                    try {
                        String key = session.pendingKey();
                        String stored = session.pending(key);
                        var response = api.faceStatus().execute();
                        if (!response.isSuccessful()
                                || response.body() == null
                                || response.body().data == null) throw new java.io.IOException();
                        var status = response.body().data;
                        if (stored != null) {
                            Pending pending = new Gson().fromJson(stored, Pending.class);
                            if (!pending.replacement && "ENROLLED".equals(status.status)) {
                                session.savePending(key, null);
                                registered();
                                return;
                            }
                            send(key, pending);
                            return;
                        }
                        if ("ENROLLED".equals(status.status) && !status.reenrollmentApproved) {
                            registered();
                            return;
                        }
                        if (!"NOT_ENROLLED".equals(status.status) && !status.reenrollmentApproved) {
                            hint("Cần quản lý duyệt quyền đăng ký lại.");
                            button("Kiểm tra lại", () -> checkStatus(false));
                            return;
                        }
                        runOnUiThread(
                                () -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    if (!status.reenrollmentApproved) {
                                        ui.tvEnrollInstruction.setTextSize(20);
                                        ui.scanHelp.setTextSize(16);
                                        ui.scanHelp.setText(R.string.face_enroll_first_prepare);
                                    }
                                    boolean granted = checkSelfPermission(android.Manifest.permission.CAMERA)
                                            == android.content.pm.PackageManager.PERMISSION_GRANTED;
                                    if (!begin || current != generation) {
                                        button("Bắt đầu quét", () -> checkStatus(true));
                                        if (granted) openCamera();
                                    } else if (ready && granted) {
                                        scan(key, status.reenrollmentApproved);
                                    } else {
                                        waitingKey = key;
                                        waitingReplacement = status.reenrollmentApproved;
                                        if (granted) openCamera();
                                        else permission.launch(android.Manifest.permission.CAMERA);
                                    }
                                });
                    } catch (Exception e) {
                        hint("Chưa xác nhận được hồ sơ. Kết nối lại để tiếp tục.");
                        button("Thử lại", () -> checkStatus(true));
                    }
                });
    }

    private void scan(String key, boolean replacement) {
        waitingKey = null;
        int current = ++generation;
        scanning = true;
        if (!replacement) ui.privacyBanner.setVisibility(android.view.View.GONE);
        button("Hủy", this::finish);
        scanner.startEnrollment(
                new FaceBiometricService.Listener() {
                    public void hint(String text) {
                        FaceEnrollmentActivity.this.hint(text);
                    }

                    @Override
                    public void progress(int step, String message, boolean warning, boolean help,
                            FaceBiometricService.Guidance guidance, int eyeProgress) {
                        runOnUiThread(() -> {
                            if (current != generation || !scanning || isFinishing()) return;
                            showStep(step, message, warning, help, guidance);
                            if (!replacement && step == 4) {
                                ui.eyeProgress.setProgress(eyeProgress);
                                ui.eyeProgress.setVisibility(android.view.View.VISIBLE);
                            }
                        });
                    }

                    public void complete(FaceBiometricService.FaceAnalysisResult sample) {
                        runOnUiThread(() -> {
                            if (current != generation || !scanning || isFinishing()) return;
                            scanning = false;
                            if (!sample.livenessPassed) {
                                hint(sample.message);
                                button(replacement ? "Quét lại" : "Thử lại", () -> checkStatus(true));
                                return;
                            }
                            showStep(5, "Đang lưu khuôn mặt…", false, false, FaceBiometricService.Guidance.STANDARD);
                            ui.btnCaptureNextAngle.setEnabled(false);
                            ui.btnCaptureNextAngle.setText(R.string.face_enroll_saving);
                            submit(key, replacement, sample);
                        });
                    }
                }, replacement);
    }

    private void showStep(int step, String message, boolean warning, boolean help,
            FaceBiometricService.Guidance guidance) {
        ui.scanSteps.setVisibility(step == 0 ? android.view.View.GONE : android.view.View.VISIBLE);
        if (step != 4) ui.eyeProgress.setVisibility(android.view.View.GONE);
        ui.tvEnrollStepPill.setText(step == 0 ? getString(R.string.face_enroll_ready)
                : step == 5 ? getString(R.string.face_enroll_saving_title)
                : getString(R.string.face_enroll_step, step));
        ui.tvEnrollInstruction.setText(message);
        int accent = warning ? 0xFFFFB74D : step == 5 ? 0xFF34D399 : 0xFF60A5FA;
        ui.faceOval.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
        for (int i = 0; i < ui.scanSteps.getChildCount(); i++) {
            int color = i + 1 < step ? 0xFF0F766E : i + 1 == step ? accent : 0xFFE4E4E7;
            ui.scanSteps.getChildAt(i).setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
        }
        int detail = switch (guidance) {
            case RESTART -> R.string.face_enroll_restart;
            case HOLD_EYES -> R.string.face_enroll_hold_eyes;
            case OPEN_EYES -> R.string.face_enroll_open_eyes;
            case UNCLEAR_EYES -> R.string.face_enroll_unclear_eyes;
            case SLOW_CAMERA -> R.string.face_enroll_slow_camera;
            case BACKGROUND -> R.string.face_enroll_background;
            case MULTIPLE -> R.string.face_enroll_multiple;
            case STANDARD -> step == 5 ? R.string.face_enroll_done : help
                    ? R.string.face_enroll_help : step == 0 ? R.string.face_enroll_align
                    : R.string.face_enroll_steady;
        };
        ui.scanHelp.setText(detail);
    }

    private void resetProgress() {
        ui.eyeProgress.setVisibility(android.view.View.GONE);
        ui.privacyBanner.setVisibility(android.view.View.VISIBLE);
        ui.scanSteps.setVisibility(android.view.View.GONE);
        ui.tvEnrollStepPill.setText(R.string.face_enroll_ready);
        ui.faceOval.setBackgroundTintList(null);
        ui.scanHelp.setText(R.string.face_enroll_prepare);
    }

    private void submit(String key, boolean replacement, FaceBiometricService.FaceAnalysisResult sample) {
        io.execute(
                () -> {
                    try {
                        if (!key.equals(session.pendingKey()))
                            throw new IllegalStateException();
                        Pending pending = new Pending();
                        pending.replacement = replacement;
                        pending.requestId = UUID.randomUUID().toString();
                        pending.body =
                                new Slice1Api.FaceEnrollRequest(
                                        SignedFace.sign(
                                                session,
                                                "ENROLL",
                                                pending.requestId,
                                                sample));
                        session.savePending(key, new Gson().toJson(pending));
                        send(key, pending);
                    } catch (Exception e) {
                        hint("Chưa thể xác nhận đăng ký.");
                        button("Thử lại", () -> checkStatus(true));
                    }
                });
    }

    private void send(String key, Pending pending) throws Exception {
        var res = api.enrollFace(pending.requestId, pending.body).execute();
        if (res.isSuccessful()
                && res.body() != null
                && res.body().data != null
                && "ACTIVE".equals(res.body().data.status)) {
            session.savePending(key, null);
            registered();
        } else if (res.code() == 409 || res.code() == 422) {
            session.savePending(key, null);
            hint("Máy chủ từ chối mẫu. Kiểm tra lại hồ sơ.");
            button("Kiểm tra lại", () -> checkStatus(false));
        } else throw new java.io.IOException();
    }

    @Override
    protected void onStop() {
        generation++;
        scanner.cancel();
        if (scanning || waitingKey != null) {
            waitingKey = null;
            scanning = false;
            resetProgress();
            hint("Lượt quét đã tạm dừng");
            button("Bắt đầu quét", () -> checkStatus(true));
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        generation++;
        scanner.close();
        io.shutdown();
        super.onDestroy();
    }
}
