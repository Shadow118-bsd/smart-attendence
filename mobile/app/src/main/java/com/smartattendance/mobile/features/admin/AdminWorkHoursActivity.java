package com.smartattendance.mobile.features.admin;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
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
import com.smartattendance.mobile.databinding.ActivityAdminWorkHoursBinding;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình Xem giờ công nhân sự cho Kế toán, Chủ hệ thống, HR & Quản lý:
 * - Tab 1 (Tổng quan chi nhánh): Chọn toàn bộ chi nhánh hoặc từng chi nhánh riêng lẻ, xem biểu đồ giờ công
 *   (So sánh chi nhánh / Theo ngày / Theo tuần) và danh sách từng nhân sự với giờ công thực tế bên dưới.
 * - Tab 2 (Chi tiết nhân sự): Chạm vào bất kỳ nhân sự nào ở Tab 1 để chuyển sang Tab 2 xem biểu đồ giờ công
 *   của riêng nhân sự đó theo Ngày / Tuần và chọn khoảng Từ ngày – Đến ngày kèm icon lịch (DatePickerDialog).
 */
public class AdminWorkHoursActivity extends AppCompatActivity {

    private static final int TAB_OVERVIEW = 0;
    private static final int TAB_EMPLOYEE = 1;

    private static final int OV_MODE_BRANCH = 0;
    private static final int OV_MODE_DAY = 1;
    private static final int OV_MODE_WEEK = 2;

    private ActivityAdminWorkHoursBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private String actorRole;

    private int activeTab = TAB_OVERVIEW;
    private int overviewChartMode = OV_MODE_BRANCH;
    private WorkHoursChartAggregator.Granularity empGranularity = WorkHoursChartAggregator.Granularity.DAY;

    private String selectedBranchId = null;
    private LocalDate overviewFrom;
    private LocalDate overviewTo;
    private LocalDate empFrom;
    private LocalDate empTo;

    private final List<AdminPlatformApi.AdminBranchDto> branches = new ArrayList<>();
    private final List<AdminPlatformApi.EmployeeWorkHoursRowDto> overviewEmployees = new ArrayList<>();
    private AdminPlatformApi.WorkHoursSummaryDto lastSummary = null;
    private AdminPlatformApi.EmployeeWorkHoursRowDto selectedEmployee = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminWorkHoursBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        actorRole = sessionManager.getUserRole();
        if (!AdminAccessPolicy.canAccessAdminHub(actorRole)) {
            Toast.makeText(this, "Bạn không có quyền xem thống kê giờ công.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        LocalDate today = LocalDate.now(AdminUxFormatter.VN_ZONE);
        overviewFrom = today.minusDays(29);
        overviewTo = today;
        LocalDate[] empDefaults = WorkHoursChartAggregator.defaultRangeFor(empGranularity, today);
        empFrom = empDefaults[0];
        empTo = empDefaults[1];

        syncOverviewDateInputs();
        syncEmpDateInputs();
        styleMainTabs();
        styleOverviewChartModes();
        styleEmpGranularityChips();

        binding.btnBackWorkHours.setOnClickListener(v -> finish());
        binding.tabWhOverview.setOnClickListener(v -> switchTab(TAB_OVERVIEW));
        binding.tabWhEmployee.setOnClickListener(
                v -> {
                    if (selectedEmployee == null && !overviewEmployees.isEmpty()) {
                        selectedEmployee = overviewEmployees.get(0);
                    }
                    switchTab(TAB_EMPLOYEE);
                    if (selectedEmployee != null) {
                        loadEmployeeDetail();
                    }
                });

        // Overview controls
        binding.btnPickOverviewFrom.setOnClickListener(
                v -> openDatePicker(binding.edtOverviewFrom, overviewFrom, picked -> {
                    overviewFrom = picked;
                    if (overviewFrom.isAfter(overviewTo)) overviewTo = overviewFrom;
                    syncOverviewDateInputs();
                    loadOverviewSummary();
                }));
        binding.btnPickOverviewTo.setOnClickListener(
                v -> openDatePicker(binding.edtOverviewTo, overviewTo, picked -> {
                    overviewTo = picked;
                    if (overviewTo.isBefore(overviewFrom)) overviewFrom = overviewTo;
                    syncOverviewDateInputs();
                    loadOverviewSummary();
                }));
        binding.btnApplyOverviewRange.setOnClickListener(v -> applyOverviewManualRange());

        binding.chipOvModeBranch.setOnClickListener(v -> {
            overviewChartMode = OV_MODE_BRANCH;
            styleOverviewChartModes();
            renderOverviewChart();
        });
        binding.chipOvModeDay.setOnClickListener(v -> {
            overviewChartMode = OV_MODE_DAY;
            styleOverviewChartModes();
            renderOverviewChart();
        });
        binding.chipOvModeWeek.setOnClickListener(v -> {
            overviewChartMode = OV_MODE_WEEK;
            styleOverviewChartModes();
            renderOverviewChart();
        });
        binding.chartOverviewHours.setOnBucketSelectedListener(
                b -> binding.tvOverviewChartHint.setText(formatBucketDetail(b)));

        // Employee detail controls (Tab 2)
        binding.btnSwitchEmployee.setOnClickListener(v -> showEmployeeSwitcherDialog());
        binding.chipEmpGranDay.setOnClickListener(v -> switchEmpGranularity(WorkHoursChartAggregator.Granularity.DAY));
        binding.chipEmpGranWeek.setOnClickListener(v -> switchEmpGranularity(WorkHoursChartAggregator.Granularity.WEEK));
        binding.btnPickEmpFromDate.setOnClickListener(
                v -> openDatePicker(binding.edtEmpFromDate, empFrom, picked -> {
                    empFrom = picked;
                    if (empFrom.isAfter(empTo)) empTo = empFrom;
                    syncEmpDateInputs();
                    loadEmployeeDetail();
                }));
        binding.btnPickEmpToDate.setOnClickListener(
                v -> openDatePicker(binding.edtEmpToDate, empTo, picked -> {
                    empTo = picked;
                    if (empTo.isBefore(empFrom)) empFrom = empTo;
                    syncEmpDateInputs();
                    loadEmployeeDetail();
                }));
        binding.btnApplyEmpRange.setOnClickListener(v -> applyEmpManualRange());
        binding.chartEmployeeHours.setOnBucketSelectedListener(
                b -> binding.tvEmpChartHint.setText(formatBucketDetail(b)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadBranchesThenOverview();
    }

    private void switchTab(int tab) {
        activeTab = tab;
        styleMainTabs();
    }

    private void styleMainTabs() {
        boolean isOv = activeTab == TAB_OVERVIEW;
        binding.tabWhOverview.setBackgroundResource(isOv ? R.drawable.bg_segmented_active : 0);
        binding.tabWhOverview.setTextColor(
                ContextCompat.getColor(this, isOv ? R.color.text_primary : R.color.text_secondary));
        binding.tabWhEmployee.setBackgroundResource(!isOv ? R.drawable.bg_segmented_active : 0);
        binding.tabWhEmployee.setTextColor(
                ContextCompat.getColor(this, !isOv ? R.color.text_primary : R.color.text_secondary));
        binding.panelWhOverview.setVisibility(isOv ? View.VISIBLE : View.GONE);
        binding.panelWhEmployee.setVisibility(!isOv ? View.VISIBLE : View.GONE);
    }

    private void styleOverviewChartModes() {
        TextView[] chips = {binding.chipOvModeBranch, binding.chipOvModeDay, binding.chipOvModeWeek};
        for (int i = 0; i < chips.length; i++) {
            boolean active = i == overviewChartMode;
            chips[i].setBackgroundResource(active ? R.drawable.bg_segmented_active : 0);
            chips[i].setTextColor(
                    ContextCompat.getColor(this, active ? R.color.text_primary : R.color.text_secondary));
        }
        if (overviewChartMode == OV_MODE_BRANCH) {
            binding.tvOverviewChartTitle.setText(
                    selectedBranchId == null
                            ? "Biểu đồ giờ công tổng & từng chi nhánh"
                            : "Biểu đồ giờ công chi nhánh đang chọn");
        } else if (overviewChartMode == OV_MODE_DAY) {
            binding.tvOverviewChartTitle.setText("Biểu đồ giờ công theo ngày");
        } else {
            binding.tvOverviewChartTitle.setText("Biểu đồ giờ công theo tuần");
        }
    }

    private void styleEmpGranularityChips() {
        boolean isDay = empGranularity == WorkHoursChartAggregator.Granularity.DAY;
        binding.chipEmpGranDay.setBackgroundResource(isDay ? R.drawable.bg_segmented_active : 0);
        binding.chipEmpGranDay.setTextColor(
                ContextCompat.getColor(this, isDay ? R.color.text_primary : R.color.text_secondary));
        binding.chipEmpGranWeek.setBackgroundResource(!isDay ? R.drawable.bg_segmented_active : 0);
        binding.chipEmpGranWeek.setTextColor(
                ContextCompat.getColor(this, !isDay ? R.color.text_primary : R.color.text_secondary));
    }

    private void switchEmpGranularity(WorkHoursChartAggregator.Granularity next) {
        empGranularity = next;
        LocalDate[] defaults =
                WorkHoursChartAggregator.defaultRangeFor(next, LocalDate.now(AdminUxFormatter.VN_ZONE));
        empFrom = defaults[0];
        empTo = defaults[1];
        syncEmpDateInputs();
        styleEmpGranularityChips();
        loadEmployeeDetail();
    }

    private void syncOverviewDateInputs() {
        binding.edtOverviewFrom.setText(overviewFrom.toString());
        binding.edtOverviewTo.setText(overviewTo.toString());
    }

    private void syncEmpDateInputs() {
        binding.edtEmpFromDate.setText(empFrom.toString());
        binding.edtEmpToDate.setText(empTo.toString());
    }

    private interface OnDatePicked {
        void onPicked(LocalDate date);
    }

    private void openDatePicker(EditText targetInput, LocalDate fallback, OnDatePicked callback) {
        LocalDate initial = parseDateOrFallback(targetInput.getText().toString(), fallback);
        new DatePickerDialog(
                        this,
                        (view, year, monthZeroBased, dayOfMonth) ->
                                callback.onPicked(LocalDate.of(year, monthZeroBased + 1, dayOfMonth)),
                        initial.getYear(),
                        initial.getMonthValue() - 1,
                        initial.getDayOfMonth())
                .show();
    }

    private void applyOverviewManualRange() {
        try {
            LocalDate f = LocalDate.parse(binding.edtOverviewFrom.getText().toString().trim());
            LocalDate t = LocalDate.parse(binding.edtOverviewTo.getText().toString().trim());
            if (f.isAfter(t)) {
                Toast.makeText(this, "Từ ngày không được sau Đến ngày.", Toast.LENGTH_SHORT).show();
                return;
            }
            overviewFrom = f;
            overviewTo = t;
            loadOverviewSummary();
        } catch (Exception ex) {
            Toast.makeText(
                            this,
                            "Vui lòng nhập định dạng YYYY-MM-DD hoặc chạm biểu tượng lịch bên cạnh.",
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    private void applyEmpManualRange() {
        try {
            LocalDate f = LocalDate.parse(binding.edtEmpFromDate.getText().toString().trim());
            LocalDate t = LocalDate.parse(binding.edtEmpToDate.getText().toString().trim());
            if (f.isAfter(t)) {
                Toast.makeText(this, "Từ ngày không được sau Đến ngày.", Toast.LENGTH_SHORT).show();
                return;
            }
            empFrom = f;
            empTo = t;
            loadEmployeeDetail();
        } catch (Exception ex) {
            Toast.makeText(
                            this,
                            "Vui lòng nhập định dạng YYYY-MM-DD hoặc chạm biểu tượng lịch bên cạnh.",
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    private LocalDate parseDateOrFallback(String raw, LocalDate fallback) {
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception ignored) {
            return fallback != null ? fallback : LocalDate.now(AdminUxFormatter.VN_ZONE);
        }
    }

    private void loadBranchesThenOverview() {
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
                                            loadOverviewSummary();
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Throwable t) {
                                loadOverviewSummary();
                            }
                        });
    }

    private void renderBranchStrip() {
        binding.whBranchStrip.removeAllViews();
        if (AdminAccessPolicy.canSwitchAllBranches(actorRole)) {
            binding.whBranchStrip.addView(makeBranchChip("Toàn bộ chi nhánh", selectedBranchId == null, null));
        }
        for (AdminPlatformApi.AdminBranchDto b : branches) {
            boolean active = b.id != null && b.id.equals(selectedBranchId);
            binding.whBranchStrip.addView(makeBranchChip(b.name, active, b.id));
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
                    overviewChartMode = selectedBranchId == null ? OV_MODE_BRANCH : OV_MODE_DAY;
                    renderBranchStrip();
                    styleOverviewChartModes();
                    loadOverviewSummary();
                });
        return tv;
    }

    private void loadOverviewSummary() {
        adminApi.getWorkHoursSummary(overviewFrom.toString(), overviewTo.toString(), selectedBranchId)
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.WorkHoursSummaryDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.WorkHoursSummaryDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.WorkHoursSummaryDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                bindOverview(res.body().data);
                                            } else {
                                                Toast.makeText(
                                                                AdminWorkHoursActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể tải dữ liệu giờ công."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.WorkHoursSummaryDto>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                AdminWorkHoursActivity.this,
                                                                "Lỗi kết nối máy chủ.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void bindOverview(AdminPlatformApi.WorkHoursSummaryDto s) {
        lastSummary = s;
        binding.tvOverviewScopeLabel.setText(
                (s.scopeLabel != null ? s.scopeLabel.toUpperCase() : "TỔNG GIỜ CÔNG")
                        + " ("
                        + s.fromDate
                        + " → "
                        + s.toDate
                        + ")");
        binding.tvOverviewTotalHours.setText(AdminUxFormatter.formatHours(s.totalWorkedMinutes));
        binding.tvOverviewBreakdown.setText(
                "Chuẩn: "
                        + AdminUxFormatter.formatHours(s.totalRegularMinutes)
                        + " • OT: "
                        + AdminUxFormatter.formatHours(s.totalOtMinutes)
                        + " • Ca đêm: "
                        + AdminUxFormatter.formatHours(s.totalNightMinutes)
                        + " • "
                        + s.totalCompletedShifts
                        + "/"
                        + s.totalScheduledShifts
                        + " ca hoàn tất");

        renderOverviewChart();

        overviewEmployees.clear();
        if (s.employees != null) {
            overviewEmployees.addAll(s.employees);
        }
        renderOverviewEmployees();
    }

    private void renderOverviewChart() {
        if (lastSummary == null) return;
        List<WorkHoursChartAggregator.Bucket> buckets;
        if (overviewChartMode == OV_MODE_BRANCH) {
            buckets = WorkHoursChartAggregator.fromBranches(lastSummary.branches);
        } else if (overviewChartMode == OV_MODE_WEEK) {
            buckets =
                    WorkHoursChartAggregator.aggregateByTime(
                            lastSummary.dailySeries, WorkHoursChartAggregator.Granularity.WEEK);
        } else {
            buckets =
                    WorkHoursChartAggregator.aggregateByTime(
                            lastSummary.dailySeries, WorkHoursChartAggregator.Granularity.DAY);
        }
        binding.chartOverviewHours.setBuckets(buckets);
        if (buckets.isEmpty()) {
            binding.tvOverviewChartHint.setText(
                    "Chưa có dữ liệu chấm công trong khoảng " + overviewFrom + " đến " + overviewTo + ".");
        }
    }

    private void renderOverviewEmployees() {
        binding.containerOverviewEmployees.removeAllViews();
        binding.tvOverviewStaffHeader.setText(
                "Nhân sự (" + overviewEmployees.size() + ") — Chạm để xem biểu đồ giờ công");

        if (overviewEmployees.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Không có nhân sự nào trong chi nhánh đang chọn.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 16, 8, 16);
            binding.containerOverviewEmployees.addView(empty);
            return;
        }

        for (AdminPlatformApi.EmployeeWorkHoursRowDto emp : overviewEmployees) {
            LinearLayout card = makeCard();
            card.setClickable(true);
            card.setFocusable(true);
            card.setOnClickListener(v -> openEmployeeTab(emp));

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            String display =
                    (emp.displayNameWithTitle != null && !emp.displayNameWithTitle.isEmpty())
                            ? emp.displayNameWithTitle
                            : (emp.fullName + " - " + AdminUxFormatter.formatRole(emp.role));

            TextView tvName = new TextView(this);
            tvName.setText(display);
            tvName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tvName.setTextSize(14f);
            tvName.setTypeface(null, android.graphics.Typeface.BOLD);
            tvName.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            topRow.addView(tvName);

            TextView tvHoursBadge = new TextView(this);
            tvHoursBadge.setText(AdminUxFormatter.formatHours(emp.workedMinutes));
            tvHoursBadge.setBackgroundResource(
                    emp.workedMinutes > 0 ? R.drawable.bg_pill_teal : R.drawable.bg_pill_neutral);
            tvHoursBadge.setTextColor(
                    ContextCompat.getColor(
                            this, emp.workedMinutes > 0 ? R.color.primary : R.color.text_secondary));
            tvHoursBadge.setTextSize(12.5f);
            tvHoursBadge.setTypeface(null, android.graphics.Typeface.BOLD);
            tvHoursBadge.setPadding(22, 8, 22, 8);
            topRow.addView(tvHoursBadge);
            card.addView(topRow);

            TextView tvSub = new TextView(this);
            tvSub.setText(
                    emp.employeeCode
                            + " • "
                            + (emp.branchName != null && !emp.branchName.isEmpty() ? emp.branchName : "Chi nhánh")
                            + "\nChuẩn: "
                            + AdminUxFormatter.formatHours(emp.regularMinutes)
                            + " • OT: "
                            + AdminUxFormatter.formatHours(emp.otMinutes)
                            + " • Ca đêm: "
                            + AdminUxFormatter.formatHours(emp.nightMinutes)
                            + " • "
                            + emp.completedShifts
                            + "/"
                            + emp.scheduledShifts
                            + " ca");
            tvSub.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            tvSub.setTextSize(12f);
            tvSub.setPadding(0, 8, 0, 0);
            card.addView(tvSub);

            TextView tvLink = new TextView(this);
            tvLink.setText("Chạm xem biểu đồ ngày / tuần chi tiết →");
            tvLink.setTextColor(ContextCompat.getColor(this, R.color.primary));
            tvLink.setTextSize(11.5f);
            tvLink.setTypeface(null, android.graphics.Typeface.BOLD);
            tvLink.setPadding(0, 8, 0, 0);
            card.addView(tvLink);

            binding.containerOverviewEmployees.addView(card);
        }
    }

    private void openEmployeeTab(AdminPlatformApi.EmployeeWorkHoursRowDto emp) {
        selectedEmployee = emp;
        binding.tabWhEmployee.setText("Chi tiết: " + shortenFirstName(emp.fullName));
        switchTab(TAB_EMPLOYEE);
        loadEmployeeDetail();
    }

    private void showEmployeeSwitcherDialog() {
        if (overviewEmployees.isEmpty()) {
            Toast.makeText(this, "Chưa có danh sách nhân sự.", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[overviewEmployees.size()];
        for (int i = 0; i < overviewEmployees.size(); i++) {
            AdminPlatformApi.EmployeeWorkHoursRowDto e = overviewEmployees.get(i);
            labels[i] =
                    e.fullName
                            + " ("
                            + e.employeeCode
                            + ") — "
                            + AdminUxFormatter.formatHours(e.workedMinutes);
        }
        new AlertDialog.Builder(this)
                .setTitle("Chọn nhân sự xem giờ công")
                .setItems(labels, (d, which) -> openEmployeeTab(overviewEmployees.get(which)))
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void loadEmployeeDetail() {
        if (selectedEmployee == null || selectedEmployee.employeeId == null) {
            binding.tvEmpDetailName.setText("Chưa chọn nhân sự");
            binding.tvEmpDetailMeta.setText("Hãy chọn một nhân sự ở tab Tổng quan chi nhánh.");
            binding.chartEmployeeHours.setBuckets(null);
            return;
        }
        adminApi.getEmployeeWorkHours(selectedEmployee.employeeId, empFrom.toString(), empTo.toString())
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.EmployeeWorkHoursDetailDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.EmployeeWorkHoursDetailDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.EmployeeWorkHoursDetailDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                bindEmployeeDetail(res.body().data);
                                            } else {
                                                Toast.makeText(
                                                                AdminWorkHoursActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể tải chi tiết giờ công nhân sự."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.EmployeeWorkHoursDetailDto>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                AdminWorkHoursActivity.this,
                                                                "Lỗi kết nối máy chủ.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void bindEmployeeDetail(AdminPlatformApi.EmployeeWorkHoursDetailDto d) {
        String display =
                (d.displayNameWithTitle != null && !d.displayNameWithTitle.isEmpty())
                        ? d.displayNameWithTitle
                        : (d.fullName + " - " + AdminUxFormatter.formatRole(d.role));
        binding.tvEmpDetailName.setText(display);
        binding.tvEmpDetailMeta.setText(
                d.employeeCode
                        + " • "
                        + (d.branchName != null && !d.branchName.isEmpty() ? d.branchName : "Chi nhánh")
                        + " • "
                        + AdminUxFormatter.formatEmploymentType(d.employmentType));
        binding.tvEmpDetailStats.setText(
                "Tổng: "
                        + AdminUxFormatter.formatHours(d.totalWorkedMinutes)
                        + "  •  Chuẩn: "
                        + AdminUxFormatter.formatHours(d.totalRegularMinutes)
                        + "  •  OT: "
                        + AdminUxFormatter.formatHours(d.totalOtMinutes)
                        + "\nCa đêm: "
                        + AdminUxFormatter.formatHours(d.totalNightMinutes)
                        + "  •  Đi muộn: "
                        + d.totalLateMinutes
                        + " phút  •  "
                        + d.completedShifts
                        + "/"
                        + d.scheduledShifts
                        + " ca");

        List<WorkHoursChartAggregator.Bucket> buckets =
                WorkHoursChartAggregator.aggregateByTime(d.dailySeries, empGranularity);
        binding.chartEmployeeHours.setBuckets(buckets);
        if (buckets.isEmpty()) {
            binding.tvEmpChartHint.setText(
                    "Nhân sự này chưa có giờ chấm công trong khoảng " + empFrom + " đến " + empTo + ".");
        }

        binding.containerEmpSessions.removeAllViews();
        int sessCount = d.sessions != null ? d.sessions.size() : 0;
        binding.tvEmpSessionsHeader.setText("Chi tiết các ca làm việc (" + sessCount + ")");
        if (d.sessions == null || d.sessions.isEmpty()) {
            LinearLayout emptyBox = makeCard();
            TextView tv = new TextView(this);
            tv.setText("Chưa có ca làm việc nào trong khoảng thời gian đã chọn.");
            tv.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tv.setTextSize(12.5f);
            emptyBox.addView(tv);
            binding.containerEmpSessions.addView(emptyBox);
            return;
        }

        for (AdminPlatformApi.EmployeeWorkSessionDto sess : d.sessions) {
            LinearLayout card = makeCard();
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvDate = new TextView(this);
            tvDate.setText(sess.workDate + " • " + (sess.branchName != null ? sess.branchName : ""));
            tvDate.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tvDate.setTextSize(13.5f);
            tvDate.setTypeface(null, android.graphics.Typeface.BOLD);
            tvDate.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tvDate);

            boolean done = "CHECKED_OUT".equalsIgnoreCase(sess.status);
            TextView tvStatus = new TextView(this);
            tvStatus.setText(sess.statusLabel != null ? sess.statusLabel : "Chưa chấm công");
            tvStatus.setBackgroundResource(done ? R.drawable.bg_pill_success : R.drawable.bg_pill_warning);
            tvStatus.setTextColor(
                    ContextCompat.getColor(this, done ? R.color.success_dark : R.color.warning_dark));
            tvStatus.setTextSize(11f);
            tvStatus.setTypeface(null, android.graphics.Typeface.BOLD);
            tvStatus.setPadding(18, 6, 18, 6);
            row.addView(tvStatus);
            card.addView(row);

            TextView tvMeta = new TextView(this);
            tvMeta.setText(
                    "Lịch ca: "
                            + sess.scheduledRange
                            + "  •  Thực tế: "
                            + sess.actualRange
                            + "\nGiờ công: "
                            + AdminUxFormatter.formatHours(sess.workedMinutes)
                            + " (Chuẩn: "
                            + AdminUxFormatter.formatHours(sess.regularMinutes)
                            + ", OT: "
                            + AdminUxFormatter.formatHours(sess.otMinutes)
                            + (sess.lateMinutes > 0 ? ", Muộn: " + sess.lateMinutes + "p" : "")
                            + ")");
            tvMeta.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            tvMeta.setTextSize(12f);
            tvMeta.setPadding(0, 6, 0, 0);
            card.addView(tvMeta);

            binding.containerEmpSessions.addView(card);
        }
    }

    private String formatBucketDetail(WorkHoursChartAggregator.Bucket b) {
        if (b == null) return "Chạm vào từng cột để xem chi tiết giờ công.";
        return b.detailTitle
                + " • Tổng: "
                + AdminUxFormatter.formatHours(b.totalMinutes)
                + "\nChuẩn: "
                + AdminUxFormatter.formatHours(b.regularMinutes)
                + " • OT: "
                + AdminUxFormatter.formatHours(b.otMinutes)
                + " • Ca đêm: "
                + AdminUxFormatter.formatHours(b.nightMinutes)
                + " • "
                + b.shiftCount
                + " ca hoàn tất";
    }

    private static String shortenFirstName(String fullName) {
        if (fullName == null || fullName.trim().isEmpty()) return "Nhân sự";
        String[] parts = fullName.trim().split("\\s+");
        return parts[parts.length - 1];
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(34, 24, 34, 24);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 16;
        card.setLayoutParams(lp);
        return card;
    }
}
