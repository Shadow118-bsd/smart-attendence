package com.smartattendance.mobile.features.attendance;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice2Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityBreakTempOutBinding;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.util.Locale;

/**
 * Màn hình 06 / Break & Temp-Out (Figma): - Đồng hồ đếm thời gian nghỉ trực tiếp (00:00:00) - Khôi
 * phục đúng trạng thái phiên (ON_BREAK / TEMPORARILY_AWAY / PRESENT) khi quay lại màn hình - Nút
 * "Xác thực FaceID & Báo ra ngoài" đi qua FaceVerificationActivity (MODE_TEMP_OUT)
 */
public class BreakTempOutActivity extends AppCompatActivity {
    private ActivityBreakTempOutBinding binding;
    private SecureSessionManager sessionManager;
    private Slice2Api slice2Api;
    private AttendanceRepository attendanceRepository;
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private int stateGeneration;
    private long breakStartMs = 0L;
    private boolean breakRunning = false;

    private final Runnable timerTick =
            new Runnable() {
                @Override
                public void run() {
                    if (!breakRunning) return;
                    long elapsedSec =
                            Math.max(0L, (System.currentTimeMillis() - breakStartMs) / 1000L);
                    long h = elapsedSec / 3600;
                    long m = (elapsedSec % 3600) / 60;
                    long s = elapsedSec % 60;
                    binding.tvBreakTimer.setText(
                            String.format(Locale.US, "%02d:%02d:%02d", h, m, s));
                    timerHandler.postDelayed(this, 1000L);
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityBreakTempOutBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackBreak.setOnClickListener(v -> finish());

        sessionManager = new SecureSessionManager(this);
        slice2Api = ApiClient.createSlice2Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        attendanceRepository = new AttendanceRepository(this, slice2Api, sessionManager);

        attendanceRepository.observeQueueChanges().observe(this, ignored -> refreshActions());
        binding.btnBreakStart.setOnClickListener(v -> trigger("BREAK_START", null));
        binding.btnBreakEnd.setOnClickListener(v -> trigger("BREAK_END", null));
        binding.btnTempOut.setOnClickListener(
                v -> {
                    String reason =
                            binding.edtTempOutReason.getText() != null
                                    ? binding.edtTempOutReason.getText().toString().trim()
                                    : "";
                    if (!AttendanceScanMode.TEMP_OUT.validReason(reason)) {
                        Toast.makeText(this, R.string.temp_reason, Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    Intent verifyIntent = new Intent(this, FaceVerificationActivity.class);
                    verifyIntent.putExtra(
                            FaceVerificationActivity.EXTRA_MODE,
                            FaceVerificationActivity.MODE_TEMP_OUT);
                    verifyIntent.putExtra(FaceVerificationActivity.EXTRA_REASON, reason);
                    startActivity(verifyIntent);
                });
        binding.btnTempIn.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(this, FaceVerificationActivity.class)
                                        .putExtra(FaceVerificationActivity.EXTRA_MODE, FaceVerificationActivity.MODE_TEMP_IN)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshActions();
        refreshActiveSessionFromServer();
    }

    // Implements: BR-005. Pending events affect available actions, never the confirmed session status.
    private void refreshActions() {
        int generation = ++stateGeneration;
        binding.btnTempOut.setEnabled(false);
        binding.btnTempIn.setEnabled(false);
        attendanceRepository.checkTemporary(pending -> {
            if (generation != stateGeneration || isFinishing() || isDestroyed()) return;
            String status = sessionManager.getActiveSessionStatus();
            applySessionStatus(status);
            var branch = sessionManager.resolveBranch(sessionManager.getActiveBranchId());
            boolean disabledByBranch =
                    branch != null && branch.maxTempOutCount != null && branch.maxTempOutCount == 0;
            boolean out = !disabledByBranch && AttendanceScanMode.TEMP_OUT.allows(status, pending);
            boolean in = AttendanceScanMode.TEMP_IN.allows(status, pending);
            binding.btnTempOut.setEnabled(out);
            binding.btnTempOut.setAlpha(out ? 1f : 0.45f);
            binding.btnTempIn.setEnabled(in);
            binding.btnTempIn.setAlpha(in ? 1f : 0.45f);
            if (pending != null) {
                binding.tvBreakStatus.setText(switch (pending) {
                    case "TEMP_OUT" -> R.string.temp_out_pending;
                    case "TEMP_IN" -> R.string.temp_in_pending;
                    case "CHECK_OUT" -> R.string.co_waiting;
                    default -> R.string.temp_unavailable;
                });
            } else if (branch != null
                    && !"ON_BREAK".equals(status)
                    && (branch.maxTempOutCount != null || branch.maxTempOutMinutes != null)) {
                String c = branch.maxTempOutCount == null
                        ? "Không giới hạn lần"
                        : (branch.maxTempOutCount == 0 ? "Chi nhánh không cho ra ngoài" : "Tối đa " + branch.maxTempOutCount + " lần/ca");
                String m = branch.maxTempOutMinutes == null ? "" : (" • " + branch.maxTempOutMinutes + " phút/lượt");
                String base = "TEMPORARILY_AWAY".equals(status)
                        ? "Trạng thái: Đang ra ngoài tạm thời • Bấm 'Báo đã quay lại' khi về"
                        : "Trạng thái: Đang trong ca làm việc";
                binding.tvBreakStatus.setText(base + "\n(" + c + m + ")");
            }
        });
    }

    private void refreshActiveSessionFromServer() {
        var selected = CheckOutSession.current(sessionManager);
        String owner = sessionManager.queueOwner();
        String previous = sessionManager.getActiveSessionStatus();
        slice2Api
                .activeSession()
                .enqueue(
                        new Callback<ApiEnvelope<Slice2Api.ActiveSession>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<Slice2Api.ActiveSession>> call,
                                    @NonNull
                                            Response<ApiEnvelope<Slice2Api.ActiveSession>>
                                                    response) {
                                if (isFinishing() || isDestroyed()) return;
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().success
                                        && response.body().data != null
                                        && response.body().data.status != null) {
                                    var data = response.body().data;
                                    if (owner == null || !owner.equals(sessionManager.queueOwner())
                                            || !selected.matches(CheckOutSession.current(sessionManager))
                                            || !selected.matches(new CheckOutSession(
                                                    data.sessionId, data.clientSessionId, data.branchId))
                                            || !previous.equals(sessionManager.getActiveSessionStatus())) return;
                                    String serverStatus = data.status;
                                    sessionManager.updateActiveSessionStatus(serverStatus);
                                    if ("ON_BREAK".equals(serverStatus)
                                            && sessionManager.getBreakStartedAtMs() <= 0L) {
                                        sessionManager.setBreakStartedAtMs(
                                                System.currentTimeMillis());
                                    }
                                    refreshActions();
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<Slice2Api.ActiveSession>> call,
                                    @NonNull Throwable t) {
                                // Offline: keep local persisted status.
                            }
                        });
    }

    private void applySessionStatus(String status) {
        String normalized = status == null ? "PRESENT" : status;
        boolean onBreak = "ON_BREAK".equals(normalized);
        boolean tempAway = "TEMPORARILY_AWAY".equals(normalized);
        boolean inWork = !onBreak && !tempAway;

        binding.btnBreakStart.setEnabled(inWork);
        binding.btnBreakStart.setAlpha(inWork ? 1f : 0.45f);
        binding.btnBreakEnd.setEnabled(onBreak);
        binding.btnBreakEnd.setAlpha(onBreak ? 1f : 0.45f);


        if (onBreak) {
            long savedStart = sessionManager.getBreakStartedAtMs();
            breakStartMs = savedStart > 0L ? savedStart : System.currentTimeMillis();
            if (savedStart <= 0L) {
                sessionManager.setBreakStartedAtMs(breakStartMs);
            }
            breakRunning = true;
            binding.tvBreakStatus.setText(
                    "Trạng thái: Đang nghỉ giữa ca • Tạm dừng nhắc nhở vị trí");
            timerHandler.removeCallbacks(timerTick);
            timerHandler.post(timerTick);
        } else {
            breakRunning = false;
            timerHandler.removeCallbacks(timerTick);
            binding.tvBreakTimer.setText("00:00:00");
            if (tempAway) {
                binding.tvBreakStatus.setText(
                        "Trạng thái: Đang ra ngoài tạm thời • Bấm 'Báo đã quay lại' khi về");
            } else {
                binding.tvBreakStatus.setText("Trạng thái: Đang trong ca làm việc");
            }
        }
    }

    private void trigger(String action, String reason) {
        attendanceRepository.performSessionAction(
                action,
                reason,
                new AttendanceRepository.ActionCallback() {
                    @Override
                    public void onSuccess(String message) {
                        runOnUiThread(() -> handleStateAfterAction(action, message));
                    }

                    @Override
                    public void onSavedOffline(String message) {
                        runOnUiThread(() -> handleStateAfterAction(action, message));
                    }

                    @Override
                    public void onError(String message) {
                        runOnUiThread(
                                () -> {
                                    Toast.makeText(
                                                    BreakTempOutActivity.this,
                                                    message,
                                                    Toast.LENGTH_LONG)
                                            .show();
                                    refreshActiveSessionFromServer();
                                });
                    }
                });
    }

    private void handleStateAfterAction(String action, String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        if ("BREAK_START".equals(action)) {
            long now = System.currentTimeMillis();
            sessionManager.setBreakStartedAtMs(now);
            sessionManager.updateActiveSessionStatus("ON_BREAK");
            refreshActions();
        } else if ("BREAK_END".equals(action)) {
            sessionManager.setBreakStartedAtMs(0L);
            sessionManager.updateActiveSessionStatus("PRESENT");
            refreshActions();
            binding.tvBreakStatus.setText("Trạng thái: Đã quay lại ca làm việc");
        } else {
            finish();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stateGeneration++;
        binding.btnTempOut.setEnabled(false);
        binding.btnTempIn.setEnabled(false);
        breakRunning = false;
        timerHandler.removeCallbacks(timerTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        breakRunning = false;
        timerHandler.removeCallbacks(timerTick);
    }
}
