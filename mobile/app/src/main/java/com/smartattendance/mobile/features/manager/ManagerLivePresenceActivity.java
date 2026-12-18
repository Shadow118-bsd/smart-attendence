package com.smartattendance.mobile.features.manager;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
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
import com.smartattendance.mobile.databinding.ActivityManagerLivePresenceBinding;
import com.smartattendance.mobile.features.admin.AdminApiErrorParser;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 19 / Manager Live Presence Board (Hiện diện trực tiếp theo ca — RBAC Manager/Owner).
 */
public class ManagerLivePresenceActivity extends AppCompatActivity {
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm dd/MM").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private ActivityManagerLivePresenceBinding binding;
    private MobileExtendedApi api;
    private String actorRole;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityManagerLivePresenceBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackLivePresence.setOnClickListener(v -> finish());

        SecureSessionManager sm = new SecureSessionManager(this);
        actorRole = sm.getUserRole();
        if (!sm.isManagerOrOwner()) {
            Toast.makeText(this, "Chỉ Quản lý mới có quyền xem bảng hiện diện.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);
    }

    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refresh = this::loadPresence;
    private int generation;

    @Override protected void onResume() {
        super.onResume();
        if (api != null) loadPresence();
    }

    @Override protected void onPause() {
        generation++;
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    private void loadPresence() {
        if (!getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return;
        int request = ++generation;
        handler.removeCallbacks(refresh);
        api.getLivePresence().enqueue(new Callback<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>> call,
                                   @NonNull Response<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>> response) {
                if (request != generation) return;
                handler.postDelayed(refresh, 15000);
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    runOnUiThread(() -> render(response.body().data));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>> call, @NonNull Throwable t) {
                if (request != generation) return;
                handler.postDelayed(refresh, 30000);
                android.util.Log.w("LivePresence", "Failed to refresh presence", t);
            }
        });
    }

    private void render(MobileExtendedApi.LivePresenceSummaryDto dto) {
        binding.tvLiveInShift.setText(String.valueOf(dto.inShiftCount));
        binding.tvLiveOnBreak.setText(String.valueOf(dto.onBreakCount));
        binding.tvLiveTempOut.setText(String.valueOf(dto.tempOutCount));
        binding.tvLiveWarning.setText(String.valueOf(dto.warningCount));
        if (dto.currentShiftLabel != null) binding.tvLiveShiftHeader.setText(dto.currentShiftLabel);

        binding.containerLivePresence.removeAllViews();
        if (dto.items == null) return;
        for (MobileExtendedApi.LivePresenceItemDto item : dto.items) {
            binding.containerLivePresence.addView(buildPresenceRow(item));
        }
    }

    private View buildPresenceRow(MobileExtendedApi.LivePresenceItemDto item) {
        boolean isWarn =
                item.warning
                        || "WARNING".equals(item.status)
                        || "OUT_OF_BOUNDS".equals(item.status)
                        || "ABSENT".equals(item.status)
                        || "ABSENCE_REVIEW".equals(item.status);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(isWarn ? R.drawable.bg_banner_danger : R.drawable.bg_card_zinc);
        row.setPadding(30, 24, 30, 24);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 18;
        row.setLayoutParams(lp);

        TextView av = new TextView(this);
        av.setText(item.initials);
        av.setGravity(Gravity.CENTER);
        av.setBackgroundResource(isWarn ? R.drawable.bg_avatar_danger_soft : R.drawable.bg_avatar_teal_soft);
        av.setTextColor(ContextCompat.getColor(this, isWarn ? R.color.danger : R.color.primary));
        av.setTextSize(13f);
        av.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(96, 96);
        avLp.rightMargin = 24;
        av.setLayoutParams(avLp);
        row.addView(av);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(this);
        tvName.setText(item.fullName);
        tvName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvName.setTextSize(14f);
        tvName.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView tvDetail = new TextView(this);
        tvDetail.setText(item.detailLine);
        tvDetail.setTextColor(ContextCompat.getColor(this, isWarn ? R.color.danger_dark : R.color.text_secondary));
        tvDetail.setTextSize(11f);
        info.addView(tvName);
        info.addView(tvDetail);

        boolean canVerifyAlert =
                ("OWNER".equalsIgnoreCase(actorRole) || "MANAGER".equalsIgnoreCase(actorRole))
                        && item.alertId != null
                        && !item.alertVerified
                        && item.alertStartedAt != null;
        if (item.alertVerified && item.alertId != null) {
            TextView tvVerified = new TextView(this);
            tvVerified.setText("✓ Đã xác minh trừ giờ vắng");
            tvVerified.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
            tvVerified.setTextSize(11f);
            tvVerified.setTypeface(null, android.graphics.Typeface.BOLD);
            tvVerified.setPadding(0, 4, 0, 0);
            info.addView(tvVerified);
        } else if (canVerifyAlert) {
            TextView btnVerify = new TextView(this);
            btnVerify.setText("Xác nhận trừ giờ →");
            btnVerify.setTextColor(ContextCompat.getColor(this, R.color.danger_dark));
            btnVerify.setTextSize(11.5f);
            btnVerify.setTypeface(null, android.graphics.Typeface.BOLD);
            btnVerify.setPadding(0, 6, 0, 0);
            btnVerify.setOnClickListener(v -> confirmVerifyAlert(item));
            info.addView(btnVerify);
        }
        row.addView(info);

        TextView pill = new TextView(this);
        pill.setText("• " + item.statusLabel);
        pill.setTextSize(11f);
        pill.setTypeface(null, android.graphics.Typeface.BOLD);
        pill.setPadding(20, 8, 20, 8);
        if (isWarn) {
            pill.setBackgroundResource(R.drawable.bg_segmented_active);
            pill.setTextColor(ContextCompat.getColor(this, R.color.danger));
        } else if ("TEMPORARILY_AWAY".equals(item.status) || "TEMP_OUT".equals(item.status)) {
            pill.setBackgroundResource(R.drawable.bg_pill_warning);
            pill.setTextColor(ContextCompat.getColor(this, R.color.warning_dark));
        } else if ("ON_BREAK".equals(item.status)) {
            pill.setBackgroundResource(R.drawable.bg_pill_teal);
            pill.setTextColor(ContextCompat.getColor(this, R.color.primary));
        } else {
            pill.setBackgroundResource(R.drawable.bg_pill_success);
            pill.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
        }
        row.addView(pill);
        return row;
    }

    private void confirmVerifyAlert(MobileExtendedApi.LivePresenceItemDto item) {
        String startIso = item.alertStartedAt;
        String endIso =
                item.alertEndedAt != null && !item.alertEndedAt.isEmpty()
                        ? item.alertEndedAt
                        : item.alertLastOutsideAt;
        if (startIso == null || endIso == null || startIso.equals(endIso)) {
            Toast.makeText(this, "Chưa đủ mốc thời gian rời vùng để xác minh.", Toast.LENGTH_SHORT).show();
            return;
        }
        String rangeLabel = formatTime(startIso) + " → " + formatTime(endIso);
        new AlertDialog.Builder(this)
                .setTitle("Xác nhận trừ giờ rời vùng")
                .setMessage(
                        "Nhân sự: "
                                + item.fullName
                                + "\nKhoảng thời gian ngoài phạm vi: "
                                + rangeLabel
                                + "\n\nLưu ý: Hệ thống chỉ chốt trừ giờ sau khi nhân viên đã check-out kết thúc ca.")
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Xác nhận trừ giờ",
                        (d, w) ->
                                api.verifyGeofenceAlert(
                                                item.alertId,
                                                new MobileExtendedApi.VerifyGeofenceAlertRequest(
                                                        startIso, endIso))
                                        .enqueue(
                                                new Callback<ApiEnvelope<java.util.Map<String, Object>>>() {
                                                    @Override
                                                    public void onResponse(
                                                            @NonNull Call<ApiEnvelope<java.util.Map<String, Object>>> call,
                                                            @NonNull Response<ApiEnvelope<java.util.Map<String, Object>>> res) {
                                                        runOnUiThread(
                                                                () -> {
                                                                    if (res.isSuccessful()) {
                                                                        Toast.makeText(
                                                                                        ManagerLivePresenceActivity.this,
                                                                                        "Đã xác nhận trừ giờ vắng ngoài phạm vi.",
                                                                                        Toast.LENGTH_LONG)
                                                                                .show();
                                                                        loadPresence();
                                                                    } else {
                                                                        Toast.makeText(
                                                                                        ManagerLivePresenceActivity.this,
                                                                                        AdminApiErrorParser.extractMessage(
                                                                                                res,
                                                                                                "Chưa thể xác minh cảnh báo lúc này."),
                                                                                        Toast.LENGTH_LONG)
                                                                                .show();
                                                                    }
                                                                });
                                                    }

                                                    @Override
                                                    public void onFailure(
                                                            @NonNull Call<ApiEnvelope<java.util.Map<String, Object>>> call,
                                                            @NonNull Throwable t) {
                                                        runOnUiThread(
                                                                () ->
                                                                        Toast.makeText(
                                                                                        ManagerLivePresenceActivity.this,
                                                                                        "Lỗi kết nối máy chủ.",
                                                                                        Toast.LENGTH_SHORT)
                                                                                .show());
                                                    }
                                                }))
                .show();
    }

    private static String formatTime(String iso) {
        try {
            return TIME_FMT.format(Instant.parse(iso));
        } catch (Exception e) {
            return iso;
        }
    }
}
