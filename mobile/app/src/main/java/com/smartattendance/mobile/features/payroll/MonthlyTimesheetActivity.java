package com.smartattendance.mobile.features.payroll;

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
import com.smartattendance.mobile.databinding.ActivityMonthlyTimesheetBinding;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 11 / Monthly Timesheet (Bảng chấm công tháng) -> nối sang 12 / Phiếu lương.
 */
public class MonthlyTimesheetActivity extends AppCompatActivity {
    private ActivityMonthlyTimesheetBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMonthlyTimesheetBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackTimesheet.setOnClickListener(v -> finish());
        binding.btnOpenPayslip.setOnClickListener(v -> startActivity(new Intent(this, PayslipActivity.class)));

        SecureSessionManager sm = new SecureSessionManager(this);
        MobileExtendedApi api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);
        api.getTimesheetDetails().enqueue(new Callback<ApiEnvelope<MobileExtendedApi.TimesheetDetailDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<MobileExtendedApi.TimesheetDetailDto>> call,
                                   @NonNull Response<ApiEnvelope<MobileExtendedApi.TimesheetDetailDto>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    runOnUiThread(() -> render(response.body().data));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<MobileExtendedApi.TimesheetDetailDto>> call, @NonNull Throwable t) {
                runOnUiThread(() -> Toast.makeText(MonthlyTimesheetActivity.this, "Không tải được bảng chấm công.", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void render(MobileExtendedApi.TimesheetDetailDto dto) {
        binding.tvTimesheetPeriod.setText(dto.periodLabel);
        binding.tvKpiWorkDays.setText(dto.workDaysLabel);
        binding.tvKpiTotalHours.setText(dto.totalHoursLabel);
        binding.tvKpiWarnings.setText(String.valueOf(dto.warningCount));

        binding.containerTimesheetEntries.removeAllViews();
        if (dto.entries == null) return;
        for (MobileExtendedApi.TimesheetDayEntryDto entry : dto.entries) {
            binding.containerTimesheetEntries.addView(buildEntryCard(entry));
        }
    }

    private View buildEntryCard(MobileExtendedApi.TimesheetDayEntryDto e) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(34, 26, 34, 26);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 20;
        card.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvTitle.setText(e.dateAndShift);
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvTitle.setTextSize(14f);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView pill = new TextView(this);
        pill.setText(e.badgeLabel);
        pill.setTextSize(11f);
        pill.setPadding(22, 7, 22, 7);
        if ("WARNING".equals(e.badgeTone)) {
            pill.setBackgroundResource(R.drawable.bg_pill_warning);
            pill.setTextColor(ContextCompat.getColor(this, R.color.warning_dark));
        } else if ("TEAL".equals(e.badgeTone)) {
            pill.setBackgroundResource(R.drawable.bg_pill_teal);
            pill.setTextColor(ContextCompat.getColor(this, R.color.primary));
        } else {
            pill.setBackgroundResource(R.drawable.bg_pill_success);
            pill.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
        }
        top.addView(tvTitle);
        top.addView(pill);
        card.addView(top);

        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        bot.setPadding(0, 12, 0, 0);

        TextView tvBreak = new TextView(this);
        tvBreak.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvBreak.setText(e.timeBreakdown);
        tvBreak.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvBreak.setTextSize(12f);

        TextView tvHours = new TextView(this);
        tvHours.setText(e.hoursLabel);
        tvHours.setTextColor(ContextCompat.getColor(this, R.color.primary));
        tvHours.setTextSize(14f);
        tvHours.setTypeface(null, android.graphics.Typeface.BOLD);

        bot.addView(tvBreak);
        bot.addView(tvHours);
        card.addView(bot);
        return card;
    }
}
