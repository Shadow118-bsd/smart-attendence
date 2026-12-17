package com.smartattendance.mobile.features.attendance;

import android.Manifest;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.google.gson.Gson;
import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.FaceBiometricService;
import com.smartattendance.mobile.core.evidence.SignedFace;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ScreenCheckInBinding;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Implements: FR-002, BR-002 and TC-009. The PA4 scan produces evidence for ENROLL only.
public class FaceEnrollmentActivity extends AppCompatActivity {
    private enum Mode { FIRST, REPLACEMENT }

    // Serialize pending enrollment changes even if the activity is recreated during a request.
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Gson gson = new Gson();
    private ScreenCheckInBinding ui;
    private CheckInGuidance guidance;
    private FaceBiometricService scanner;
    private SecureSessionManager session;
    private Slice1Api api;
    private String owner;
    private int scanGeneration;
    private boolean visible, scanning, busy;
    private Mode mode = Mode.FIRST;
    private ProcessCameraProvider provider;
    private Preview preview;
    private ImageAnalysis analysis;

    private final androidx.activity.result.ActivityResultLauncher<String> permission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (isFinishing() || isDestroyed()) return;
                if (granted) checkStatus(mode);
                else message("!", R.string.face_pa4_camera_required, getString(R.string.face_pa4_camera_help),
                        R.string.ci_retry, this::requestScan);
            });

    // Field names match encrypted samples created by earlier versions.
    private static final class Pending {
        String requestId;
        boolean replacement;
        Slice1Api.FaceEnrollRequest body;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = ScreenCheckInBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        getWindow().setBackgroundDrawableResource(R.color.check_in_surface);
        getWindow().setStatusBarColor(getColor(R.color.check_in_surface));
        WindowCompat.getInsetsController(getWindow(), ui.getRoot()).setAppearanceLightStatusBars(false);
        ui.factors.setVisibility(View.GONE);
        ui.ticket.setVisibility(View.GONE);
        ui.enrollmentMessage.setVisibility(View.VISIBLE);
        guidance = new CheckInGuidance(ui);
        scanner = new FaceBiometricService(this);
        session = new SecureSessionManager(this);
        api = ApiClient.createSlice1Api(this, session, ApiClient.DEFAULT_BASE_URL);
        try {
            owner = session.pendingKey();
        } catch (Exception unavailable) {
            accountChanged();
            return;
        }
        checkStatus(null);
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
    }

    private boolean sameOwner() {
        try {
            return owner != null && owner.equals(session.pendingKey());
        } catch (Exception unavailable) {
            return false;
        }
    }

    private void deliver(Runnable update) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            busy = false;
            if (sameOwner()) update.run();
            else accountChanged();
        });
    }

    private void accountChanged() {
        stopScan();
        message("!", R.string.ci_device, getString(R.string.ci_login),
                R.string.face_enroll_complete, this::finish);
    }

    private void checkStatus(Mode requested) {
        if (busy) return;
        int generation = scanGeneration;
        loading(R.string.face_enroll_checking);
        IO.execute(() -> {
            try {
                if (!sameOwner()) {
                    deliver(this::accountChanged);
                    return;
                }
                String stored = session.pending(owner);
                if (stored != null) {
                    Pending pending = gson.fromJson(stored, Pending.class);
                    // Replay the saved request before reading status: ENROLLED could still be the old sample.
                    send(pending);
                    return;
                }
                var response = api.faceStatus().execute();
                if (!response.isSuccessful() || response.body() == null || !response.body().success
                        || response.body().data == null) throw new java.io.IOException();
                var status = response.body().data;
                deliver(() -> {
                    boolean existing = "ENROLLED".equals(status.status);
                    boolean needsReplacement = "REENROLLMENT_REQUIRED".equals(status.status);
                    if (existing || needsReplacement) {
                        if (!status.reenrollmentApproved) {
                            mode = needsReplacement ? Mode.REPLACEMENT : Mode.FIRST;
                            message(existing ? "✓" : "◷",
                                    existing ? R.string.face_enroll_registered : R.string.face_pa4_needs_approval,
                                    existing ? getString(R.string.face_enroll_saved) : "",
                                    existing ? R.string.face_enroll_complete : R.string.face_pa4_check_again,
                                    existing ? this::finish : () -> checkStatus(null));
                            return;
                        }
                        mode = Mode.REPLACEMENT;
                    } else if ("NOT_ENROLLED".equals(status.status)) {
                        mode = Mode.FIRST;
                    } else {
                        unavailable();
                        return;
                    }
                    if (requested == mode && visible && generation == scanGeneration) openScan();
                    else prepare(mode);
                });
            } catch (Exception failure) {
                deliver(this::unavailable);
            }
        });
    }

    private void unavailable() {
        message("!", R.string.face_pa4_status_error, getString(R.string.face_pa4_check_connection),
                R.string.face_pa4_check_again, () -> checkStatus(null));
    }

    private void prepare(Mode prepared) {
        mode = prepared;
        String detail = getString(R.string.face_enroll_prepare) + "\n\n"
                + getString(mode == Mode.REPLACEMENT ? R.string.face_pa4_approved : R.string.face_enroll_privacy);
        message("◎", R.string.face_pa4_prepare, detail, R.string.face_pa4_start, this::requestScan);
    }

    private void requestScan() {
        if (!sameOwner()) {
            accountChanged();
        } else if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.CAMERA);
        } else {
            checkStatus(mode);
        }
    }

    private void openScan() {
        int generation = ++scanGeneration;
        scanning = true;
        ui.result.setVisibility(View.GONE);
        ui.camera.setVisibility(View.VISIBLE);
        ui.instruction.setVisibility(View.VISIBLE);
        ui.hint.setVisibility(View.VISIBLE);
        guidance.render(0, "", false, false, FaceBiometricService.Guidance.STANDARD, 0);
        action(R.string.ci_cancel, this::cancelScan, false);
        ui.back.setOnClickListener(view -> cancelScan());

        var future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (!scanActive(generation)) return;
            if (!sameOwner()) {
                accountChanged();
                return;
            }
            try {
                provider = future.get();
                preview = new Preview.Builder().build();
                preview.setSurfaceProvider(ui.preview.getSurfaceProvider());
                analysis = scanner.analyzer();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis);
                scan(generation);
            } catch (Exception failure) {
                showScanError(getString(R.string.ci_again));
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private boolean scanActive(int generation) {
        return visible && scanning && generation == scanGeneration && !isFinishing() && !isDestroyed();
    }

    private void scan(int generation) {
        scanner.startEnrollment(new FaceBiometricService.Listener() {
            @Override public void hint(String text) {
                progress(0, text, false, false, FaceBiometricService.Guidance.STANDARD, 0);
            }

            @Override public void progress(int step, String text, boolean warning, boolean help,
                    FaceBiometricService.Guidance state, int eyes) {
                runOnUiThread(() -> {
                    if (scanActive(generation)) guidance.render(step, text, warning, help, state, eyes);
                });
            }

            @Override public void complete(FaceBiometricService.FaceAnalysisResult sample) {
                runOnUiThread(() -> {
                    if (!scanActive(generation)) return;
                    if (!sample.livenessPassed) {
                        showScanError(sample.message);
                        return;
                    }
                    stopScan();
                    submit(sample, mode == Mode.REPLACEMENT);
                });
            }
        }, mode == Mode.REPLACEMENT);
    }

    private void showScanError(String detail) {
        stopScan();
        message("!", R.string.ci_failed, detail, R.string.ci_retry, this::requestScan);
    }

    private void cancelScan() {
        stopScan();
        message("‹", R.string.face_pa4_cancelled,
                mode == Mode.REPLACEMENT ? getString(R.string.face_pa4_preserved) : "",
                R.string.face_pa4_start, this::requestScan);
    }

    private void stopScan() {
        scanGeneration++;
        scanning = false;
        scanner.cancel();
        if (analysis != null) {
            analysis.clearAnalyzer();
            provider.unbind(preview, analysis);
            analysis = null;
            preview = null;
        }
    }

    private void submit(FaceBiometricService.FaceAnalysisResult sample, boolean replacement) {
        loading(R.string.face_pa4_saving);
        IO.execute(() -> {
            try {
                if (!sameOwner()) {
                    deliver(this::accountChanged);
                    return;
                }
                String stored = session.pending(owner);
                if (stored != null) {
                    send(gson.fromJson(stored, Pending.class));
                    return;
                }
                var pending = new Pending();
                pending.replacement = replacement;
                pending.requestId = UUID.randomUUID().toString();
                pending.body = new Slice1Api.FaceEnrollRequest(
                        SignedFace.sign(session, "ENROLL", pending.requestId, sample));
                if (!sameOwner()) {
                    deliver(this::accountChanged);
                    return;
                }
                session.savePending(owner, gson.toJson(pending));
                send(pending);
            } catch (Exception failure) {
                deliver(() -> saveError(replacement));
            }
        });
    }

    private void send(Pending pending) {
        if (pending == null || pending.requestId == null || pending.body == null) {
            deliver(this::unavailable);
            return;
        }
        try {
            if (!sameOwner()) {
                deliver(this::accountChanged);
                return;
            }
            var response = api.enrollFace(pending.requestId, pending.body).execute();
            if (!sameOwner()) {
                deliver(this::accountChanged);
                return;
            }
            var body = response.body();
            if (response.isSuccessful() && body != null && body.success && body.data != null
                    && "ACTIVE".equals(body.data.status)) {
                session.savePending(owner, null);
                deliver(() -> {
                    session.setFaceEnrolled(true);
                    mode = pending.replacement ? Mode.REPLACEMENT : Mode.FIRST;
                    message("✓", pending.replacement ? R.string.face_pa4_replaced : R.string.face_pa4_enrolled,
                            getString(pending.replacement ? R.string.face_pa4_replaced_detail : R.string.face_enroll_saved),
                            R.string.face_enroll_complete, this::finish);
                });
                return;
            }
            if (response.code() == 400 || response.code() == 403
                    || response.code() == 409 || response.code() == 422) {
                session.savePending(owner, null);
                deliver(() -> saveError(pending.replacement));
                return;
            }
        } catch (Exception retryable) {
            // Keep the original UUID and signed sample for replay.
        }
        deliver(() -> {
            mode = pending.replacement ? Mode.REPLACEMENT : Mode.FIRST;
            message("◷", R.string.face_pa4_pending, getString(R.string.face_pa4_pending_detail),
                    R.string.face_pa4_retry_send, () -> {
                        loading(R.string.face_pa4_retrying);
                        IO.execute(() -> send(pending));
                    });
        });
    }

    private void saveError(boolean replacement) {
        mode = replacement ? Mode.REPLACEMENT : Mode.FIRST;
        message("!", R.string.face_pa4_save_error,
                getString(R.string.face_pa4_save_error_detail),
                R.string.face_pa4_check_again, () -> checkStatus(null));
    }

    private void loading(int heading) {
        busy = true;
        message("", heading, "", R.string.face_enroll_saving, null);
    }

    private void message(String symbol, int heading, String detail, int label, Runnable callback) {
        ui.title.setText(mode == Mode.REPLACEMENT ? R.string.face_pa4_replace_title : R.string.face_pa4_title);
        ui.step.setText("");
        ui.camera.setVisibility(View.GONE);
        ui.instruction.setVisibility(View.GONE);
        ui.hint.setVisibility(View.GONE);
        ui.result.setVisibility(View.VISIBLE);
        ui.spinner.setVisibility(busy ? View.VISIBLE : View.GONE);
        ui.symbol.setText(symbol);
        ui.enrollmentHeading.setText(heading);
        ui.enrollmentDetail.setText(detail);
        ui.enrollmentDetail.setVisibility(detail.isEmpty() ? View.GONE : View.VISIBLE);
        ui.back.setEnabled(!busy);
        ui.back.setOnClickListener(view -> finish());
        action(label, callback, true);
    }

    private void action(int label, Runnable callback, boolean primary) {
        ui.back.setEnabled(!busy);
        ui.action.setText(label);
        ui.action.setEnabled(callback != null);
        ui.action.setOnClickListener(callback == null ? null : view -> callback.run());
        ui.action.setBackgroundTintList(primary ? ColorStateList.valueOf(getColor(R.color.check_in_mint)) : null);
        ui.action.setTextColor(getColor(primary ? R.color.check_in_surface : android.R.color.white));
    }

    @Override protected void onStop() {
        visible = false;
        if (scanning) cancelScan();
        else scanGeneration++;
        super.onStop();
    }

    @Override protected void onDestroy() {
        stopScan();
        scanner.close();
        super.onDestroy();
    }
}
