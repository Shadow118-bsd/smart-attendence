package com.smartattendance.mobile.features.notifications;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityNotificationsBinding;
import com.smartattendance.mobile.features.attendance.AttendanceCorrectionActivity;
import com.smartattendance.mobile.features.payroll.PayslipActivity;
import com.smartattendance.mobile.features.shifts.WeeklyShiftScheduleActivity;

import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 23 / Notifications Center (Trung tâm Thông báo).
 */
public class NotificationsActivity extends AppCompatActivity {
    private ActivityNotificationsBinding binding;
    private MobileExtendedApi api;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityNotificationsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackNotifs.setOnClickListener(v -> finish());
        SecureSessionManager sm = new SecureSessionManager(this);
        api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);

        binding.btnMarkAllRead.setOnClickListener(v -> api.markAllNotificationsRead().enqueue(new Callback<ApiEnvelope<Map<String, Object>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<Map<String, Object>>> call, @NonNull Response<ApiEnvelope<Map<String, Object>>> response) {
                runOnUiThread(() -> {
                    Toast.makeText(NotificationsActivity.this, "Đã đánh dấu đọc tất cả thông báo.", Toast.LENGTH_SHORT).show();
                    loadNotifications();
                });
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<Map<String, Object>>> call, @NonNull Throwable t) {}
        }));

        loadNotifications();
    }

    private void loadNotifications() {
        api.getNotifications().enqueue(new Callback<ApiEnvelope<List<MobileExtendedApi.NotificationDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.NotificationDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<MobileExtendedApi.NotificationDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    runOnUiThread(() -> renderList(response.body().data));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.NotificationDto>>> call, @NonNull Throwable t) {
                runOnUiThread(() -> Toast.makeText(NotificationsActivity.this, "Không tải được thông báo.", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void renderList(List<MobileExtendedApi.NotificationDto> list) {
        binding.containerNotifications.removeAllViews();
        for (MobileExtendedApi.NotificationDto item : list) {
            boolean isAlert = "VIOLATION_ALERT".equals(item.type);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(isAlert ? R.drawable.bg_banner_danger : R.drawable.bg_card_zinc);
            card.setPadding(34, 28, 34, 28);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 20;
            card.setLayoutParams(lp);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(item.title);
            tvTitle.setTextColor(ContextCompat.getColor(this, isAlert ? R.color.danger_dark : R.color.text_primary));
            tvTitle.setTextSize(14f);
            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView tvBody = new TextView(this);
            tvBody.setText(item.body);
            tvBody.setTextColor(ContextCompat.getColor(this, isAlert ? R.color.danger : R.color.text_body));
            tvBody.setTextSize(12f);
            tvBody.setPadding(0, 8, 0, 8);

            TextView tvTime = new TextView(this);
            tvTime.setText(item.timeLabel);
            tvTime.setTextColor(ContextCompat.getColor(this, isAlert ? R.color.danger : (item.unread ? R.color.primary : R.color.text_secondary)));
            tvTime.setTextSize(11f);
            tvTime.setTypeface(null, android.graphics.Typeface.BOLD);

            card.addView(tvTitle);
            card.addView(tvBody);
            card.addView(tvTime);

            card.setOnClickListener(v -> {
                if ("VIOLATION_ALERT".equals(item.type)) {
                    startActivity(new Intent(this, AttendanceCorrectionActivity.class));
                } else if ("CORRECTION_SUPPLEMENT".equals(item.type)
                        && item.referenceId != null
                        && !item.referenceId.trim().isEmpty()) {
                    startActivity(
                            new Intent(this, AttendanceCorrectionActivity.class)
                                    .putExtra(
                                            AttendanceCorrectionActivity.EXTRA_CORRECTION_ID,
                                            item.referenceId.trim()));
                } else if ("SHIFT_UPDATED".equals(item.type)) {
                    startActivity(new Intent(this, WeeklyShiftScheduleActivity.class));
                } else if ("PAYSLIP_READY".equals(item.type)) {
                    startActivity(new Intent(this, PayslipActivity.class));
                }
            });
            binding.containerNotifications.addView(card);
        }
    }
}
