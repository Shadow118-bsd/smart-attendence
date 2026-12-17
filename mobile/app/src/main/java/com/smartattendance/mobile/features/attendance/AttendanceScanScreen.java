package com.smartattendance.mobile.features.attendance;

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

// Implements: FR-004 / BR-001. Shared camera and guidance for entering and leaving a shift.
final class AttendanceScanScreen implements DefaultLifecycleObserver {
    private final FaceVerificationActivity host;
    private final ScreenCheckInBinding ui;
    private final CheckInGuidance instructions;
    private final CheckInFlow flow;
    private final AttendanceScanMode mode;
    private final String reason;
    private final SecureSessionManager session;
    private final FaceBiometricService face;
    private final WifiBssidService wifi;
    private final LocationAntiSpoofService location;
    private final AttendanceRepository repository;
    private final String owner;
    private final Slice1Api.BranchDto branch;
    private final WorkShiftEntity shift;
    private final CheckOutSession selected;
    private ProcessCameraProvider provider;
    private Preview preview;
    private ImageAnalysis analysis;
    private boolean resumed, pendingStart, wifiPassed, gpsPassed;

    AttendanceScanScreen(FaceVerificationActivity host, AttendanceScanMode mode) {
        this.mode = mode;
        flow = new CheckInFlow(mode);
        reason = host.getIntent().getStringExtra(FaceVerificationActivity.EXTRA_REASON);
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
        if (mode != AttendanceScanMode.CHECK_IN) {
            selected = CheckOutSession.current(session);
            shift = null;
            branch = mode.needsLocation() ? session.resolveBranch(selected.branchId()) : null;
            if (mode == AttendanceScanMode.TEMP_OUT) {
                ui.title.setText(R.string.temp_out_title);
                ui.label.setText(R.string.temp_out_time);
                ui.factors.setVisibility(View.GONE);
            } else if (mode == AttendanceScanMode.TEMP_IN) {
                ui.title.setText(R.string.temp_in_title);
                ui.label.setText(R.string.temp_in_time);
            } else {
                ui.title.setText(R.string.co_title);
                ui.label.setText(R.string.co_time);
            }
        } else {
            selected = null;
            shift = host.checkInShift();
            branch = shift == null ? null : session.resolveBranch(shift.branchId);
        }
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
        Runnable begin = () -> {
            if (permitted()) scheduleStart();
            else if (!mode.needsLocation()) request.launch(new String[]{Manifest.permission.CAMERA});
            else request.launch(new String[]{Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION});
        };
        if (mode.temporary()) {
            repository.checkTemporary(pending -> {
                if (host.isFinishing() || host.isDestroyed()) return;
                if (mode.allows(session.getActiveSessionStatus(), pending)) begin.run();
                else error(R.string.temp_session, R.string.temp_unavailable, false);
            });
        } else if (selected == null) begin.run();
        else repository.checkCheckout(state -> {
            if (host.isFinishing() || host.isDestroyed()) return;
            if (state == AttendanceRepository.CheckoutState.READY) begin.run();
            else if (state == AttendanceRepository.CheckoutState.WAITING)
                error(R.string.ci_pending, R.string.co_waiting, false);
            else error(R.string.co_session, R.string.co_check_failed, false);
        });
    }

    private boolean permitted() {
        return host.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                && (!mode.needsLocation() || host.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED);
    }

    private void permissionError() {
        if (mode.needsLocation()) error(R.string.ci_access, R.string.ci_permission, false);
        else error(R.string.temp_camera, R.string.temp_permission, false);
        ui.action.setText(R.string.ci_settings);
        ui.action.setOnClickListener(v -> {
            pendingStart = true;
            host.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + host.getPackageName())));
        });
    }

    private boolean eligible() {
        return eligible(java.time.Instant.now());
    }

    private boolean eligible(java.time.Instant at) {
        if (selected != null) {
            if (!mode.validReason(reason))
                error(R.string.ci_failed, R.string.temp_reason, false);
            else if (!selected.matches(CheckOutSession.current(session)))
                error(mode.temporary() ? R.string.temp_session : R.string.co_session, R.string.ci_session, false);
            else if (mode.needsLocation() && (branch == null || !selected.branchId().equals(branch.id)))
                error(R.string.co_branch, R.string.ci_session, false);
            else if (owner == null || !owner.equals(session.queueOwner()))
                error(R.string.ci_device, R.string.ci_login, false);
            else return true;
            return false;
        }
        if (shift == null || branch == null || !shift.branchId.equals(branch.id))
            error(R.string.ci_no_shift, R.string.ci_select, false);
        else if (owner == null || !owner.equals(session.queueOwner()))
            error(R.string.ci_device, R.string.ci_login, false);
        else if (!TextUtils.isEmpty(session.getActiveSessionId())
                || !TextUtils.isEmpty(session.getActiveClientSessionId()))
            error(R.string.ci_busy, R.string.ci_session, false);
        else {
            String rejection = CheckInWindow.rejection(host, shift, at);
            if (rejection == null) return true;
            failure(rejection, false);
        }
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
        instructions.guide(host.getString(R.string.ci_setup),
                host.getString(mode.needsLocation() ? R.string.ci_check : R.string.temp_check), false);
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
        if (!mode.needsLocation()) return;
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
        face.startAttendanceScan(new FaceBiometricService.Listener() {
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
                    if (!mode.needsLocation()) {
                        if (eligible(sample.capturedAt) && flow.submit(token)) send(token, null, sample);
                        return;
                    }
                    instructions.guide(host.getString(R.string.ci_check), "", false);
                    location.getCurrentLocation(loc -> host.runOnUiThread(() -> {
                        if (!visible() || !flow.scanning(token) || !eligible(sample.capturedAt)
                                || !checkFactors(loc) || !flow.submit(token)) return;
                        send(token, loc, sample);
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

    private final FaceRetry faceRetry = new FaceRetry();

    private void send(int token, LocationAntiSpoofService.LocationSnapshot loc,
            FaceBiometricService.FaceAnalysisResult sample) {
        ui.camera.setVisibility(View.GONE);
        ui.step.setText("");
        ui.action.setVisibility(View.GONE);
        ui.back.setVisibility(View.INVISIBLE);
        ui.result.setVisibility(View.VISIBLE);
        ui.spinner.setVisibility(View.VISIBLE);
        ui.symbol.setText("");
        ui.ticket.setVisibility(View.GONE);
        instructions.guide(host.getString(R.string.ci_sending), host.getString(R.string.ci_wait), false);
        var callback = new AttendanceRepository.ActionCallback() {
            @Override public void onSuccess(String message) {
                receipt(0, null);
            }

            @Override public void onSavedOffline(String message) {
                receipt(R.string.ci_pending, host.getString(R.string.ci_saved));
            }

            @Override public void onPendingReview(String message) {
                receipt(R.string.co_review, message);
            }

            @Override public void onFaceMismatch() {
                host.runOnUiThread(() -> {
                    if (host.isFinishing() || host.isDestroyed() || !flow.reject(token)) return;
                    showRejection(faceRetry.message(host), true);
                });
            }

            @Override public void onError(String message) {
                host.runOnUiThread(() -> {
                    if (host.isFinishing() || host.isDestroyed()) return;
                    showRejection(message, false);
                });
            }

            private void showRejection(String message, boolean retry) {
                ui.spinner.setVisibility(View.GONE);
                ui.back.setVisibility(View.VISIBLE);
                ui.symbol.setTextColor(host.getColor(R.color.check_in_alert));
                ui.symbol.setText("!");
                failure(message, retry);
            }

            private void receipt(int pendingTitle, String pendingMessage) {
                host.runOnUiThread(() -> {
                    if (host.isFinishing() || host.isDestroyed()) return;
                    if (mode.temporary() && (!owner.equals(session.queueOwner())
                            || !selected.matches(CheckOutSession.current(session)))) {
                        showRejection(host.getString(R.string.temp_unavailable), false);
                        return;
                    }
                    boolean checkingOut = mode == AttendanceScanMode.CHECK_OUT;
                    ui.symbol.setTextColor(host.getColor(R.color.primary));
                    if (selected != null) host.setResult(android.app.Activity.RESULT_OK);
                    ui.spinner.setVisibility(View.GONE);
                    ui.symbol.setText(pendingTitle != 0 ? "◷" : "✓");
                    ui.back.setVisibility(View.VISIBLE);
                    ui.action.setVisibility(View.VISIBLE);
                    ui.action.setText(mode.temporary() ? R.string.temp_done : R.string.ci_done);
                    ui.action.setOnClickListener(v -> host.finish());
                    if (pendingTitle != 0) {
                        instructions.guide(host.getString(pendingTitle), pendingMessage, false);
                        return;
                    }
                    if (!mode.temporary()) ui.title.setText(checkingOut ? R.string.co_receipt : R.string.ci_receipt);
                    ui.ticket.setVisibility(View.VISIBLE);
                    ui.time.setText(DateTimeFormatter.ofPattern("HH:mm")
                            .withZone(ZoneId.systemDefault()).format(sample.capturedAt));
                    if (mode == AttendanceScanMode.TEMP_OUT) {
                        ui.details.setText(host.getString(R.string.temp_out_detail, reason));
                        instructions.guide(host.getString(R.string.temp_out_success),
                                host.getString(R.string.temp_return_hint), false);
                        return;
                    }
                    if (mode == AttendanceScanMode.TEMP_IN) {
                        ui.details.setText(branch.name);
                        instructions.guide(host.getString(R.string.temp_in_success),
                                host.getString(R.string.temp_in_detail, branch.name), false);
                        return;
                    }
                    ui.details.setText(checkingOut ? branch.name
                            : host.getString(R.string.ci_details, shift.title, branch.name));
                    instructions.guide(host.getString(checkingOut ? R.string.co_success : R.string.ci_success),
                            host.getString(checkingOut ? R.string.co_recorded : R.string.ci_recorded), false);
                });
            }
        };
        if (selected != null) {
            repository.performSessionAction(mode.name(), mode == AttendanceScanMode.TEMP_IN ? null : reason,
                    sample, loc, selected, owner, callback);
        } else {
            repository.checkIn(shift, loc, sample, null, callback);
        }
    }
}
