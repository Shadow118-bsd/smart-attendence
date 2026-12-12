package com.smartattendance.mobile.features.attendance;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.google.gson.Gson;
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
    private boolean ready;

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
        if (checkSelfPermission(android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            registerForActivityResult(
                            new androidx.activity.result.contract.ActivityResultContracts
                                    .RequestPermission(),
                            granted -> {
                                if (granted) openCamera();
                                else hint("Hãy cấp quyền camera để quét mặt.");
                            })
                    .launch(android.Manifest.permission.CAMERA);
        } else openCamera();
        checkStatus(false);
    }

    private void openCamera() {
        var camera = ProcessCameraProvider.getInstance(this);
        camera.addListener(
                () -> {
                    try {
                        Preview preview = new Preview.Builder().build();
                        preview.setSurfaceProvider(ui.previewEnroll.getSurfaceProvider());
                        camera.get()
                                .bindToLifecycle(
                                        this,
                                        CameraSelector.DEFAULT_FRONT_CAMERA,
                                        preview,
                                        scanner.analyzer());
                        ready = true;
                    } catch (Exception e) {
                        hint("Không thể mở camera.");
                    }
                },
                ContextCompat.getMainExecutor(this));
    }

    private void hint(String message) {
        runOnUiThread(() -> ui.tvEnrollInstruction.setText(message));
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
                                session.setFaceEnrolled(true);
                                hint("Đã đăng ký");
                                button("Hoàn tất", this::finish);
                                return;
                            }
                            send(key, pending);
                            return;
                        }
                        if ("ENROLLED".equals(status.status) && !status.reenrollmentApproved) {
                            session.setFaceEnrolled(true);
                            hint("Đã đăng ký");
                            button("Hoàn tất", this::finish);
                            return;
                        }
                        if (!"NOT_ENROLLED".equals(status.status) && !status.reenrollmentApproved) {
                            hint("Cần quản lý duyệt quyền đăng ký lại.");
                            button("Kiểm tra lại", () -> checkStatus(false));
                            return;
                        }
                        runOnUiThread(
                                () -> {
                                    if (begin && ready) scan(key, status.reenrollmentApproved);
                                    else button("Bắt đầu quét", () -> checkStatus(true));
                                });
                    } catch (Exception e) {
                        hint("Chưa xác nhận được hồ sơ. Kết nối lại để tiếp tục.");
                        button("Thử lại", () -> checkStatus(true));
                    }
                });
    }

    private void scan(String key, boolean replacement) {
        scanner.start(
                new FaceBiometricService.Listener() {
                    public void hint(String text) {
                        FaceEnrollmentActivity.this.hint(text);
                    }

                    public void complete(FaceBiometricService.FaceAnalysisResult sample) {
                        if (!sample.livenessPassed) {
                            hint(sample.message);
                            button("Quét lại", () -> checkStatus(true));
                            return;
                        }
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
                });
    }

    private void send(String key, Pending pending) throws Exception {
        var res = api.enrollFace(pending.requestId, pending.body).execute();
        if (res.isSuccessful()
                && res.body() != null
                && res.body().data != null
                && "ACTIVE".equals(res.body().data.status)) {
            session.savePending(key, null);
            session.setFaceEnrolled(true);
            hint("Đã đăng ký");
            button("Hoàn tất", this::finish);
        } else if (res.code() == 409 || res.code() == 422) {
            session.savePending(key, null);
            hint("Máy chủ từ chối mẫu. Kiểm tra lại hồ sơ.");
            button("Kiểm tra lại", () -> checkStatus(false));
        } else throw new java.io.IOException();
    }

    @Override
    protected void onDestroy() {
        scanner.close();
        io.shutdown();
        super.onDestroy();
    }
}
