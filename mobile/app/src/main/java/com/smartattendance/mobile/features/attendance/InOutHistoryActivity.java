package com.smartattendance.mobile.features.attendance;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.local.AttendanceRecordEntity;
import com.smartattendance.mobile.core.local.PendingEventEntity;
import com.smartattendance.mobile.core.local.SmartAttendanceDao;
import com.smartattendance.mobile.core.local.SmartAttendanceDb;
import com.smartattendance.mobile.core.sync.SyncWorker;
import com.smartattendance.mobile.databinding.ActivityInOutHistoryBinding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Màn hình 07 / In-Out History & Offline Sync (Figma): - Header nút quay lại + pill ngày - Banner
 * cloud-off cảnh báo lượt chấm công lưu tạm - Thẻ log hiển thị các yếu tố xác thực áp dụng
 * cho thao tác - Tuân thủ REQ-UX-COPY: không hiển thị enum thô CHECK_IN/CHECK_OUT
 */
public class InOutHistoryActivity extends AppCompatActivity {
    private ActivityInOutHistoryBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityInOutHistoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackHistory.setOnClickListener(v -> finish());
        binding.tvHistoryDatePill.setText(
                new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date()));
        binding.btnRetrySyncNow.setOnClickListener(
                v -> {
                    SyncWorker.enqueueNow(this);
                    Toast.makeText(this, "Đang đồng bộ dữ liệu chấm công...", Toast.LENGTH_SHORT)
                            .show();
                    loadHistory();
                });

        loadHistory();
    }

    private void loadHistory() {
        new Thread(
                        () -> {
                            SmartAttendanceDao dao = SmartAttendanceDb.getInstance(this).dao();
                            List<AttendanceRecordEntity> records = dao.getAllRecordsDesc();
                            List<PendingEventEntity> pending = dao.getPendingEventsFifo();
                            int deadLetter = dao.countFailedDeadLetterEvents();

                            Map<String, String> pendingMap = new HashMap<>();
                            for (String id : dao.checkoutsSentForReview()) pendingMap.put(id, "PENDING_REVIEW");
                            if (pending != null) {
                                for (PendingEventEntity p : pending) {
                                    pendingMap.put(p.eventId, p.status);
                                }
                            }

                            for (PendingEventEntity failed : dao.failedEvents()) {
                                String reason = failed.payloadJson;
                                // Legacy dead letters may contain the original request.
                                pendingMap.put(
                                        failed.eventId,
                                        com.smartattendance.mobile.core.sync.OfflineSyncPolicy.FACE_MISMATCH.equals(reason)
                                                ? "MISMATCH"
                                                : reason != null && reason.startsWith("Đã quá hạn")
                                                ? "EXPIRED"
                                                : "FAILED");
                            }
                            for (PendingEventEntity rejected : dao.rejectedEvents()) {
                                String reason = rejected.payloadJson;
                                pendingMap.put(
                                        rejected.eventId,
                                        com.smartattendance.mobile.core.sync.OfflineSyncPolicy.FACE_MISMATCH.equals(reason)
                                                ? "MISMATCH"
                                                : "REJECTED");
                            }
                            runOnUiThread(
                                    () ->
                                            render(
                                                    records,
                                                    pending != null ? pending.size() : 0,
                                                    deadLetter,
                                                    pendingMap));
                        })
                .start();
    }

    private void render(
            List<AttendanceRecordEntity> records,
            int pendingCount,
            int deadLetterCount,
            Map<String, String> pendingMap) {
        if (pendingCount > 0 || deadLetterCount > 0) {
            binding.offlineBannerBox.setVisibility(View.VISIBLE);
            binding.tvOfflineBanner.setText(
                    deadLetterCount > 0
                            ? "Có "
                                    + deadLetterCount
                                    + " lượt chấm công chưa gửi được sau nhiều lần thử. Vui lòng"
                                    + " gửi giải trình công."
                            : "Có "
                                    + pendingCount
                                    + " lượt chấm công lưu tạm trên máy và sẽ tự động gửi lên hệ"
                                    + " thống ngay khi có mạng (hạn gửi bù là 24 giờ từ khi ca kết"
                                    + " thúc theo lịch).");
        } else {
            binding.offlineBannerBox.setVisibility(View.GONE);
        }

        binding.containerHistoryCards.removeAllViews();
        if (records == null || records.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Chưa có dữ liệu chấm công nào được ghi nhận.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 24, 8, 24);
            binding.containerHistoryCards.addView(empty);
            return;
        }

        for (AttendanceRecordEntity rec : records) {
            String state = pendingMap.get(rec.eventId);
            binding.containerHistoryCards.addView(buildRecordCard(rec, state));
        }
    }

    private View buildRecordCard(AttendanceRecordEntity rec, String state) {
        boolean isWaitingSync = state != null;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(36, 30, 36, 30);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 24;
        card.setLayoutParams(lp);

        // Row 1: Shift / Date + Status Pill
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvShift = new TextView(this);
        tvShift.setLayoutParams(
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvShift.setText("CA LÀM VIỆC • " + (rec.dateStr != null ? rec.dateStr : ""));
        tvShift.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvShift.setTextSize(11f);

        TextView pillStatus = new TextView(this);
        pillStatus.setText(
                "PENDING_REVIEW".equals(state) ? "• Đã chuyển quản lý xem xét"
                        : "EXPIRED".equals(state) ? "• Đã quá hạn đồng bộ"
                        : "MISMATCH".equals(state) ? "• Khuôn mặt chưa khớp"
                        : "REJECTED".equals(state) ? "• Bị từ chối"
                        : "FAILED".equals(state)
                                ? "• Cần giải trình"
                                : isWaitingSync ? "• Chờ máy chủ xác nhận" : "• Đã đồng bộ");
        pillStatus.setBackgroundResource(
                isWaitingSync ? R.drawable.bg_pill_warning : R.drawable.bg_pill_success);
        pillStatus.setTextColor(
                ContextCompat.getColor(
                        this, isWaitingSync ? R.color.warning_dark : R.color.success_dark));
        pillStatus.setTextSize(11f);
        pillStatus.setPadding(24, 8, 24, 8);

        topRow.addView(tvShift);
        topRow.addView(pillStatus);
        card.addView(topRow);

        // Row 2: Human Action Label + Teal Timestamp
        LinearLayout midRow = new LinearLayout(this);
        midRow.setOrientation(LinearLayout.HORIZONTAL);
        midRow.setGravity(Gravity.CENTER_VERTICAL);
        midRow.setPadding(0, 14, 0, 14);

        TextView tvAction = new TextView(this);
        tvAction.setLayoutParams(
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        String label = humanActionLabel(rec.eventType);
        tvAction.setText(("MISMATCH".equals(state) || "REJECTED".equals(state)) ? label + " (Bị từ chối)"
                : isWaitingSync && !"PENDING_REVIEW".equals(state) ? label + " (Lưu tạm)" : label);
        tvAction.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvAction.setTextSize(15f);
        tvAction.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView tvTime = new TextView(this);
        tvTime.setText(rec.timeStr != null ? rec.timeStr : "--:--:--");
        tvTime.setTextColor(ContextCompat.getColor(this, R.color.primary));
        tvTime.setTextSize(15f);
        tvTime.setTypeface(null, android.graphics.Typeface.BOLD);

        midRow.addView(tvAction);
        midRow.addView(tvTime);
        card.addView(midRow);

        // Implements: BR-001. TEMP_OUT does not verify Wi-Fi or GPS.
        boolean showLocationFactors = !AttendanceScanMode.TEMP_OUT.name().equals(rec.eventType);
        LinearLayout factorRow = new LinearLayout(this);
        factorRow.setOrientation(LinearLayout.HORIZONTAL);
        factorRow.setGravity(Gravity.CENTER_VERTICAL);

        if (showLocationFactors) {
            factorRow.addView(makeFactorPill("Wi-Fi", rec.wifiPassed));
            factorRow.addView(makeFactorPill("GPS", rec.gpsPassed));
        }
        factorRow.addView(makeFactorPill("Face", rec.facePassed && !"MISMATCH".equals(state)));

        if (showLocationFactors) {
            TextView tvWifiSsid = new TextView(this);
            tvWifiSsid.setText(rec.wifiPassed ? "Wi-Fi nơi làm việc" : "Ngoại tuyến");
            tvWifiSsid.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tvWifiSsid.setTextSize(11f);
            tvWifiSsid.setPadding(12, 0, 0, 0);
            factorRow.addView(tvWifiSsid);
        }

        card.addView(factorRow);
        return card;
    }

    private TextView makeFactorPill(String name, boolean passed) {
        TextView pill = new TextView(this);
        pill.setText(name + (passed ? " ✓" : " ✕"));
        pill.setBackgroundResource(
                passed ? R.drawable.bg_pill_success : R.drawable.bg_pill_warning);
        pill.setTextColor(
                ContextCompat.getColor(this, passed ? R.color.success_dark : R.color.warning_dark));
        pill.setTextSize(11f);
        pill.setPadding(20, 8, 20, 8);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = 14;
        pill.setLayoutParams(lp);
        return pill;
    }

    public static String humanActionLabel(String eventType) {
        if (eventType == null) return "Chấm công";
        switch (eventType) {
            case "CHECK_IN":
                return "Vào ca làm việc";
            case "CHECK_OUT":
                return "Ra ca làm việc";
            case "BREAK_START":
                return "Bắt đầu nghỉ giữa ca";
            case "BREAK_END":
                return "Kết thúc nghỉ giữa ca";
            case "TEMP_OUT":
                return "Ra ngoài tạm thời";
            case "TEMP_IN":
                return "Quay lại làm việc";
            default:
                return "Ghi nhận hiện diện";
        }
    }
}
