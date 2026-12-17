package com.smartattendance.mobile.features.payroll;

import android.content.ContentValues;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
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

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình 12 / Payslip (Monthly & Hourly — tự động khóa đúng 1 chế độ cho Employee, Manager
 * Hybrid mới xem cả 2, hỗ trợ xuất file PDF thật bằng Android PdfDocument). Implements: FR-006,
 * FR-007.
 */
public class PayslipActivity extends AppCompatActivity {
    private ActivityPayslipBinding binding;
    private SecureSessionManager sessionManager;
    private final List<MobileExtendedApi.PayslipDetailDto> slips = new ArrayList<>();
    private MobileExtendedApi.PayslipDetailDto currentSlip;
    private String selectedMode = "MONTHLY_FIXED";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPayslipBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackPayslip.setOnClickListener(v -> finish());

        sessionManager = new SecureSessionManager(this);
        selectedMode =
                SecureSessionManager.isHourlyShiftWorker(sessionManager.getEmploymentType())
                        ? "HOURLY_SHIFT"
                        : "MONTHLY_FIXED";

        boolean allowDualSwitch = sessionManager.isManagerOrOwner();
        binding.payModeSwitchBox.setVisibility(allowDualSwitch ? View.VISIBLE : View.GONE);

        binding.tabPayMonthly.setOnClickListener(v -> selectMode("MONTHLY_FIXED"));
        binding.tabPayHourly.setOnClickListener(v -> selectMode("HOURLY_SHIFT"));
        binding.btnDownloadPayslipPdf.setOnClickListener(v -> exportCurrentSlipPdf());

        MobileExtendedApi api =
                ApiClient.createExtendedApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        api.getPayslipDetails()
                .enqueue(
                        new Callback<ApiEnvelope<List<MobileExtendedApi.PayslipDetailDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull
                                            Call<
                                                            ApiEnvelope<
                                                                    List<
                                                                            MobileExtendedApi
                                                                                    .PayslipDetailDto>>>
                                                    call,
                                    @NonNull
                                            Response<
                                                            ApiEnvelope<
                                                                    List<
                                                                            MobileExtendedApi
                                                                                    .PayslipDetailDto>>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().data != null) {
                                    slips.clear();
                                    slips.addAll(response.body().data);
                                    runOnUiThread(() -> selectMode(selectedMode));
                                } else {
                                    runOnUiThread(() -> renderEmptyState());
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull
                                            Call<
                                                            ApiEnvelope<
                                                                    List<
                                                                            MobileExtendedApi
                                                                                    .PayslipDetailDto>>>
                                                    call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () -> {
                                            renderEmptyState();
                                            Toast.makeText(
                                                            PayslipActivity.this,
                                                            "Không tải được phiếu lương.",
                                                            Toast.LENGTH_SHORT)
                                                    .show();
                                        });
                            }
                        });
    }

    private void selectMode(String mode) {
        selectedMode = mode;
        boolean monthly = "MONTHLY_FIXED".equals(mode);
        binding.tabPayMonthly.setBackgroundResource(monthly ? R.drawable.bg_segmented_active : 0);
        binding.tabPayMonthly.setTextColor(
                ContextCompat.getColor(
                        this, monthly ? R.color.text_primary : R.color.text_secondary));
        binding.tabPayHourly.setBackgroundResource(!monthly ? R.drawable.bg_segmented_active : 0);
        binding.tabPayHourly.setTextColor(
                ContextCompat.getColor(
                        this, !monthly ? R.color.text_primary : R.color.text_secondary));

        MobileExtendedApi.PayslipDetailDto target = null;
        for (MobileExtendedApi.PayslipDetailDto s : slips) {
            if (mode.equals(s.mode)) {
                target = s;
                break;
            }
        }
        if (target == null && !slips.isEmpty()) target = slips.get(0);
        if (target != null) {
            currentSlip = target;
            renderSlip(target);
        } else {
            currentSlip = null;
            renderEmptyState();
        }
    }

    private void renderEmptyState() {
        binding.tvPayslipPeriod.setText("Chưa có kỳ lương chốt");
        binding.tvNetPayHeader.setText("THỰC LĨNH");
        binding.tvNetPay.setText("0 đ");
        binding.tvPayrollSummary.setText("Chưa có phiếu lương nào đã chốt (LOCKED/PAID).");
        binding.containerPayslipLines.removeAllViews();
    }

    private void renderSlip(MobileExtendedApi.PayslipDetailDto slip) {
        String period = slip.periodLabel != null ? slip.periodLabel : "";
        binding.tvPayslipPeriod.setText(period);
        binding.tvNetPayHeader.setText("THỰC LĨNH " + period.toUpperCase(Locale.ROOT));
        binding.tvNetPay.setText(slip.netAmountLabel != null ? slip.netAmountLabel : "0 đ");
        binding.tvPayrollSummary.setText(slip.summaryLine != null ? slip.summaryLine : "");

        binding.containerPayslipLines.removeAllViews();
        if (slip.items == null) return;
        for (MobileExtendedApi.PayslipLineItemDto line : slip.items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, 14, 0, 14);

            TextView tvLabel = new TextView(this);
            tvLabel.setLayoutParams(
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tvLabel.setText(line.label);
            tvLabel.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tvLabel.setTextSize(13f);

            TextView tvAmt = new TextView(this);
            tvAmt.setText(line.amountLabel);
            tvAmt.setTextSize(13f);
            tvAmt.setTypeface(null, android.graphics.Typeface.BOLD);
            int colorRes =
                    "POSITIVE".equals(line.tone)
                            ? R.color.success
                            : ("NEGATIVE".equals(line.tone)
                                    ? R.color.danger
                                    : R.color.text_primary);
            tvAmt.setTextColor(ContextCompat.getColor(this, colorRes));

            row.addView(tvLabel);
            row.addView(tvAmt);
            binding.containerPayslipLines.addView(row);
        }
    }

    private void exportCurrentSlipPdf() {
        if (currentSlip == null) {
            Toast.makeText(this, "Chưa có phiếu lương đã chốt để xuất PDF.", Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        String safePeriod =
                (currentSlip.periodLabel != null ? currentSlip.periodLabel : "ky_luong")
                        .replaceAll("[^a-zA-Z0-9_-]", "_");
        String fileName = "PhieuLuong_" + safePeriod + ".pdf";

        PdfDocument doc = new PdfDocument();
        try {
            PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(595, 842, 1).create();
            PdfDocument.Page page = doc.startPage(pageInfo);
            Canvas canvas = page.getCanvas();

            Paint titlePaint = new Paint();
            titlePaint.setColor(Color.BLACK);
            titlePaint.setTextSize(18f);
            titlePaint.setFakeBoldText(true);

            Paint bodyPaint = new Paint();
            bodyPaint.setColor(Color.DKGRAY);
            bodyPaint.setTextSize(12f);

            Paint boldPaint = new Paint();
            boldPaint.setColor(Color.BLACK);
            boldPaint.setTextSize(13f);
            boldPaint.setFakeBoldText(true);

            int y = 56;
            canvas.drawText("SMARTATTENDANCE — PHIẾU LƯƠNG", 40, y, titlePaint);
            y += 28;
            canvas.drawText(
                    "Nhân viên: "
                            + sessionManager.getUserName()
                            + " ("
                            + sessionManager.getUserCode()
                            + ")",
                    40,
                    y,
                    bodyPaint);
            y += 20;
            canvas.drawText("Kỳ lương: " + currentSlip.periodLabel, 40, y, bodyPaint);
            y += 20;
            canvas.drawText(
                    "Tóm tắt: " + (currentSlip.summaryLine != null ? currentSlip.summaryLine : ""),
                    40,
                    y,
                    bodyPaint);
            y += 30;
            canvas.drawText("THỰC LĨNH: " + currentSlip.netAmountLabel, 40, y, titlePaint);
            y += 30;

            if (currentSlip.items != null) {
                for (MobileExtendedApi.PayslipLineItemDto line : currentSlip.items) {
                    if (y > 780) break;
                    canvas.drawText(line.label != null ? line.label : "", 40, y, bodyPaint);
                    canvas.drawText(
                            line.amountLabel != null ? line.amountLabel : "", 380, y, boldPaint);
                    y += 22;
                }
            }
            doc.finishPage(page);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri =
                        getContentResolver()
                                .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IllegalStateException("Không thể tạo tệp PDF.");
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IllegalStateException("Không mở được luồng ghi PDF.");
                    doc.writeTo(out);
                }
            } else {
                File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir != null && !dir.exists()) dir.mkdirs();
                File outFile = new File(dir, fileName);
                try (FileOutputStream out = new FileOutputStream(outFile)) {
                    doc.writeTo(out);
                }
            }
            Toast.makeText(this, "Đã lưu phiếu lương PDF: " + fileName, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Không thể xuất tệp PDF lúc này.", Toast.LENGTH_LONG).show();
        } finally {
            doc.close();
        }
    }
}
