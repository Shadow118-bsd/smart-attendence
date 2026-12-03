package com.smartattendance.mobile.features.manager;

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

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 19 / Manager Live Presence Board (Hiện diện trực tiếp theo ca — RBAC Manager/Owner).
 */
public class ManagerLivePresenceActivity extends AppCompatActivity {
    private ActivityManagerLivePresenceBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityManagerLivePresenceBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackLivePresence.setOnClickListener(v -> finish());

        SecureSessionManager sm = new SecureSessionManager(this);
        if (!sm.isManagerOrOwner()) {
            Toast.makeText(this, "Chỉ Quản lý mới có quyền xem bảng hiện diện.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        MobileExtendedApi api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);
        api.getLivePresence().enqueue(new Callback<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>> call,
                                   @NonNull Response<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    runOnUiThread(() -> render(response.body().data));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>> call, @NonNull Throwable t) {
                runOnUiThread(() -> Toast.makeText(ManagerLivePresenceActivity.this, "Không tải được dữ liệu hiện diện.", Toast.LENGTH_SHORT).show());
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
        boolean isWarn = "WARNING".equals(item.status);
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
        row.addView(info);

        TextView pill = new TextView(this);
        pill.setText("• " + item.statusLabel);
        pill.setTextSize(11f);
        pill.setTypeface(null, android.graphics.Typeface.BOLD);
        pill.setPadding(20, 8, 20, 8);
        if (isWarn) {
            pill.setBackgroundResource(R.drawable.bg_segmented_active);
            pill.setTextColor(ContextCompat.getColor(this, R.color.danger));
        } else if ("TEMP_OUT".equals(item.status)) {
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
}
