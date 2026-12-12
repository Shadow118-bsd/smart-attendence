package com.smartattendance.mobile.features.attendance;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityBreakTempOutBinding;

import java.util.Locale;

/**
 * Màn hình 06 / Break & Temp-Out (Figma): - Đồng hồ đếm thời gian nghỉ trực tiếp (00:00:00) - Nút
 * "Xác thực FaceID & Báo ra ngoài" đi qua FaceVerificationActivity (MODE_TEMP_OUT)
 */
public class BreakTempOutActivity extends AppCompatActivity {
    private ActivityBreakTempOutBinding binding;
    private AttendanceRepository attendanceRepository;
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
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

        SecureSessionManager sm = new SecureSessionManager(this);
        attendanceRepository =
                new AttendanceRepository(
                        this, ApiClient.createSlice2Api(this, sm, ApiClient.DEFAULT_BASE_URL), sm);

        binding.btnBreakStart.setOnClickListener(v -> trigger("BREAK_START", null));
        binding.btnBreakEnd.setOnClickListener(v -> trigger("BREAK_END", null));
        binding.btnTempOut.setOnClickListener(
                v -> {
                    String reason =
                            binding.edtTempOutReason.getText() != null
                                    ? binding.edtTempOutReason.getText().toString().trim()
                                    : "";
                    if (reason.isEmpty()) {
                        Toast.makeText(this, "Vui lòng nhập lý do ra ngoài.", Toast.LENGTH_SHORT)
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
                                        .putExtra(FaceVerificationActivity.EXTRA_MODE, "TEMP_IN")));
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
                                () ->
                                        Toast.makeText(
                                                        BreakTempOutActivity.this,
                                                        message,
                                                        Toast.LENGTH_LONG)
                                                .show());
                    }
                });
    }

    private void handleStateAfterAction(String action, String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        if ("BREAK_START".equals(action)) {
            breakStartMs = System.currentTimeMillis();
            breakRunning = true;
            binding.tvBreakStatus.setText(
                    "Trạng thái: Đang nghỉ giữa ca • Tạm dừng nhắc nhở vị trí");
            timerHandler.post(timerTick);
        } else if ("BREAK_END".equals(action)) {
            breakRunning = false;
            timerHandler.removeCallbacks(timerTick);
            binding.tvBreakStatus.setText("Trạng thái: Đã quay lại ca làm việc");
        } else {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        breakRunning = false;
        timerHandler.removeCallbacks(timerTick);
    }
}
