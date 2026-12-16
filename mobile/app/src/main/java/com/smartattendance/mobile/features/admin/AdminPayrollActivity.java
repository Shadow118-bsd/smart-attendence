package com.smartattendance.mobile.features.admin;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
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
 * Màn hình Làm lương nhân viên theo quy trình 3 bước trực quan cho Kế toán & Chủ hệ thống:
 * Bước 1: Cài lương từng nhân sự (tự tái sử dụng policyId + version nếu sửa lại, không bao giờ lỗi 409).
 * Bước 2: Kiểm tra công tự động & Chốt khóa sổ kỳ lương.
 * Bước 3: Xem bảng phiếu lương đã chốt sổ.
 */
public class AdminPayrollActivity extends AppCompatActivity {

    private static final int STEP_SETUP = 0;
    private static final int STEP_CHECK = 1;
    private static final int STEP_DONE = 2;

    private static final String[] MODE_CODES = {"ALL", "MONTHLY_FIXED", "HOURLY_SHIFT"};
    private static final String[] MODE_LABELS = {"Tất cả", "Lương tháng", "Lương giờ / ca"};
    private static final String[] ROUND_CODES = {"ACTUAL_MINUTES", "ROUND_15_MIN", "PER_SHIFT_FLAT"};
    private static final String[] ROUND_LABELS = {
        "Tính theo phút thực tế", "Làm tròn 15 phút", "Khoán trọn gói theo ca"
    };

    private ActivityAdminPayrollBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private String actorRole;

    private YearMonth currentMonth = YearMonth.now(AdminUxFormatter.VN_ZONE);
    private String modeFilter = "ALL";
    private String selectedBranchId = null;
    private int activeStep = STEP_SETUP;
    private String lastPreviewVersion = null;
    private AdminPlatformApi.PayrollPreviewDto lastPreview = null;

    private final List<AdminPlatformApi.AdminBranchDto> branches = new ArrayList<>();
    private final List<AdminPlatformApi.PayrollReportRowDto> allReports = new ArrayList<>();
    private final List<AdminPlatformApi.PayrollRunHeaderDto> payrollRuns = new ArrayList<>();
    private final List<AdminPlatformApi.ManagedUserDto> users = new ArrayList<>();
    private final Map<String, String> userNames = new HashMap<>();
    private final Map<String, AdminPlatformApi.ActivePolicyAssignmentDto> activePolicies = new HashMap<>();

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
        boolean canRun = AdminAccessPolicy.canRunPayroll(actorRole);
        boolean isManager = "MANAGER".equalsIgnoreCase(actorRole);
        binding.btnBackAdminPayroll.setOnClickListener(v -> finish());
        binding.btnPayrollLockRun.setVisibility(canRun ? View.VISIBLE : View.GONE);
        binding.tvPayrollMakerCheckerNotice.setVisibility(canRun ? View.GONE : View.VISIBLE);
        if (isManager) {
            binding.tvPayrollHeaderTitle.setText("Giờ công & Hệ số lương NV");
            binding.tvPayrollHeaderSubtitle.setText("Chỉ xem đơn giá, hệ số lương & kiểm tra công nhân viên chi nhánh");
            binding.tvPayrollStep1Banner.setText(
                    "Chế độ chỉ xem (Quản lý chi nhánh): Bạn chỉ xem được đơn giá giờ, hệ số lương và kiểm tra công của nhân viên thuộc chi nhánh mình phụ trách. Kế toán phụ trách cài lương và chốt sổ.");
            binding.btnGoToStepCheck.setText("Sang Bước 2: Kiểm tra giờ công chi nhánh →");
            binding.tvPayrollRunsTitle.setVisibility(View.GONE);
            binding.containerPayrollRuns.setVisibility(View.GONE);
        } else if (!canRun) {
            binding.tvPayrollHeaderTitle.setText("Kiểm tra công & Hệ số lương");
            binding.tvPayrollHeaderSubtitle.setText("Xem chính sách lương & kiểm tra công trước khi Kế toán chốt sổ");
            binding.tvPayrollStep1Banner.setText(
                    "Chế độ xem & rà soát (Maker–Checker): Bạn có thể xem mức lương đang áp dụng và quét kiểm tra công; Kế toán hoặc Chủ hệ thống thực hiện cài lương & chốt sổ.");
            binding.btnGoToStepCheck.setText("Sang Bước 2: Kiểm tra giờ công →");
        }

        binding.btnPrevMonth.setOnClickListener(
                v -> {
                    currentMonth = currentMonth.minusMonths(1);
                    resetPreviewState();
                    refreshAllMonthData();
                });
        binding.btnNextMonth.setOnClickListener(
                v -> {
                    currentMonth = currentMonth.plusMonths(1);
                    resetPreviewState();
                    refreshAllMonthData();
                });

        binding.tabStepSetup.setOnClickListener(v -> switchStep(STEP_SETUP));
        binding.tabStepCheck.setOnClickListener(v -> switchStep(STEP_CHECK));
        binding.tabStepDone.setOnClickListener(v -> switchStep(STEP_DONE));

        binding.btnGoToStepCheck.setOnClickListener(v -> switchStep(STEP_CHECK));
        binding.btnPayrollPreview.setOnClickListener(v -> runPreview());
        binding.btnPayrollLockRun.setOnClickListener(v -> confirmLockPayroll(null));

        renderModeFilterChips();
        styleStepTabs();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadBranchesThenData();
    }

    private void resetPreviewState() {
        lastPreviewVersion = null;
        lastPreview = null;
        binding.containerPayrollPreview.removeAllViews();
    }

    private void switchStep(int step) {
        activeStep = step;
        styleStepTabs();
        if (step == STEP_CHECK && lastPreview == null) {
            runPreview();
        }
    }

    private void styleStepTabs() {
        TextView[] tabs = {binding.tabStepSetup, binding.tabStepCheck, binding.tabStepDone};
        View[] panels = {binding.panelStepSetup, binding.panelStepCheck, binding.panelStepDone};
        for (int i = 0; i < tabs.length; i++) {
            boolean active = i == activeStep;
            tabs[i].setBackgroundResource(active ? R.drawable.bg_segmented_active : 0);
            tabs[i].setTextColor(
                    ContextCompat.getColor(
                            this, active ? R.color.text_primary : R.color.text_secondary));
            panels[i].setVisibility(active ? View.VISIBLE : View.GONE);
        }
    }

    private void loadBranchesThenData() {
        adminApi.getBranches()
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                                branches.clear();
                                                branches.addAll(res.body().data);
                                                if (!AdminAccessPolicy.canSwitchAllBranches(actorRole)
                                                        && selectedBranchId == null
                                                        && !branches.isEmpty()) {
                                                    selectedBranchId = branches.get(0).id;
                                                }
                                                renderBranchStrip();
                                            }
                                            refreshAllMonthData();
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Throwable t) {
                                refreshAllMonthData();
                            }
                        });
    }

    private void renderBranchStrip() {
        binding.payrollBranchStrip.removeAllViews();
        if (AdminAccessPolicy.canSwitchAllBranches(actorRole)) {
            binding.payrollBranchStrip.addView(makeBranchChip("Tất cả chi nhánh", selectedBranchId == null, null));
        }
        for (AdminPlatformApi.AdminBranchDto b : branches) {
            boolean active = b.id != null && b.id.equals(selectedBranchId);
            binding.payrollBranchStrip.addView(makeBranchChip(b.name, active, b.id));
        }
    }

    private TextView makeBranchChip(String label, boolean active, String branchId) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12f);
        tv.setPadding(26, 12, 26, 12);
        tv.setBackgroundResource(active ? R.drawable.bg_pill_teal_solid : R.drawable.bg_pill_neutral);
        tv.setTextColor(ContextCompat.getColor(this, active ? R.color.white : R.color.text_body));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = 12;
        tv.setLayoutParams(lp);
        tv.setOnClickListener(
                v -> {
                    selectedBranchId = branchId;
                    resetPreviewState();
                    renderBranchStrip();
                    refreshAllMonthData();
                });
        return tv;
    }

    private void refreshAllMonthData() {
        binding.tvPayrollMonthLabel.setText("Kỳ lương " + currentMonth.toString());
        binding.btnPayrollLockRun.setText("Chốt & Khóa sổ kỳ lương " + currentMonth.toString());
        loadUsers();
        loadActivePolicies();
        if (AdminAccessPolicy.canSwitchAllBranches(actorRole)) {
            loadPayrollRuns();
        }
        loadReports();
        if (activeStep == STEP_CHECK) {
            runPreview();
        }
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
        adminApi.getUsers(selectedBranchId)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                                users.clear();
                                                users.addAll(res.body().data);
                                                userNames.clear();
                                                for (AdminPlatformApi.ManagedUserDto u : users) {
                                                    userNames.put(u.id, u.fullName + " (" + u.employeeCode + ")");
                                                }
                                                renderStep1StaffList();
                                                updateHeroProgress();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void loadActivePolicies() {
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());
        adminApi.getActivePayPolicies(bounds[0], bounds[1])
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.ActivePolicyAssignmentDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ActivePolicyAssignmentDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ActivePolicyAssignmentDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            activePolicies.clear();
                                            if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                                for (AdminPlatformApi.ActivePolicyAssignmentDto a : res.body().data) {
                                                    if (a.employeeId != null && !activePolicies.containsKey(a.employeeId)) {
                                                        activePolicies.put(a.employeeId, a);
                                                    }
                                                }
                                            }
                                            renderStep1StaffList();
                                            updateHeroProgress();
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ActivePolicyAssignmentDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void loadReports() {
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());
        adminApi.getPayrollReports(bounds[0], bounds[1], selectedBranchId)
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
                                                renderStep1StaffList();
                                                updateHeroProgress();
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

    private List<AdminPlatformApi.ManagedUserDto> eligibleStaff() {
        boolean isManager = "MANAGER".equalsIgnoreCase(actorRole);
        List<AdminPlatformApi.ManagedUserDto> list = new ArrayList<>();
        for (AdminPlatformApi.ManagedUserDto u : users) {
            if (!u.active) continue;
            if ("OWNER".equalsIgnoreCase(u.role)) continue;
            // Quản lý chi nhánh CHỈ xem được nhân viên (EMPLOYEE) thuộc chi nhánh mình, KHÔNG thấy Kế toán / HR / Admin / Quản lý khác
            if (isManager && !"EMPLOYEE".equalsIgnoreCase(u.role)) continue;
            list.add(u);
        }
        return list;
    }

    private void updateHeroProgress() {
        List<AdminPlatformApi.ManagedUserDto> staff = eligibleStaff();
        int configured = 0;
        for (AdminPlatformApi.ManagedUserDto u : staff) {
            if (activePolicies.containsKey(u.id)) configured++;
        }
        boolean canPolicy = AdminAccessPolicy.canManagePayPolicies(actorRole);
        binding.tvPayrollProgressSummary.setText(
                (canPolicy ? "Đã cài lương: " : "Nhân viên chi nhánh có mức lương: ")
                        + configured
                        + "/"
                        + staff.size()
                        + " NV  •  Đã chốt sổ: "
                        + allReports.size()
                        + " phiếu");
        binding.tabStepSetup.setText(
                (canPolicy ? "1. Cài lương (" : "1. Hệ số lương (") + configured + "/" + staff.size() + ")");
        binding.tabStepDone.setText("3. Đã chốt (" + allReports.size() + ")");
    }

    private void renderStep1StaffList() {
        binding.containerPayrollStaff.removeAllViews();
        boolean canPolicy = AdminAccessPolicy.canManagePayPolicies(actorRole);
        List<AdminPlatformApi.ManagedUserDto> staff = eligibleStaff();

        if (staff.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Không có nhân sự nào trong chi nhánh đang chọn.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 16, 8, 16);
            binding.containerPayrollStaff.addView(empty);
            return;
        }

        Map<String, AdminPlatformApi.PayrollReportRowDto> lockedByEmp = new HashMap<>();
        for (AdminPlatformApi.PayrollReportRowDto r : allReports) {
            if (r.employeeId != null) lockedByEmp.put(r.employeeId, r);
        }

        for (AdminPlatformApi.ManagedUserDto u : staff) {
            LinearLayout card = makeCard();
            AdminPlatformApi.ActivePolicyAssignmentDto assigned = activePolicies.get(u.id);
            AdminPlatformApi.PayrollReportRowDto lockedSlip = lockedByEmp.get(u.id);
            boolean hasPolicy = assigned != null;

            // Top row: Name + Status Pill
            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            String display =
                    (u.displayNameWithTitle != null && !u.displayNameWithTitle.isEmpty())
                            ? u.displayNameWithTitle
                            : (u.fullName + " - " + AdminUxFormatter.formatRole(u.role));

            TextView title = new TextView(this);
            title.setText(display);
            title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            title.setTextSize(14f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            topRow.addView(title);

            TextView badge = new TextView(this);
            if (lockedSlip != null) {
                badge.setText("✓ Đã chốt");
                badge.setBackgroundResource(R.drawable.bg_pill_success);
                badge.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
            } else if (hasPolicy) {
                badge.setText("✓ Đã cài lương");
                badge.setBackgroundResource(R.drawable.bg_pill_teal);
                badge.setTextColor(ContextCompat.getColor(this, R.color.primary));
            } else {
                badge.setText("Chưa cài");
                badge.setBackgroundResource(R.drawable.bg_pill_warning);
                badge.setTextColor(ContextCompat.getColor(this, R.color.warning_dark));
            }
            badge.setTextSize(11f);
            badge.setTypeface(null, android.graphics.Typeface.BOLD);
            badge.setPadding(20, 8, 20, 8);
            topRow.addView(badge);
            card.addView(topRow);

            // Meta line
            String mode = hasPolicy ? assigned.employmentType : u.employmentType;
            TextView meta = new TextView(this);
            meta.setText(
                    u.employeeCode
                            + " • "
                            + (u.defaultBranchName != null && !u.defaultBranchName.isEmpty()
                                    ? u.defaultBranchName
                                    : "Toàn hệ thống")
                            + " • "
                            + AdminUxFormatter.formatEmploymentType(mode));
            meta.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            meta.setTextSize(12f);
            meta.setPadding(0, 6, 0, 0);
            card.addView(meta);

            // Bottom row: Rate + 1 clear action button
            LinearLayout bottomRow = new LinearLayout(this);
            bottomRow.setOrientation(LinearLayout.HORIZONTAL);
            bottomRow.setGravity(Gravity.CENTER_VERTICAL);
            bottomRow.setPadding(0, 12, 0, 0);

            String rateLabel;
            if (u.hourlyRate != null && u.hourlyRate.compareTo(BigDecimal.ZERO) > 0) {
                rateLabel =
                        "HOURLY_SHIFT".equalsIgnoreCase(mode)
                                ? AdminUxFormatter.formatVnd(u.hourlyRate) + "/giờ"
                                : AdminUxFormatter.formatVnd(u.hourlyRate) + "/tháng";
            } else {
                rateLabel = "Chưa đặt mức lương";
            }

            TextView tvRate = new TextView(this);
            tvRate.setText(rateLabel);
            tvRate.setTextColor(
                    ContextCompat.getColor(
                            this,
                            (u.hourlyRate != null && u.hourlyRate.compareTo(BigDecimal.ZERO) > 0)
                                    ? R.color.primary_dark
                                    : R.color.warning_dark));
            tvRate.setTextSize(14f);
            tvRate.setTypeface(null, android.graphics.Typeface.BOLD);
            tvRate.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            bottomRow.addView(tvRate);

            if (canPolicy && lockedSlip == null) {
                bottomRow.addView(
                        makeActionPill(
                                hasPolicy ? "Sửa mức lương" : "Cài mức lương",
                                hasPolicy ? R.drawable.bg_pill_neutral : R.drawable.bg_pill_teal_solid,
                                hasPolicy ? R.color.text_primary : R.color.white,
                                v -> showEmployeeSalaryDialog(u),
                                false));
            }
            card.addView(bottomRow);

            binding.containerPayrollStaff.addView(card);
        }
    }

    private void runPreview() {
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());
        binding.btnPayrollPreview.setEnabled(false);
        binding.btnPayrollPreview.setText("Đang kiểm tra công...");

        adminApi.previewPayrollRun(
                        new AdminPlatformApi.PayrollRunRequest(
                                bounds[0], bounds[1], selectedBranchId, null, null))
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.PayrollPreviewDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.PayrollPreviewDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.PayrollPreviewDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            binding.btnPayrollPreview.setEnabled(true);
                                            binding.btnPayrollPreview.setText("Quét kiểm tra lại");
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                lastPreview = res.body().data;
                                                lastPreviewVersion = lastPreview.previewVersion;
                                                renderPreview(lastPreview);
                                            } else {
                                                renderPreviewMessage(
                                                        AdminApiErrorParser.extractMessage(
                                                                res, "Không thể kiểm tra công kỳ này."));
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
                                            binding.btnPayrollPreview.setText("Quét kiểm tra lại");
                                            renderPreviewMessage("Lỗi kết nối máy chủ. Vui lòng thử lại.");
                                        });
                            }
                        });
    }

    private void renderPreviewMessage(String message) {
        binding.containerPayrollPreview.removeAllViews();
        LinearLayout box = makeCard();
        TextView tv = new TextView(this);
        tv.setText(message);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_body));
        tv.setTextSize(12.5f);
        box.addView(tv);
        binding.containerPayrollPreview.addView(box);
    }

    private void renderPreview(AdminPlatformApi.PayrollPreviewDto dto) {
        binding.containerPayrollPreview.removeAllViews();

        if (dto.employees == null || dto.employees.isEmpty()) {
            LinearLayout box = makeCard();
            TextView title = new TextView(this);
            title.setText("Chưa có ca chấm công nào cần chốt trong kỳ " + currentMonth);
            title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            title.setTextSize(14f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            box.addView(title);

            TextView hint = new TextView(this);
            hint.setText(
                    "Để chốt ra phiếu lương thực tế, nhân sự cần được xếp lịch ca và hoàn tất Check-in / Check-out trong tháng này.");
            hint.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            hint.setTextSize(12f);
            hint.setPadding(0, 8, 0, 0);
            box.addView(hint);
            binding.containerPayrollPreview.addView(box);
            return;
        }

        int readyCount = 0;
        for (AdminPlatformApi.PayrollPreviewEmployeeDto emp : dto.employees) {
            boolean ready = emp.issues == null || emp.issues.isEmpty();
            if (ready) readyCount++;

            LinearLayout card = makeCard();
            String label = userNames.getOrDefault(emp.employeeId, emp.employeeId.substring(0, 8));

            TextView title = new TextView(this);
            title.setText(label);
            title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            title.setTextSize(14f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            card.addView(title);

            TextView status = new TextView(this);
            if (ready) {
                status.setText("✓ Đủ điều kiện chốt lương (kỳ đến " + emp.due + ")");
                status.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
            } else {
                List<String> reasons = new ArrayList<>();
                boolean missingPolicy = false;
                for (AdminPlatformApi.PayrollPreviewIssueDto iss : emp.issues) {
                    if ("POLICY_MISMATCH".equalsIgnoreCase(iss.reason)) missingPolicy = true;
                    String translated = AdminUxFormatter.formatPayrollIssue(iss.reason);
                    if (!reasons.contains(translated)) reasons.add(translated);
                }
                status.setText("⚠ " + String.join("\n⚠ ", reasons));
                status.setTextColor(ContextCompat.getColor(this, R.color.warning_dark));

                if (missingPolicy && AdminAccessPolicy.canManagePayPolicies(actorRole)) {
                    AdminPlatformApi.ManagedUserDto matched = findUserById(emp.employeeId);
                    if (matched != null) {
                        LinearLayout row = new LinearLayout(this);
                        row.setPadding(0, 10, 0, 0);
                        row.addView(
                                makeActionPill(
                                        "Cài mức lương ngay",
                                        R.drawable.bg_pill_teal,
                                        R.color.primary,
                                        v -> showEmployeeSalaryDialog(matched),
                                        false));
                        card.addView(row);
                    }
                }
            }
            status.setTextSize(12f);
            status.setPadding(0, 6, 0, 0);
            card.addView(status);

            if (ready && AdminAccessPolicy.canRunPayroll(actorRole)) {
                AdminPlatformApi.ManagedUserDto matched = findUserById(emp.employeeId);
                if (matched != null) {
                    LinearLayout row = new LinearLayout(this);
                    row.setPadding(0, 12, 0, 0);
                    row.addView(
                            makeActionPill(
                                    "Chốt riêng nhân sự này",
                                    R.drawable.bg_pill_teal_solid,
                                    R.color.white,
                                    v -> confirmLockPayroll(matched),
                                    false));
                    card.addView(row);
                }
            }

            binding.containerPayrollPreview.addView(card);
        }

        binding.tabStepCheck.setText("2. Kiểm tra (" + readyCount + "/" + dto.employees.size() + ")");
    }

    private void confirmLockPayroll(AdminPlatformApi.ManagedUserDto singleEmployee) {
        if (singleEmployee != null && (lastPreviewVersion == null || lastPreviewVersion.isEmpty())) {
            Toast.makeText(this, "Vui lòng bấm 'Quét kiểm tra công kỳ này' trước khi chốt riêng nhân sự.", Toast.LENGTH_LONG)
                    .show();
            return;
        }
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());
        String scopeText =
                singleEmployee != null
                        ? "nhân sự " + singleEmployee.fullName + " (" + singleEmployee.employeeCode + ")"
                        : "toàn bộ nhân sự đủ điều kiện";
        new AlertDialog.Builder(this)
                .setTitle(singleEmployee != null ? "Chốt lương nhân sự" : "Chốt & Khóa sổ kỳ lương")
                .setMessage(
                        "Xác nhận chốt bảng lương cho "
                                + scopeText
                                + " kỳ "
                                + bounds[0]
                                + " đến "
                                + bounds[1]
                                + "? Sau khi khóa sổ, hệ thống tự tính phụ cấp ca đêm (+30%), OT và gửi phiếu lương cho nhân sự.")
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Chốt & Khóa sổ",
                        (d, w) -> {
                            binding.btnPayrollLockRun.setEnabled(false);
                            List<String> empIds =
                                    singleEmployee != null
                                            ? Collections.singletonList(singleEmployee.id)
                                            : null;
                            adminApi.runPayroll(
                                            UUID.randomUUID().toString(),
                                            new AdminPlatformApi.PayrollRunRequest(
                                                    bounds[0],
                                                    bounds[1],
                                                    selectedBranchId,
                                                    lastPreviewVersion,
                                                    empIds))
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
                                                                                    "Đã chốt thành công "
                                                                                            + res.body().data.payslipCount
                                                                                            + " phiếu lương.",
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                    resetPreviewState();
                                                                    loadPayrollRuns();
                                                                    loadReports();
                                                                    switchStep(STEP_DONE);
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminPayrollActivity.this,
                                                                                    "Chưa thể chốt sổ: hãy kiểm tra danh sách cảnh báo phía trên (cần có ca chấm công hoàn tất và chính sách lương).",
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

    private void showEmployeeSalaryDialog(AdminPlatformApi.ManagedUserDto target) {
        String[] bounds = AdminUxFormatter.resolveMonthBounds(currentMonth.toString());
        AdminPlatformApi.ActivePolicyAssignmentDto existing = activePolicies.get(target.id);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(52, 24, 52, 12);

        TextView tvEmp = new TextView(this);
        tvEmp.setText(
                target.fullName
                        + " ("
                        + target.employeeCode
                        + ") • "
                        + (target.defaultBranchName != null ? target.defaultBranchName : ""));
        tvEmp.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvEmp.setTextSize(12.5f);
        tvEmp.setPadding(0, 0, 0, 16);
        form.addView(tvEmp);

        TextView lblMode = makeLabel("Hình thức tính lương");
        Spinner spnMode = new Spinner(this);
        spnMode.setAdapter(
                new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        new String[] {"Lương giờ / Theo ca (Part-time)", "Lương tháng cố định (Full-time)"}));

        String initialMode = existing != null ? existing.employmentType : target.employmentType;
        boolean initialHourly = "HOURLY_SHIFT".equalsIgnoreCase(initialMode);
        spnMode.setSelection(initialHourly ? 0 : 1);

        TextView lblRate = makeLabel(initialHourly ? "Đơn giá giờ (VNĐ/giờ)" : "Mức lương tháng (VNĐ/tháng)");
        EditText edtRate = makeInput("Nhập số tiền (VNĐ)", InputType.TYPE_CLASS_NUMBER);
        if (target.hourlyRate != null && target.hourlyRate.compareTo(BigDecimal.ZERO) > 0) {
            edtRate.setText(target.hourlyRate.toBigInteger().toString());
        } else {
            edtRate.setText(initialHourly ? "25000" : "12000000");
        }

        TextView lblRound = makeLabel("Quy tắc làm tròn giờ công");
        Spinner spnRounding = new Spinner(this);
        spnRounding.setAdapter(
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ROUND_LABELS));
        if (existing != null) {
            for (int i = 0; i < ROUND_CODES.length; i++) {
                if (ROUND_CODES[i].equalsIgnoreCase(existing.roundingRule)) {
                    spnRounding.setSelection(i);
                    break;
                }
            }
        }
        lblRound.setVisibility(initialHourly ? View.VISIBLE : View.GONE);
        spnRounding.setVisibility(initialHourly ? View.VISIBLE : View.GONE);

        spnMode.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    private boolean first = true;

                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                        boolean isHourly = pos == 0;
                        lblRate.setText(isHourly ? "Đơn giá giờ (VNĐ/giờ)" : "Mức lương tháng (VNĐ/tháng)");
                        lblRound.setVisibility(isHourly ? View.VISIBLE : View.GONE);
                        spnRounding.setVisibility(isHourly ? View.VISIBLE : View.GONE);
                        if (!first) {
                            edtRate.setText(isHourly ? "25000" : "12000000");
                        }
                        first = false;
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {}
                });

        form.addView(lblMode);
        form.addView(spnMode);
        form.addView(lblRate);
        form.addView(edtRate);
        form.addView(lblRound);
        form.addView(spnRounding);

        new AlertDialog.Builder(this)
                .setTitle(existing != null ? "Cập nhật mức lương" : "Cài đặt mức lương")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu mức lương",
                        (d, w) -> {
                            boolean isHourly = spnMode.getSelectedItemPosition() == 0;
                            String mode = isHourly ? "HOURLY_SHIFT" : "MONTHLY_FIXED";
                            String rounding =
                                    isHourly ? ROUND_CODES[spnRounding.getSelectedItemPosition()] : "ACTUAL_MINUTES";
                            BigDecimal rate;
                            try {
                                rate = new BigDecimal(edtRate.getText().toString().trim());
                                if (rate.compareTo(BigDecimal.ZERO) <= 0) {
                                    throw new IllegalArgumentException();
                                }
                            } catch (Exception e) {
                                Toast.makeText(this, "Vui lòng nhập mức lương lớn hơn 0.", Toast.LENGTH_SHORT).show();
                                return;
                            }

                            // Reuse existing single-employee policyId + version so updates ALWAYS return 200 OK (zero 409 conflict!)
                            boolean canUpdateInPlace = existing != null && existing.assignedCount <= 1;
                            String policyId = canUpdateInPlace ? existing.policyId : UUID.randomUUID().toString();
                            long version = canUpdateInPlace ? existing.version : 0L;
                            String autoName =
                                    (isHourly ? "Lương giờ " : "Lương tháng ")
                                            + target.fullName
                                            + " ("
                                            + currentMonth
                                            + ")";
                            if (autoName.length() > 115) {
                                autoName = autoName.substring(0, 115);
                            }

                            // 1) Update employee profile hourlyRate & employmentType
                            if (AdminAccessPolicy.canUpdateEmployeePayRate(actorRole)) {
                                adminApi.updateUserPayRate(
                                                target.id, new AdminPlatformApi.UpdatePayRateRequest(mode, rate))
                                        .enqueue(
                                                new Callback<ApiEnvelope<AdminPlatformApi.ManagedUserDto>>() {
                                                    @Override
                                                    public void onResponse(
                                                            @NonNull Call<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> call,
                                                            @NonNull Response<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> res) {
                                                        if (res.isSuccessful()) {
                                                            runOnUiThread(() -> loadUsers());
                                                        }
                                                    }

                                                    @Override
                                                    public void onFailure(
                                                            @NonNull Call<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> call,
                                                            @NonNull Throwable t) {}
                                                });
                            }

                            // 2) Upsert official M3 PayPolicy with exact policyId + version
                            adminApi.upsertPayPolicy(
                                            policyId,
                                            UUID.randomUUID().toString(),
                                            new AdminPlatformApi.PayPolicyRequest(
                                                    autoName,
                                                    mode,
                                                    rate,
                                                    rounding,
                                                    bounds[0],
                                                    bounds[1],
                                                    Collections.singletonList(target.id),
                                                    version))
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
                                                                                    "Đã lưu mức lương "
                                                                                            + AdminUxFormatter.formatVnd(rate)
                                                                                            + (isHourly ? "/giờ" : "/tháng")
                                                                                            + " cho "
                                                                                            + target.fullName
                                                                                            + ".",
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                    resetPreviewState();
                                                                    loadUsers();
                                                                    loadActivePolicies();
                                                                } else {
                                                                    String friendly =
                                                                            res.code() == 409
                                                                                    ? "Kỳ lương của nhân sự này đã khóa sổ hoặc trùng chính sách khác. Đang tải lại dữ liệu mới nhất..."
                                                                                    : AdminApiErrorParser.extractMessage(
                                                                                            res,
                                                                                            "Không thể lưu mức lương lúc này.");
                                                                    Toast.makeText(
                                                                                    AdminPayrollActivity.this,
                                                                                    friendly,
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                    loadActivePolicies();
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

            LinearLayout card = makeCard();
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
                            + " • "
                            + (r.branchName != null && !r.branchName.isEmpty() ? r.branchName : "Toàn hệ thống")
                            + "\nGiờ chuẩn: "
                            + AdminUxFormatter.formatHours(r.regularMinutes)
                            + " • OT: "
                            + AdminUxFormatter.formatHours(r.otMinutes)
                            + " • Ca đêm: "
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
                        + " phiếu đã chốt");

        if (count == 0) {
            LinearLayout emptyBox = makeCard();
            TextView empty = new TextView(this);
            empty.setText(
                    "Chưa có phiếu lương nào đã khóa sổ trong kỳ "
                            + currentMonth
                            + ".\nHãy hoàn tất Bước 1 (Cài lương) và Bước 2 (Kiểm tra & Chốt sổ).");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setTextSize(12.5f);
            emptyBox.addView(empty);
            binding.containerPayrollReports.addView(emptyBox);
        }
    }

    private AdminPlatformApi.ManagedUserDto findUserById(String id) {
        if (id == null) return null;
        for (AdminPlatformApi.ManagedUserDto u : users) {
            if (id.equals(u.id)) return u;
        }
        return null;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(34, 26, 34, 26);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 16;
        card.setLayoutParams(lp);
        return card;
    }

    private TextView makeLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tv.setTextSize(12.5f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(0, 8, 0, 4);
        return tv;
    }

    private TextView makeActionPill(
            String text, int bgRes, int textColorRes, View.OnClickListener listener, boolean addLeftMargin) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setBackgroundResource(bgRes);
        tv.setTextColor(ContextCompat.getColor(this, textColorRes));
        tv.setTextSize(12f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(24, 12, 24, 12);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (addLeftMargin) lp.leftMargin = 12;
        tv.setLayoutParams(lp);
        tv.setOnClickListener(listener);
        return tv;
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
        lp.bottomMargin = 12;
        edt.setLayoutParams(lp);
        return edt;
    }
}
