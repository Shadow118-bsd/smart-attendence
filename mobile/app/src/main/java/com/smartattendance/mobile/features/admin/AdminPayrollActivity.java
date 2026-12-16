package com.smartattendance.mobile.features.admin;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.AdminPlatformApi;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityAdminPayrollBinding;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Quản trị Bảng công & Chốt lương 2 chế độ (M3 Payroll Engine) trực tiếp trên Android.
 */
public class AdminPayrollActivity extends AppCompatActivity {

    private static final String[] MODE_CODES = {"ALL", "MONTHLY_FIXED", "HOURLY_SHIFT"};
    private static final String[] MODE_LABELS = {"Tất cả", "Lương tháng (Full-time)", "Lương giờ / ca (Part-time)"};
    private static final String[] ROUND_CODES = {"ACTUAL_MINUTES", "ROUND_15_MIN", "PER_SHIFT_FLAT"};
    private static final String[] ROUND_LABELS = {
        "Theo phút thực tế", "Làm tròn đối xứng 15 phút", "Khoán trọn gói theo ca"
    };

    private ActivityAdminPayrollBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private String actorRole;

    private YearMonth currentMonth = YearMonth.now(AdminUxFormatter.VN_ZONE);
    private String modeFilter = "ALL";
    private String lastPreviewVersion = null;

    private final List<AdminPlatformApi.PayrollReportRowDto> allReports = new ArrayList<>();
    private final List<AdminPlatformApi.PayrollRunHeaderDto> payrollRuns = new ArrayList<>();
    private final List<AdminPlatformApi.ManagedUserDto> users = new ArrayList<>();
    private final Map<String, String> userNames = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminPayrollBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        actorRole = sessionManager.getUserRole();
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        if (!AdminAccessPolicy.canPreviewPayroll(actorRole)) {
            Toast.makeText(this, "Quản trị vận hành/IT không xử lý bảng lương.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        binding.btnBackAdminPayroll.setOnClickListener(v -> finish());
        binding.btnPayrollPolicy.setVisibility(
                AdminAccessPolicy.canManagePayPolicies(actorRole) ? View.VISIBLE : View.GONE);
        binding.btnPayrollLockRun.setVisibility(
                AdminAccessPolicy.canRunPayroll(actorRole) ? View.VISIBLE : View.GONE);
        binding.tvPayrollMakerCheckerNotice.setVisibility(
                AdminAccessPolicy.canRunPayroll(actorRole) ? View.GONE : View.VISIBLE);

        binding.btnPrevMonth.setOnClickListener(
                v -> {
                    currentMonth = currentMonth.minusMonths(1);
                    lastPreviewVersion = null;
                    binding.containerPayrollPreview.setVisibility(View.GONE);
                    refreshMonthLabelAndLoad();
                });
        binding.btnNextMonth.setOnClickListener(
                v -> {
                    currentMonth = currentMonth.plusMonths(1);
                    lastPreviewVersion = null;
                    binding.containerPayrollPreview.setVisibility(View.GONE);
                    refreshMonthLabelAndLoad();
                });

        binding.btnPayrollPolicy.setOnClickListener(v -> showAssignPolicyDialog());
        binding.btnPayrollPreview.setOnClickListener(v -> runPreview());
        binding.btnPayrollLockRun.setOnClickListener(v -> confirmLockPayroll());

        renderModeFilterChips();
        loadUsers();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshMonthLabelAndLoad();
    }

    private void refreshMonthLabelAndLoad() {
        binding.tvPayrollMonthLabel.setText("Kỳ lương " + currentMonth.toString());
        loadPayrollRuns();
        loadReports();
    }

    private void loadPayrollRuns() {
        adminApi.getPayrollRuns()
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.PayrollRunHeaderDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.PayrollRunHeaderDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.PayrollRunHeaderDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                payrollRuns.clear();
                                                payrollRuns.addAll(res.body().data);
                                                renderPayrollRuns();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.PayrollRunHeaderDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void renderPayrollRuns() {
        binding.containerPayrollRuns.removeAllViews();
        binding.tvPayrollRunsTitle.setText(
                "Lịch sử kỳ chốt lương (" + payrollRuns.size() + ")");
        if (payrollRuns.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Chưa có kỳ chốt lương nào được tạo.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setTextSize(12.5f);
            empty.setPadding(8, 8, 8, 8);
            binding.containerPayrollRuns.addView(empty);
            return;
        }
        boolean canPay = AdminAccessPolicy.canRunPayroll(actorRole);
        for (AdminPlatformApi.PayrollRunHeaderDto run : payrollRuns) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card_zinc);
            card.setPadding(32, 24, 32, 24);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 14;
            card.setLayoutParams(lp);

            boolean isPaid = "PAID".equalsIgnoreCase(run.status);
            boolean isLocked = "LOCKED".equalsIgnoreCase(run.status);
            String statusLabel =
                    isPaid
                            ? "Đã chi trả (PAID)"
                            : (isLocked ? "Đã khóa sổ (LOCKED)" : String.valueOf(run.status));

            TextView title = new TextView(this);
            title.setText(run.periodStart + " → " + run.periodEnd + "  •  " + statusLabel);
            title.setTextColor(
                    ContextCompat.getColor(
                            this,
                            isPaid
                                    ? R.color.success_dark
                                    : (isLocked ? R.color.primary_dark : R.color.text_primary)));
            title.setTextSize(13.5f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            card.addView(title);

            TextView meta = new TextView(this);
            meta.setText(run.payslipCount + " phiếu lương đã phát hành");
            meta.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            meta.setTextSize(12f);
            meta.setPadding(0, 6, 0, 0);
            card.addView(meta);

            if (isLocked && canPay) {
                TextView btnPay = new TextView(this);
                btnPay.setText("Xác nhận đã chi trả (PAID)");
                btnPay.setTextColor(ContextCompat.getColor(this, R.color.white));
                btnPay.setBackgroundResource(R.drawable.bg_pill_teal_solid);
                btnPay.setTextSize(12f);
                btnPay.setTypeface(null, android.graphics.Typeface.BOLD);
                btnPay.setPadding(28, 12, 28, 12);
                LinearLayout.LayoutParams blp =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT);
                blp.topMargin = 12;
                btnPay.setLayoutParams(blp);
                btnPay.setOnClickListener(v -> confirmMarkPaid(run));
                card.addView(btnPay);
            }

            binding.containerPayrollRuns.addView(card);
        }
    }

    private void confirmMarkPaid(AdminPlatformApi.PayrollRunHeaderDto run) {
        new AlertDialog.Builder(this)
                .setTitle("Xác nhận chi trả kỳ lương")
                .setMessage(
                        "Đánh dấu kỳ lương "
                                + run.periodStart
                                + " → "
                                + run.periodEnd
                                + " ("
                                + run.payslipCount
                                + " phiếu lương) đã hoàn tất chuyển khoản (PAID)?")
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Xác nhận đã chi trả",
                        (d, w) ->
                                adminApi.markPayrollRunPaid(run.id)
                                        .enqueue(
                                                new Callback<ApiEnvelope<AdminPlatformApi.PayrollRunResultDto>>() {
                                                    @Override
                                                    public void onResponse(
                                                            @NonNull Call<ApiEnvelope<AdminPlatformApi.PayrollRunResultDto>> call,
                                                            @NonNull Response<ApiEnvelope<AdminPlatformApi.PayrollRunResultDto>> res) {
                                                        runOnUiThread(
                                                                () -> {
                                                                    if (res.isSuccessful()) {
                                                                        Toast.makeText(
                                                                                        AdminPayrollActivity.this,
                                                                                        "Đã chuyển trạng thái kỳ lương sang Đã chi trả (PAID).",
                                                                                        Toast.LENGTH_LONG)
                                                                                .show();
                                                                        loadPayrollRuns();
                                                                        loadReports();
                                                                    } else {
                                                                        Toast.makeText(
                                                                                        AdminPayrollActivity.this,
                                                                                        AdminApiErrorParser.extractMessage(
                                                                                                res,
                                                                                                "Không thể cập nhật trạng thái chi trả."),
                                                                                        Toast.LENGTH_LONG)
                                                                                .show();
                                                                    }
                                                                });
                                                    }

                                                    @Override
                                                    public void onFailure(
                                                            @NonNull Call<ApiEnvelope<AdminPlatformApi.PayrollRunResultDto>> call,
                                                            @NonNull Throwable t) {
                                                        runOnUiThread(
                                                                () ->
                                                                        Toast.makeText(
                                                                                        AdminPayrollActivity.this,
                                                                                        "Lỗi kết nối máy chủ.",
                                                                                        Toast.LENGTH_SHORT)
                                                                                .show());
                                                    }
                                                }))
                .show();
    }

    private void renderModeFilterChips() {
        binding.payrollModeFilterStrip.removeAllViews();
        for (int i = 0; i < MODE_CODES.length; i++) {
            final String code = MODE_CODES[i];
            boolean active = code.equals(modeFilter);
            TextView tv = new TextView(this);
            tv.setText(MODE_LABELS[i]);
            tv.setTextSize(12f);
            tv.setPadding(26, 12, 26, 12);
            tv.setBackgroundResource(active ? R.drawable.bg_pill_teal_solid : R.drawable.bg_pill_neutral);
            tv.setTextColor(ContextCompat.getColor(this, active ? R.color.white : R.color.text_body));
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = 12;
            tv.setLayoutParams(lp);
            tv.setOnClickListener(
                    v -> {
                        modeFilter = code;
                        renderModeFilterChips();
                        renderReports();
                    });
            binding.payrollModeFilterStrip.addView(tv);
        }
    }

    private void loadUsers() {
        adminApi.getUsers(null)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> res) {
                                if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                    users.clear();
                                    users.addAll(res.body().data);
                                    userNames.clear();
                                    for (AdminPlatformApi.ManagedUserDto u : users) {
                                        userNames.put(u.id, u.fullName + " (" + u.employeeCode + ")");
                                    }
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void loadReports() {
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());
        adminApi.getPayrollReports(bounds[0], bounds[1], null)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.PayrollReportRowDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.PayrollReportRowDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.PayrollReportRowDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                allReports.clear();
                                                allReports.addAll(res.body().data);
                                                renderReports();
                                            } else {
                                                Toast.makeText(
                                                                AdminPayrollActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể tải báo cáo bảng lương."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.PayrollReportRowDto>>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                AdminPayrollActivity.this,
                                                                "Lỗi kết nối máy chủ.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void renderReports() {
        binding.containerPayrollReports.removeAllViews();
        BigDecimal totalNet = BigDecimal.ZERO;
        int totalRegMin = 0;
        int totalOtMin = 0;
        int count = 0;

        for (AdminPlatformApi.PayrollReportRowDto r : allReports) {
            if (!"ALL".equals(modeFilter)
                    && (r.employmentType == null || !r.employmentType.equalsIgnoreCase(modeFilter))) {
                continue;
            }
            count++;
            if (r.netAmount != null) totalNet = totalNet.add(r.netAmount);
            totalRegMin += r.regularMinutes;
            totalOtMin += r.otMinutes;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card_zinc);
            card.setPadding(36, 28, 36, 28);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 18;
            card.setLayoutParams(lp);

            TextView title = new TextView(this);
            title.setText(
                    (r.employeeName != null ? r.employeeName : "Nhân sự")
                            + "  •  "
                            + (r.partialSlice ? "Tách theo chi nhánh" : AdminUxFormatter.formatVnd(r.netAmount)));
            title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            title.setTextSize(14.5f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            card.addView(title);

            TextView sub = new TextView(this);
            sub.setText(
                    AdminUxFormatter.formatEmploymentType(r.employmentType)
                            + "  •  "
                            + (r.branchName != null && !r.branchName.isEmpty() ? r.branchName : "Toàn hệ thống")
                            + "\nGiờ chuẩn: "
                            + AdminUxFormatter.formatHours(r.regularMinutes)
                            + " • OT: "
                            + AdminUxFormatter.formatHours(r.otMinutes)
                            + " • Đêm: "
                            + AdminUxFormatter.formatHours(r.nightMinutes));
            sub.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            sub.setTextSize(12.5f);
            sub.setPadding(0, 8, 0, 0);
            card.addView(sub);

            binding.containerPayrollReports.addView(card);
        }

        binding.tvPayrollTotalNet.setText(AdminUxFormatter.formatVnd(totalNet));
        binding.tvPayrollHoursSummary.setText(
                AdminUxFormatter.formatHours(totalRegMin)
                        + " chuẩn • "
                        + AdminUxFormatter.formatHours(totalOtMin)
                        + " OT • "
                        + count
                        + " phiếu lương");
        binding.tvPayrollReportsTitle.setText("Báo cáo phiếu lương trong kỳ (" + count + ")");

        if (count == 0) {
            TextView empty = new TextView(this);
            empty.setText(
                    "Chưa có phiếu lương nào đã khóa sổ trong kỳ "
                            + currentMonth
                            + ". Bấm 'Kiểm tra trước' hoặc '+ Chính sách' để chuẩn bị chốt lương.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 16, 8, 16);
            binding.containerPayrollReports.addView(empty);
        }
    }

    private void runPreview() {
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());
        binding.btnPayrollPreview.setEnabled(false);
        binding.btnPayrollPreview.setText("Đang kiểm tra...");

        adminApi.previewPayrollRun(
                        new AdminPlatformApi.PayrollRunRequest(bounds[0], bounds[1], null, null, null))
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.PayrollPreviewDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.PayrollPreviewDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.PayrollPreviewDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            binding.btnPayrollPreview.setEnabled(true);
                                            binding.btnPayrollPreview.setText("Kiểm tra trước");
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                renderPreview(res.body().data);
                                            } else {
                                                Toast.makeText(
                                                                AdminPayrollActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể kiểm tra kỳ lương."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.PayrollPreviewDto>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () -> {
                                            binding.btnPayrollPreview.setEnabled(true);
                                            binding.btnPayrollPreview.setText("Kiểm tra trước");
                                            Toast.makeText(
                                                            AdminPayrollActivity.this,
                                                            "Lỗi kết nối máy chủ.",
                                                            Toast.LENGTH_SHORT)
                                                    .show();
                                        });
                            }
                        });
    }

    private void renderPreview(AdminPlatformApi.PayrollPreviewDto dto) {
        lastPreviewVersion = dto.previewVersion;
        binding.containerPayrollPreview.setVisibility(View.VISIBLE);
        binding.containerPayrollPreview.removeAllViews();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_banner_teal);
        box.setPadding(32, 26, 32, 26);

        TextView header = new TextView(this);
        int empCount = dto.employees != null ? dto.employees.size() : 0;
        header.setText("Kết quả kiểm tra trước kỳ " + currentMonth + " (" + empCount + " nhân sự)");
        header.setTextColor(ContextCompat.getColor(this, R.color.primary_dark));
        header.setTextSize(13.5f);
        header.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(header);

        if (dto.employees == null || dto.employees.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("Chưa có lịch ca cần chốt trong kỳ này.");
            none.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            none.setTextSize(12.5f);
            none.setPadding(0, 10, 0, 0);
            box.addView(none);
        } else {
            for (AdminPlatformApi.PayrollPreviewEmployeeDto emp : dto.employees) {
                String label = userNames.getOrDefault(emp.employeeId, emp.employeeId.substring(0, 8));
                String statusText;
                int color;
                if (emp.issues == null || emp.issues.isEmpty()) {
                    statusText = "Đủ điều kiện chốt";
                    color = ContextCompat.getColor(this, R.color.success_dark);
                } else {
                    List<String> reasons = new ArrayList<>();
                    for (AdminPlatformApi.PayrollPreviewIssueDto iss : emp.issues) {
                        String translated = AdminUxFormatter.formatPayrollIssue(iss.reason);
                        if (!reasons.contains(translated)) reasons.add(translated);
                    }
                    statusText = String.join(" • ", reasons);
                    color = ContextCompat.getColor(this, R.color.warning_dark);
                }

                TextView line = new TextView(this);
                line.setText("• " + label + " (đến " + emp.due + ")\n   " + statusText);
                line.setTextColor(color);
                line.setTextSize(12f);
                line.setPadding(0, 10, 0, 0);
                box.addView(line);
            }
        }
        binding.containerPayrollPreview.addView(box);
    }

    private void confirmLockPayroll() {
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());
        new AlertDialog.Builder(this)
                .setTitle("Chốt & Khóa sổ kỳ lương")
                .setMessage(
                        "Xác nhận chốt bảng lương kỳ "
                                + bounds[0]
                                + " đến "
                                + bounds[1]
                                + "? Các ngày đã khóa sổ sẽ không thể tự động sửa giờ công.")
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Chốt & Khóa sổ",
                        (d, w) -> {
                            binding.btnPayrollLockRun.setEnabled(false);
                            adminApi.runPayroll(
                                            UUID.randomUUID().toString(),
                                            new AdminPlatformApi.PayrollRunRequest(
                                                    bounds[0], bounds[1], null, lastPreviewVersion, null))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.PayrollRunResultDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.PayrollRunResultDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.PayrollRunResultDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                binding.btnPayrollLockRun.setEnabled(true);
                                                                if (res.isSuccessful()
                                                                        && res.body() != null
                                                                        && res.body().data != null) {
                                                                    Toast.makeText(
                                                                                    AdminPayrollActivity.this,
                                                                                    "Đã chốt "
                                                                                            + res.body().data.payslipCount
                                                                                            + " phiếu lương thành công.",
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                    binding.containerPayrollPreview.setVisibility(View.GONE);
                                                                    loadPayrollRuns();
                                                                    loadReports();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminPayrollActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res,
                                                                                            "Chưa thể chốt kỳ lương. Hãy bấm 'Kiểm tra trước' để xem lý do."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.PayrollRunResultDto>> call,
                                                        @NonNull Throwable t) {
                                                    runOnUiThread(
                                                            () -> {
                                                                binding.btnPayrollLockRun.setEnabled(true);
                                                                Toast.makeText(
                                                                                AdminPayrollActivity.this,
                                                                                "Lỗi kết nối máy chủ.",
                                                                                Toast.LENGTH_SHORT)
                                                                        .show();
                                                            });
                                                }
                                            });
                        })
                .show();
    }

    private void showAssignPolicyDialog() {
        if (users.isEmpty()) {
            Toast.makeText(this, "Đang tải danh sách nhân sự, thử lại sau giây lát.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        List<String> uLabels = new ArrayList<>();
        for (AdminPlatformApi.ManagedUserDto u : users) {
            uLabels.add(u.fullName + " (" + u.employeeCode + ")");
        }
        Spinner spnUser = new Spinner(this);
        spnUser.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, uLabels));

        EditText edtPolicyName = makeInput("Tên chính sách lương", InputType.TYPE_CLASS_TEXT);
        edtPolicyName.setText("Chính sách lương cơ bản");

        Spinner spnMode = new Spinner(this);
        spnMode.setAdapter(
                new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        new String[] {"Lương tháng cố định", "Lương giờ / Theo ca"}));

        Spinner spnRounding = new Spinner(this);
        spnRounding.setAdapter(
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ROUND_LABELS));

        EditText edtRate = makeInput("Mức lương / Đơn giá (VNĐ)", InputType.TYPE_CLASS_NUMBER);
        edtRate.setText("12000000");

        form.addView(spnUser);
        form.addView(edtPolicyName);
        form.addView(spnMode);
        form.addView(spnRounding);
        form.addView(edtRate);

        new AlertDialog.Builder(this)
                .setTitle("Gán chính sách lương (" + currentMonth + ")")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu chính sách",
                        (d, w) -> {
                            AdminPlatformApi.ManagedUserDto target =
                                    users.get(spnUser.getSelectedItemPosition());
                            String mode = spnMode.getSelectedItemPosition() == 0 ? "MONTHLY_FIXED" : "HOURLY_SHIFT";
                            String rounding =
                                    "MONTHLY_FIXED".equals(mode)
                                            ? "ACTUAL_MINUTES"
                                            : ROUND_CODES[spnRounding.getSelectedItemPosition()];
                            BigDecimal rate;
                            try {
                                rate = new BigDecimal(edtRate.getText().toString().trim());
                            } catch (Exception e) {
                                Toast.makeText(this, "Mức lương không hợp lệ.", Toast.LENGTH_SHORT).show();
                                return;
                            }

                            adminApi.upsertPayPolicy(
                                            UUID.randomUUID().toString(),
                                            UUID.randomUUID().toString(),
                                            new AdminPlatformApi.PayPolicyRequest(
                                                    edtPolicyName.getText().toString().trim(),
                                                    mode,
                                                    rate,
                                                    rounding,
                                                    bounds[0],
                                                    bounds[1],
                                                    Collections.singletonList(target.id),
                                                    0L))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.PayPolicyUpdatedDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.PayPolicyUpdatedDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.PayPolicyUpdatedDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminPayrollActivity.this,
                                                                                    "Đã gán chính sách lương thành công.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminPayrollActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res,
                                                                                            "Không thể lưu chính sách lương."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.PayPolicyUpdatedDto>> call,
                                                        @NonNull Throwable t) {
                                                    runOnUiThread(
                                                            () ->
                                                                    Toast.makeText(
                                                                                    AdminPayrollActivity.this,
                                                                                    "Lỗi kết nối máy chủ.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show());
                                                }
                                            });
                        })
                .show();
    }

    private EditText makeInput(String hint, int inputType) {
        EditText edt = new EditText(this);
        edt.setHint(hint);
        edt.setInputType(inputType);
        edt.setTextSize(14f);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 14;
        edt.setLayoutParams(lp);
        return edt;
    }
}
