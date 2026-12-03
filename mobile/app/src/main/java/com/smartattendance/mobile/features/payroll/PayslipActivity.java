package com.smartattendance.mobile.features.payroll;

import android.os.Bundle;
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
import com.smartattendance.mobile.databinding.ActivityPayslipBinding;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 12 / Payslip (Monthly & Hourly — tự động khóa đúng 1 chế độ cho Employee, Manager Hybrid mới xem cả 2).
 */
public class PayslipActivity extends AppCompatActivity {
    private ActivityPayslipBinding binding;
    private final List<MobileExtendedApi.PayslipDetailDto> slips = new ArrayList<>();
    private String selectedMode = "MONTHLY_FIXED";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPayslipBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackPayslip.setOnClickListener(v -> finish());

        SecureSessionManager sm = new SecureSessionManager(this);
        selectedMode = SecureSessionManager.isHourlyShiftWorker(sm.getEmploymentType())
                ? "HOURLY_SHIFT"
                : "MONTHLY_FIXED";

        boolean allowDualSwitch = sm.isManagerOrOwner();
        binding.payModeSwitchBox.setVisibility(allowDualSwitch ? View.VISIBLE : View.GONE);

        binding.tabPayMonthly.setOnClickListener(v -> selectMode("MONTHLY_FIXED"));
        binding.tabPayHourly.setOnClickListener(v -> selectMode("HOURLY_SHIFT"));
        binding.btnDownloadPayslipPdf.setOnClickListener(v ->
                Toast.makeText(this, "Đã tạo bản PDF phiếu lương " + binding.tvPayslipPeriod.getText() + ".", Toast.LENGTH_SHORT).show());

        MobileExtendedApi api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);
        api.getPayslipDetails().enqueue(new Callback<ApiEnvelope<List<MobileExtendedApi.PayslipDetailDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.PayslipDetailDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<MobileExtendedApi.PayslipDetailDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    slips.clear();
                    slips.addAll(response.body().data);
                    runOnUiThread(() -> selectMode(selectedMode));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.PayslipDetailDto>>> call, @NonNull Throwable t) {
                runOnUiThread(() -> Toast.makeText(PayslipActivity.this, "Không tải được phiếu lương.", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void selectMode(String mode) {
        selectedMode = mode;
        boolean monthly = "MONTHLY_FIXED".equals(mode);
        binding.tabPayMonthly.setBackgroundResource(monthly ? R.drawable.bg_segmented_active : 0);
        binding.tabPayMonthly.setTextColor(ContextCompat.getColor(this, monthly ? R.color.text_primary : R.color.text_secondary));
        binding.tabPayHourly.setBackgroundResource(!monthly ? R.drawable.bg_segmented_active : 0);
        binding.tabPayHourly.setTextColor(ContextCompat.getColor(this, !monthly ? R.color.text_primary : R.color.text_secondary));

        MobileExtendedApi.PayslipDetailDto target = null;
        for (MobileExtendedApi.PayslipDetailDto s : slips) {
            if (mode.equals(s.mode)) {
                target = s;
                break;
            }
        }
        if (target == null && !slips.isEmpty()) target = slips.get(0);
        if (target != null) renderSlip(target);
    }

    private void renderSlip(MobileExtendedApi.PayslipDetailDto slip) {
        binding.tvPayslipPeriod.setText(slip.periodLabel);
        binding.tvNetPayHeader.setText("THỰC LĨNH " + slip.periodLabel.toUpperCase());
        binding.tvNetPay.setText(slip.netAmountLabel);
        binding.tvPayrollSummary.setText(slip.summaryLine);

        binding.containerPayslipLines.removeAllViews();
        if (slip.items == null) return;
        for (MobileExtendedApi.PayslipLineItemDto line : slip.items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 14, 0, 14);

            TextView tvLabel = new TextView(this);
            tvLabel.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tvLabel.setText(line.label);
            tvLabel.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tvLabel.setTextSize(13f);

            TextView tvAmt = new TextView(this);
            tvAmt.setText(line.amountLabel);
            tvAmt.setTextSize(13f);
            tvAmt.setTypeface(null, android.graphics.Typeface.BOLD);
            int colorRes = "POSITIVE".equals(line.tone) ? R.color.success
                    : ("NEGATIVE".equals(line.tone) ? R.color.danger : R.color.text_primary);
            tvAmt.setTextColor(ContextCompat.getColor(this, colorRes));

            row.addView(tvLabel);
            row.addView(tvAmt);
            binding.containerPayslipLines.addView(row);
        }
    }
}
