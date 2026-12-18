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

import android.view.View;
import java.time.Instant;
import com.smartattendance.mobile.core.monitoring.ShiftClock;
import com.smartattendance.mobile.core.monitoring.ShiftReminder;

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
    private String pendingAction;
    private boolean waiting = true;
    private final Runnable timerTick = new Runnable() {
        @Override public void run() {
            render();
            timerHandler.postDelayed(this, 1000);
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
        timerHandler.post(timerTick);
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
            waiting = false;
            pendingAction = pending;
            render();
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
                                    ShiftReminder.accept(getApplicationContext(), sessionManager, data);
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

    private void render() {
        Slice2Api.ActiveSession active = sessionManager.shiftDetails();
        ShiftClock t = active == null ? null : active.timing;
        String state = sessionManager.getActiveSessionStatus();
        long now = Instant.now().getEpochSecond();
        String policy = active == null ? "" : active.breakPolicy;
        if (t != null && "FLEXIBLE_DURATION".equals(policy) && "ON_BREAK".equals(state)
                && t.breakStartedAt == null && sessionManager.getBreakStartedAtMs() > 0)
            t.breakStartedAt = Instant.ofEpochMilli(sessionManager.getBreakStartedAtMs()).toString();
        boolean fixed = "FIXED_WINDOW".equals(policy);
        boolean flexible = "FLEXIBLE_DURATION".equals(policy);
        boolean away = "TEMPORARILY_AWAY".equals(state);
        if (fixed && t != null && !away && t.fixedAt(now)) state = "ON_BREAK";
        if (fixed && t != null && "ON_BREAK".equals(state) && !t.fixedAt(now)) state = "PRESENT";
        boolean resting = "ON_BREAK".equals(state);
        boolean ready = !waiting && pendingAction == null;
        boolean start = ready && t != null && t.canRest(policy, state, now);
        binding.btnBreakStart.setEnabled(start);
        binding.btnBreakStart.setAlpha(start ? 1f : 0.5f);
        binding.btnBreakEnd.setEnabled(ready && flexible && resting);
        binding.btnBreakStart.setVisibility(resting || fixed ? View.GONE : View.VISIBLE);
        binding.btnBreakEnd.setVisibility(flexible && resting ? View.VISIBLE : View.GONE);
        binding.tvBreakTimer.setVisibility(View.GONE);
        String note = "Đang chờ đồng bộ quy định nghỉ của ca.";
        String label = "Chờ đồng bộ";
        if (t != null) {
            if (fixed) {
                label = "Theo lịch";
                long from = ShiftClock.at(t.fixedBreakStartAt);
                long to = ShiftClock.at(t.fixedBreakEndAt);
                note = ShiftClock.time(from) + " – " + ShiftClock.time(to) + " · " + (to-from)/60
                        + " phút\nHệ thống tự áp dụng khung nghỉ.";
                if (t.fixedAt(now)) countdown(to-now);
            } else if (flexible) {
                label = "Linh hoạt";
                long used = t.used(now);
                long left = t.breakLeft(now);
                note = "Đã nghỉ " + ShiftClock.duration(used) + (t.maxBreakMinutes == null
                        ? " · Không giới hạn" : " / " + t.maxBreakMinutes + " phút");
                if (t.maxBreakMinutes != null) {
                    countdown(left);
                    if (left <= 0) note += "\nĐã hết thời gian nghỉ trong ca.";
                } else if (resting) countdown(used);
            } else {
                label = "Không áp dụng";
                note = "Ca làm việc này không áp dụng nghỉ giữa ca.";
            }
            String reminder = t.reminder(policy, state, now);
            if (!away && reminder != null) note += "\n" + reminder;
        }
        binding.tvPolicy.setText(label);
        binding.tvBreakLimitNote.setText(note);
        boolean available = t != null && t.canLeave(active.maxTempOutCount);
        boolean out = ready && available && AttendanceScanMode.TEMP_OUT.allows(state, pendingAction);
        boolean back = !waiting && AttendanceScanMode.TEMP_IN.allows(state, pendingAction);
        binding.btnTempOut.setEnabled(out);
        binding.btnTempOut.setAlpha(out ? 1f : 0.45f);
        binding.btnTempIn.setEnabled(back);
        binding.btnTempOut.setVisibility(away || back ? View.GONE : View.VISIBLE);
        binding.edtTempOutReason.setVisibility(out ? View.VISIBLE : View.GONE);
        binding.btnTempIn.setVisibility(back || away ? View.VISIBLE : View.GONE);
        binding.tvTripBadge.setText(away ? "Đang ra ngoài" : t == null ? "Chờ đồng bộ" :
                available ? "Còn lượt" : "Hết lượt");
        String trips = t == null ? "Đang chờ đồng bộ hạn mức." : t.trips(active.maxTempOutCount);
        if (t != null && t.maxTempOutMinutes == null) {
            var branch = sessionManager.resolveBranch(sessionManager.getActiveBranchId());
            if (branch != null && branch.maxTempOutMinutes != null && available)
                trips += "\nQuy định chi nhánh cho ca mới • " + branch.maxTempOutMinutes + " phút/lượt";
        }
        if (away && t != null && t.tempOutStartedAt != null) {
            long from = ShiftClock.at(t.tempOutStartedAt);
            long due = t.deadline(policy, state);
            trips += "\nRa ngoài lúc " + ShiftClock.time(from);
            if (due == 0) trips += " · Đã đi " + ShiftClock.duration(now - from);
            else trips += " · Hạn " + ShiftClock.time(due)
                    + (now >= due ? "\nQuá hạn " : "\nCòn ") + ShiftClock.duration(due - now);
            String reminder = t.reminder(policy, state, now);
            if (reminder != null) trips += "\n" + reminder;
        }
        binding.tvTrips.setText(trips);
        if (pendingAction != null) {
            binding.tvBreakStatus.setText(switch (pendingAction) {
                case "TEMP_OUT" -> R.string.temp_out_pending;
                case "TEMP_IN" -> R.string.temp_in_pending;
                case "CHECK_OUT" -> R.string.co_waiting;
                default -> R.string.temp_unavailable;
            });
        } else {
            String notice = sessionManager.presenceNotice();
            binding.tvBreakStatus.setText(away ? "Báo đã quay lại khi về chi nhánh." :
                    resting ? "Đang nghỉ giữa ca" : notice != null ? notice :
                    "OUT_OF_BOUNDS".equals(state) ? "Đang ngoài phạm vi chi nhánh" : "Đang trong ca làm việc");
        }
    }

    private void countdown(long seconds) {
        binding.tvBreakTimer.setVisibility(View.VISIBLE);
        binding.tvBreakTimer.setText((seconds < 0 ? "Quá " : "Còn ") + ShiftClock.duration(seconds));
        binding.tvBreakTimer.setTextSize(24);
        binding.tvBreakTimer.setTextColor(getColor(seconds <= 0 ? R.color.danger_dark : R.color.primary));
    }

    private void trigger(String action, String reason) {
        waiting = true;
        render();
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
                                    refreshActions();
                                    refreshActiveSessionFromServer();
                                });
                    }
                });
    }

    private void handleStateAfterAction(String action, String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        var data = sessionManager.shiftDetails();
        long now = System.currentTimeMillis();
        if ("BREAK_START".equals(action)) {
            if (data != null && data.timing != null && data.timing.breakStartedAt == null) {
                data.timing.breakStartedAt = Instant.ofEpochMilli(now).toString();
                data.status = "ON_BREAK";
                ShiftReminder.accept(this, sessionManager, data);
            }
            sessionManager.setBreakStartedAtMs(now);
            sessionManager.updateActiveSessionStatus("ON_BREAK");
            refreshActions();
        } else if ("BREAK_END".equals(action)) {
            if (data != null && data.timing != null && data.timing.breakStartedAt != null) {
                data.timing.completedBreakSeconds = data.timing.used(now / 1000);
                data.timing.breakStartedAt = null;
                data.status = "PRESENT";
                ShiftReminder.accept(this, sessionManager, data);
            }
            sessionManager.setBreakStartedAtMs(0L);
            sessionManager.updateActiveSessionStatus("PRESENT");
            refreshActions();
            binding.tvBreakStatus.setText("Trạng thái: Đã quay lại ca làm việc");
        } else {
            finish();
        }
        refreshActiveSessionFromServer();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stateGeneration++;
        binding.btnTempOut.setEnabled(false);
        binding.btnTempIn.setEnabled(false);
        timerHandler.removeCallbacks(timerTick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        timerHandler.removeCallbacks(timerTick);
    }
}
