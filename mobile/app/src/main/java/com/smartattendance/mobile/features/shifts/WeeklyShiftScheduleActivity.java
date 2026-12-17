package com.smartattendance.mobile.features.shifts;

import android.content.Intent;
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
import com.smartattendance.mobile.databinding.ActivityWeeklyShiftScheduleBinding;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 16 / Weekly Shift Schedule (Lịch phân ca tuần) -> nối sang 17 / Đổi ca.
 */
public class WeeklyShiftScheduleActivity extends AppCompatActivity {
    private ActivityWeeklyShiftScheduleBinding binding;
    private final List<MobileExtendedApi.WeeklyShiftItemDto> allShifts = new ArrayList<>();
    private final java.time.LocalDate weekReferenceDate = java.time.LocalDate.now();
    private final String[] weekDateNumbers = WeeklyCalendarHelper.weekDateNumbers(weekReferenceDate);
    private int selectedDayIndex = WeeklyCalendarHelper.dayIndexOfWeek(weekReferenceDate);

    private static final String[] DAYS = WeeklyCalendarHelper.DAY_LABELS;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityWeeklyShiftScheduleBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackWeekly.setOnClickListener(v -> finish());
        binding.btnOpenBranchWeeklyRoster.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(
                                        this,
                                        com.smartattendance.mobile.features.admin
                                                .BranchWeeklyRosterActivity.class)));
        renderDayStrip();
        loadWeeklyShifts();
    }

    private void renderDayStrip() {
        binding.dayStripContainer.removeAllViews();
        for (int i = 0; i < DAYS.length; i++) {
            final int idx = i;
            boolean active = idx == selectedDayIndex;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setBackgroundResource(active ? R.drawable.bg_logo_teal_solid : R.drawable.bg_card_zinc);
            cell.setPadding(6, 18, 6, 18);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(4, 0, 4, 0);
            cell.setLayoutParams(lp);

            TextView tvDay = new TextView(this);
            tvDay.setText(DAYS[i]);
            tvDay.setTextSize(11f);
            tvDay.setTextColor(ContextCompat.getColor(this, active ? R.color.primary_border : R.color.text_secondary));

            TextView tvDate = new TextView(this);
            tvDate.setText(weekDateNumbers[i]);
            tvDate.setTextSize(14f);
            tvDate.setTypeface(null, android.graphics.Typeface.BOLD);
            tvDate.setTextColor(ContextCompat.getColor(this, active ? R.color.white : R.color.text_primary));

            cell.addView(tvDay);
            cell.addView(tvDate);
            cell.setOnClickListener(v -> {
                selectedDayIndex = idx;
                renderDayStrip();
                renderShiftCards();
            });
            binding.dayStripContainer.addView(cell);
        }
    }

    private void loadWeeklyShifts() {
        SecureSessionManager sm = new SecureSessionManager(this);
        MobileExtendedApi api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);
        api.getWeeklyShifts().enqueue(new Callback<ApiEnvelope<List<MobileExtendedApi.WeeklyShiftItemDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.WeeklyShiftItemDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<MobileExtendedApi.WeeklyShiftItemDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    allShifts.clear();
                    allShifts.addAll(response.body().data);
                    runOnUiThread(() -> renderShiftCards());
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.WeeklyShiftItemDto>>> call, @NonNull Throwable t) {
                runOnUiThread(() -> Toast.makeText(WeeklyShiftScheduleActivity.this, "Không tải được lịch phân ca.", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void renderShiftCards() {
        binding.containerWeeklyShifts.removeAllViews();
        int shown = 0;
        for (MobileExtendedApi.WeeklyShiftItemDto shift : allShifts) {
            if (shift.dayIndex != selectedDayIndex) continue;
            shown++;
            binding.containerWeeklyShifts.addView(buildShiftCard(shift));
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("Không có ca làm việc nào được xếp trong ngày này.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 24, 8, 24);
            binding.containerWeeklyShifts.addView(empty);
        }
    }

    private View buildShiftCard(MobileExtendedApi.WeeklyShiftItemDto s) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(34, 28, 34, 28);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 22;
        card.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvTitle.setText(s.title);
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvTitle.setTextSize(15f);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView pill = new TextView(this);
        pill.setText("• " + s.statusLabel);
        pill.setTextSize(11f);
        pill.setPadding(22, 8, 22, 8);
        if ("COMPLETED".equals(s.status)) {
            pill.setBackgroundResource(R.drawable.bg_pill_success);
            pill.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
        } else if ("IN_PROGRESS".equals(s.status)) {
            pill.setBackgroundResource(R.drawable.bg_pill_teal);
            pill.setTextColor(ContextCompat.getColor(this, R.color.primary));
        } else {
            pill.setBackgroundResource(R.drawable.bg_pill_warning);
            pill.setTextColor(ContextCompat.getColor(this, R.color.warning_dark));
        }
        top.addView(tvTitle);
        top.addView(pill);
        card.addView(top);

        TextView tvTime = new TextView(this);
        tvTime.setText(s.timeRange + " • " + s.branchName);
        tvTime.setTextColor(ContextCompat.getColor(this, R.color.primary));
        tvTime.setTextSize(13f);
        tvTime.setTypeface(null, android.graphics.Typeface.BOLD);
        tvTime.setPadding(0, 10, 0, 6);
        card.addView(tvTime);

        TextView tvNote = new TextView(this);
        tvNote.setText(s.note);
        tvNote.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvNote.setTextSize(12f);
        card.addView(tvNote);

        if (s.canSwap) {
            TextView btnSwap = new TextView(this);
            btnSwap.setText("Xin đổi ca / Nhờ đứng ca");
            btnSwap.setGravity(Gravity.CENTER);
            btnSwap.setBackgroundResource(R.drawable.bg_card_zinc);
            btnSwap.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            btnSwap.setTextSize(13f);
            btnSwap.setTypeface(null, android.graphics.Typeface.BOLD);
            btnSwap.setPadding(0, 22, 0, 22);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = 18;
            btnSwap.setLayoutParams(bLp);
            btnSwap.setOnClickListener(v -> {
                Intent i = new Intent(this, ShiftSwapActivity.class);
                i.putExtra(ShiftSwapActivity.EXTRA_SHIFT_ID, s.id);
                String dayMonth = WeeklyCalendarHelper.formatDayMonth(weekReferenceDate, s.dayIndex);
                String dayPrefix = (s.dayLabel != null && !s.dayLabel.isEmpty()) ? s.dayLabel + ", " : "";
                i.putExtra(ShiftSwapActivity.EXTRA_SHIFT_TITLE, s.title + " • " + dayPrefix + dayMonth + " (" + s.timeRange + ")");
                i.putExtra(ShiftSwapActivity.EXTRA_BRANCH_NAME, s.branchName);
                if (s.assignedPosition != null && !s.assignedPosition.isEmpty()) {
                    i.putExtra(ShiftSwapActivity.EXTRA_SHIFT_POSITION, s.assignedPosition);
                }
                startActivity(i);
            });
            card.addView(btnSwap);
        }
        return card;
    }
}
