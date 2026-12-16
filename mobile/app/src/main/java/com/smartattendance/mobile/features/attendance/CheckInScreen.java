package com.smartattendance.mobile.features.attendance;

import static com.smartattendance.mobile.features.attendance.FaceVerificationActivity.*;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.FaceBiometricService;
import com.smartattendance.mobile.core.evidence.LocationAntiSpoofService;
import com.smartattendance.mobile.core.evidence.MultiBranchAttendanceVerifier;
import com.smartattendance.mobile.core.evidence.WifiBssidService;
import com.smartattendance.mobile.core.local.WorkShiftEntity;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ScreenCheckInBinding;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

// Implements: FR-004 / BR-001. Only the explicit Home check-in action starts this screen.
final class CheckInScreen implements DefaultLifecycleObserver {
    private final FaceVerificationActivity host;
    private final ScreenCheckInBinding ui;
    private final CheckInGuidance instructions;
    private final CheckInFlow flow = new CheckInFlow();
    private final SecureSessionManager session;
    private final FaceBiometricService face;
    private final WifiBssidService wifi;
    private final LocationAntiSpoofService location;
    private final AttendanceRepository repository;
    private final String owner;
    private final Slice1Api.BranchDto branch;
    private final WorkShiftEntity shift;
    private ProcessCameraProvider provider;
    private Preview preview;
    private ImageAnalysis analysis;
    private boolean resumed, pendingStart, wifiPassed, gpsPassed;

    CheckInScreen(FaceVerificationActivity host) {
        this.host = host;
        ui = ScreenCheckInBinding.inflate(host.getLayoutInflater());
        instructions = new CheckInGuidance(ui);
        host.getWindow().setBackgroundDrawableResource(R.color.check_in_surface);
        host.getWindow().setStatusBarColor(host.getColor(R.color.check_in_surface));
        host.setContentView(ui.getRoot());
        androidx.core.view.WindowCompat.getInsetsController(host.getWindow(), ui.getRoot())
                .setAppearanceLightStatusBars(false);
        session = new SecureSessionManager(host);
        owner = session.queueOwner();
        Intent intent = host.getIntent();
        String shiftId = intent.getStringExtra(EXTRA_SHIFT_ID);
        String branchId = intent.getStringExtra(EXTRA_BRANCH_ID);
        String title = intent.getStringExtra(EXTRA_SHIFT_TITLE);
        branch = session.resolveBranch(branchId);
        shift = TextUtils.isEmpty(shiftId) || TextUtils.isEmpty(branchId) || branch == null
                || !branchId.equals(branch.id) ? null
                : new WorkShiftEntity(shiftId, branchId, title == null ? "" : title,
                        "", "", false, "NONE", true, "SCHEDULED");
        face = new FaceBiometricService(host);
        wifi = new WifiBssidService(host);
        location = new LocationAntiSpoofService(host);
        repository = new AttendanceRepository(host,
                ApiClient.createSlice2Api(host, session, ApiClient.DEFAULT_BASE_URL), session);
        host.getLifecycle().addObserver(this);
        ui.back.setOnClickListener(v -> host.finish());
        ui.action.setOnClickListener(v -> host.finish());
        ui.factors.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (b != ob && flow.canRestart()) ui.overlay.update(0, "", false, b);
        });
        var request = host.registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(), ignored -> {
                    if (permitted()) scheduleStart();
                    else permissionError();
                });
        if (!eligible()) return;
        if (permitted()) scheduleStart();
        else request.launch(new String[]{Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION});
    }

    private boolean permitted() {
        return host.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                && host.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
    }

    private void permissionError() {
        error(R.string.ci_access, R.string.ci_permission, false);
        ui.action.setText(R.string.ci_settings);
        ui.action.setOnClickListener(v -> {
            pendingStart = true;
            host.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + host.getPackageName())));
        });
    }

    private boolean eligible() {
        if (shift == null) error(R.string.ci_no_shift, R.string.ci_select, false);
        else if (owner == null || !owner.equals(session.queueOwner()))
            error(R.string.ci_device, R.string.ci_login, false);
        else if (!TextUtils.isEmpty(session.getActiveSessionId())
                || !TextUtils.isEmpty(session.getActiveClientSessionId()))
            error(R.string.ci_busy, R.string.ci_session, false);
        else return true;
        return false;
    }

    @Override public void onResume(LifecycleOwner lifecycle) {
        resumed = true;
        if (pendingStart) scheduleStart();
    }

    @Override public void onPause(LifecycleOwner lifecycle) {
        resumed = false;
        if (!flow.submitted() && !flow.canRestart()) {
            stopCamera();
            pendingStart = true;
        }
    }

    @Override public void onDestroy(LifecycleOwner lifecycle) {
        stopCamera();
        face.close();
    }

    private boolean visible() {
        return resumed && !host.isFinishing() && !host.isDestroyed();
    }

    private void stopCamera() {
        flow.cancel();
        face.cancel();
        ui.overlay.update(0, "", false, ui.factors.getHeight());
        releasePreview();
    }

    private void releasePreview() {
        if (provider != null && analysis != null) {
            analysis.clearAnalyzer();
            provider.unbind(preview, analysis);
            analysis = null;
        }
    }

    private void scheduleStart() {
        pendingStart = !resumed;
        if (!visible() || !flow.canRestart() || !eligible()) return;
        if (!permitted()) {
            permissionError();
            return;
        }
        int token = flow.begin();
        wifiPassed = gpsPassed = false;
        ui.result.setVisibility(View.GONE);
        ui.camera.setVisibility(View.VISIBLE);
        ui.eyes.setVisibility(View.GONE);
        ui.step.setText("");
        ui.action.setText(R.string.ci_cancel);
        ui.action.setOnClickListener(v -> host.finish());
        pill(ui.wifi, R.string.ci_wifi, null);
        pill(ui.gps, R.string.ci_location, null);
        instructions.guide(host.getString(R.string.ci_setup), host.getString(R.string.ci_check), false);
        var future = ProcessCameraProvider.getInstance(host);
        future.addListener(() -> {
            if (!visible() || !flow.checking(token)) return;
            try {
                provider = future.get();
                preview = new Preview.Builder().build();
                preview.setSurfaceProvider(ui.preview.getSurfaceProvider());
                analysis = face.analyzer();
                provider.bindToLifecycle(host, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis);
                startIfReady(token);
            } catch (Exception unavailable) {
                error(R.string.ci_camera, R.string.ci_again, true);
            }
        }, ContextCompat.getMainExecutor(host));
        location.getCurrentLocation(loc -> host.runOnUiThread(() -> {
            if (!visible() || !flow.checking(token)) return;
            if (checkFactors(loc)) startIfReady(token);
        }));
    }

    private void pill(TextView view, int name, Boolean passed) {
        String mark = passed == null ? "…" : passed ? "✓" : "!";
        view.setText(host.getString(R.string.ci_pill, mark, host.getString(name)));
        view.setTextColor(host.getColor(Boolean.FALSE.equals(passed)
                ? R.color.check_in_alert : R.color.check_in_mint));
    }

    private boolean checkFactors(LocationAntiSpoofService.LocationSnapshot loc) {
        var network = wifi.collectWifiSnapshot();
        // No biometric claim during preflight. Only the two independent local results are used.
        var result = MultiBranchAttendanceVerifier.verifyForBranch(branch, false,
                network.connected, network.bssid, loc.latitude, loc.longitude, loc.isMock, false, false);
        wifiPassed = result.wifiPassed;
        gpsPassed = result.gpsPassed;
        pill(ui.wifi, R.string.ci_wifi, wifiPassed);
        pill(ui.gps, R.string.ci_location, result.gpsPassed);
        if (!result.wifiPassed) error(R.string.ci_network, R.string.ci_connect, true);
        else if (!result.gpsPassed) {
            int cause = loc.isMock ? R.string.ci_mock
                    : loc.latitude == 0 && loc.longitude == 0 ? R.string.ci_unknown : R.string.ci_outside;
            error(cause, R.string.ci_gps, true);
        } else return true;
        return false;
    }

    private void startIfReady(int token) {
        if (!flow.start(token, analysis != null, wifiPassed, gpsPassed)) return;
        face.startCheckIn(new FaceBiometricService.Listener() {
            @Override public void hint(String text) {
                progress(0, text, false, false, FaceBiometricService.Guidance.STANDARD, 0);
            }

            @Override public void progress(int step, String message, boolean warning, boolean help,
                    FaceBiometricService.Guidance guidance, int eyes) {
                host.runOnUiThread(() -> {
                    if (!visible() || !flow.scanning(token)) return;
                    instructions.render(step, message, warning, help, guidance, eyes);
                });
            }

            @Override public void complete(FaceBiometricService.FaceAnalysisResult sample) {
                host.runOnUiThread(() -> {
                    if (!visible() || !flow.scanning(token)) return;
                    if (!sample.livenessPassed) {
                        failure(sample.message, true);
                        return;
                    }
                    releasePreview();
                    ui.eyes.setVisibility(View.GONE);
                    instructions.guide(host.getString(R.string.ci_check), "", false);
                    location.getCurrentLocation(loc -> host.runOnUiThread(() -> {
                        if (!visible() || !flow.scanning(token) || !eligible()
                                || !checkFactors(loc) || !flow.submit(token)) return;
                        send(loc, sample);
                    }));
                });
            }
        });
    }

    private void error(int heading, int hint, boolean retry) {
        showError(host.getString(heading), host.getString(hint), retry);
    }

    private void failure(String message, boolean retry) {
        showError(host.getString(R.string.ci_failed), message, retry);
    }

    private void showError(String title, String detail, boolean retry) {
        stopCamera();
        ui.step.setText("");
        ui.eyes.setVisibility(View.GONE);
        ui.overlay.update(0, "", true, ui.factors.getHeight());
        instructions.guide(title, detail, true);
        ui.action.setVisibility(View.VISIBLE);
        ui.action.setText(retry ? R.string.ci_retry : R.string.ci_done);
        ui.action.setOnClickListener(v -> {
            if (retry) scheduleStart();
            else host.finish();
        });
    }

    private void send(LocationAntiSpoofService.LocationSnapshot loc,
            FaceBiometricService.FaceAnalysisResult sample) {
        ui.camera.setVisibility(View.GONE);
        ui.step.setText("");
        ui.action.setVisibility(View.GONE);
        ui.back.setVisibility(View.INVISIBLE);
        ui.result.setVisibility(View.VISIBLE);
        ui.ticket.setVisibility(View.GONE);
        instructions.guide(host.getString(R.string.ci_sending), host.getString(R.string.ci_wait), false);
        repository.checkIn(shift, loc, sample, null, new AttendanceRepository.ActionCallback() {
            @Override public void onSuccess(String message) {
                receipt(false);
            }

            @Override public void onSavedOffline(String message) {
                receipt(true);
            }

            @Override public void onError(String message) {
                host.runOnUiThread(() -> {
                    if (host.isFinishing() || host.isDestroyed()) return;
                    ui.spinner.setVisibility(View.GONE);
                    ui.back.setVisibility(View.VISIBLE);
                    ui.symbol.setTextColor(host.getColor(R.color.check_in_alert));
                    ui.symbol.setText("!");
                    failure(message, false);
                });
            }

            private void receipt(boolean pending) {
                host.runOnUiThread(() -> {
                    if (host.isFinishing() || host.isDestroyed()) return;
                    ui.spinner.setVisibility(View.GONE);
                    ui.symbol.setText(pending ? "◷" : "✓");
                    ui.back.setVisibility(View.VISIBLE);
                    ui.action.setVisibility(View.VISIBLE);
                    ui.action.setText(R.string.ci_done);
                    ui.action.setOnClickListener(v -> host.finish());
                    if (pending) {
                        instructions.guide(host.getString(R.string.ci_pending), host.getString(R.string.ci_saved), false);
                        return;
                    }
                    ui.title.setText(R.string.ci_receipt);
                    ui.ticket.setVisibility(View.VISIBLE);
                    ui.time.setText(DateTimeFormatter.ofPattern("HH:mm")
                            .withZone(ZoneId.systemDefault()).format(sample.capturedAt));
                    ui.details.setText(host.getString(R.string.ci_details, shift.title, branch.name));
                    instructions.guide(host.getString(R.string.ci_success), host.getString(R.string.ci_recorded), false);
                });
            }
        });
    }
}
