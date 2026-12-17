package com.smartattendance.mobile.features.admin;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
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
import com.smartattendance.mobile.databinding.ActivityAdminRevenueBinding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Biểu đồ doanh thu chi tiết (Theo ngày / Theo tuần / Theo quý + Chọn khoảng ngày kèm lịch)
 * và sổ doanh thu Chuỗi Cafe:
 * - OWNER / ADMIN: xem biểu đồ doanh thu + Labor Cost %, duyệt sửa doanh thu đã khóa, đối soát công (KHÔNG nhập doanh thu).
 * - ACCOUNTANT: xem biểu đồ chi tiết doanh thu (chỉ doanh thu, ẩn Labor Cost %), nhập/chốt khóa doanh thu và gửi yêu cầu sửa.
 */
public class AdminRevenueActivity extends AppCompatActivity {

    private static final int TAB_LEDGER = 0;
    private static final int TAB_EDIT_REQUESTS = 1;
    private static final int TAB_MANUAL_ADJ = 2;

    private ActivityAdminRevenueBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private String actorRole;
    private boolean canInputRevenue;
    private boolean canViewLaborCost;

    private final List<AdminPlatformApi.AdminBranchDto> branches = new ArrayList<>();
    private final List<AdminPlatformApi.DailyRevenueDto> revenues = new ArrayList<>();
    private final List<AdminPlatformApi.RevenueEditRequestDto> editRequests = new ArrayList<>();
    private final List<AdminPlatformApi.ManualAdjustmentAuditDto> manualAdjustments = new ArrayList<>();

    private String selectedBranchId = null;
    private int activeTab = TAB_LEDGER;
    private RevenueChartAggregator.Granularity granularity = RevenueChartAggregator.Granularity.DAY;
    private LocalDate fromDate;
    private LocalDate toDate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminRevenueBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        actorRole = sessionManager.getUserRole();
        if (!AdminAccessPolicy.canViewRevenue(actorRole)) {
            Toast.makeText(this, "Chỉ Chủ hệ thống, Kế toán hoặc Quản lý chi nhánh Cafe có quyền xem doanh thu.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        canInputRevenue = AdminAccessPolicy.canSubmitOpenRevenue(actorRole);
        canViewLaborCost = AdminAccessPolicy.canViewLaborCost(actorRole);
        boolean canManageRev = AdminAccessPolicy.canManageRevenue(actorRole);
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        // Configure role-specific UI visibility
        if (canViewLaborCost) {
            binding.tvRevenueTitle.setText("Chi tiết Doanh thu & Labor Cost");
            binding.tvRevenueSubtitle.setText("Biểu đồ ngày / tuần / quý • Labor Cost % • Duyệt sửa");
            binding.containerRevLaborCost.setVisibility(View.VISIBLE);
        } else {
            binding.tvRevenueTitle.setText(
                    AdminAccessPolicy.canInputRevenue(actorRole)
                            ? "Chi tiết Doanh thu"
                            : "Doanh thu chi nhánh (Chỉ xem)");
            binding.tvRevenueSubtitle.setText(
                    AdminAccessPolicy.canInputRevenue(actorRole)
                            ? "Biểu đồ ngày / tuần / quý • Nhập & chốt khóa sổ doanh thu"
                            : "Biểu đồ ngày / tuần / quý • Chỉ xem doanh thu chi nhánh phụ trách");
            binding.containerRevLaborCost.setVisibility(View.GONE);
        }
        binding.btnAddRevenue.setVisibility(canInputRevenue ? View.VISIBLE : View.GONE);
        binding.btnCheckOverdueAlerts.setVisibility(canManageRev ? View.VISIBLE : View.GONE);

        // Initialize default range (DAY = last 30 days)
        LocalDate[] defaults =
                RevenueChartAggregator.defaultRangeFor(
                        granularity, LocalDate.now(AdminUxFormatter.VN_ZONE));
        fromDate = defaults[0];
        toDate = defaults[1];
        syncDateInputs();
        styleGranularityChips();

        binding.btnBackAdminRevenue.setOnClickListener(v -> finish());
        binding.btnAddRevenue.setOnClickListener(
                v -> {
                    if (canInputRevenue) showUpsertRevenueDialog(null);
                });
        binding.btnCheckOverdueAlerts.setOnClickListener(v -> runOverdueCheck());

        binding.chipGranularityDay.setOnClickListener(
                v -> switchGranularity(RevenueChartAggregator.Granularity.DAY));
        binding.chipGranularityWeek.setOnClickListener(
                v -> switchGranularity(RevenueChartAggregator.Granularity.WEEK));
        binding.chipGranularityQuarter.setOnClickListener(
                v -> switchGranularity(RevenueChartAggregator.Granularity.QUARTER));

        binding.btnPickFromDate.setOnClickListener(v -> openDatePicker(true));
        binding.btnPickToDate.setOnClickListener(v -> openDatePicker(false));
        binding.btnApplyDateRange.setOnClickListener(v -> applyManualDateRange());

        binding.chartRevenueBars.setOnBucketSelectedListener(this::renderSelectedBucketHint);

        binding.tabRevLedger.setOnClickListener(v -> switchTab(TAB_LEDGER));
        binding.tabRevEditRequests.setVisibility(canManageRev ? View.VISIBLE : View.GONE);
        binding.tabRevEditRequests.setOnClickListener(v -> switchTab(TAB_EDIT_REQUESTS));
        binding.tabRevManualAdj.setOnClickListener(v -> switchTab(TAB_MANUAL_ADJ));
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadBranchesAndData();
    }

    private void switchGranularity(RevenueChartAggregator.Granularity next) {
        granularity = next;
        LocalDate[] defaults =
                RevenueChartAggregator.defaultRangeFor(
                        granularity, LocalDate.now(AdminUxFormatter.VN_ZONE));
        fromDate = defaults[0];
        toDate = defaults[1];
        syncDateInputs();
        styleGranularityChips();
        loadAllRevenuePanels();
    }

    private void styleGranularityChips() {
        TextView[] chips = {
            binding.chipGranularityDay, binding.chipGranularityWeek, binding.chipGranularityQuarter
        };
        RevenueChartAggregator.Granularity[] modes = {
            RevenueChartAggregator.Granularity.DAY,
            RevenueChartAggregator.Granularity.WEEK,
            RevenueChartAggregator.Granularity.QUARTER
        };
        for (int i = 0; i < chips.length; i++) {
            boolean active = modes[i] == granularity;
            chips[i].setBackgroundResource(active ? R.drawable.bg_segmented_active : 0);
            chips[i].setTextColor(
                    ContextCompat.getColor(
                            this, active ? R.color.text_primary : R.color.text_secondary));
        }
        String label =
                granularity == RevenueChartAggregator.Granularity.QUARTER
                        ? "Theo quý (" + fromDate.getYear() + ")"
                        : (granularity == RevenueChartAggregator.Granularity.WEEK
                                ? "Theo tuần"
                                : "Theo ngày");
        binding.tvChartRangeLabel.setText(label);
    }

    private void syncDateInputs() {
        binding.edtRevFromDate.setText(fromDate.toString());
        binding.edtRevToDate.setText(toDate.toString());
    }

    private void openDatePicker(boolean isFrom) {
        LocalDate initial = parseDateOrFallback(
                (isFrom ? binding.edtRevFromDate : binding.edtRevToDate).getText().toString(),
                isFrom ? fromDate : toDate);
        DatePickerDialog dialog =
                new DatePickerDialog(
                        this,
                        (view, year, monthZeroBased, dayOfMonth) -> {
                            LocalDate picked = LocalDate.of(year, monthZeroBased + 1, dayOfMonth);
                            if (isFrom) {
                                fromDate = picked;
                                if (fromDate.isAfter(toDate)) {
                                    toDate = fromDate;
                                }
                            } else {
                                toDate = picked;
                                if (toDate.isBefore(fromDate)) {
                                    fromDate = toDate;
                                }
                            }
                            syncDateInputs();
                            loadAllRevenuePanels();
                        },
                        initial.getYear(),
                        initial.getMonthValue() - 1,
                        initial.getDayOfMonth());
        dialog.show();
    }

    private void applyManualDateRange() {
        String rawFrom = binding.edtRevFromDate.getText().toString().trim();
        String rawTo = binding.edtRevToDate.getText().toString().trim();
        try {
            LocalDate parsedFrom = LocalDate.parse(rawFrom);
            LocalDate parsedTo = LocalDate.parse(rawTo);
            if (parsedFrom.isAfter(parsedTo)) {
                Toast.makeText(this, "Từ ngày không được sau Đến ngày.", Toast.LENGTH_SHORT).show();
                return;
            }
            fromDate = parsedFrom;
            toDate = parsedTo;
            styleGranularityChips();
            loadAllRevenuePanels();
        } catch (Exception ex) {
            Toast.makeText(
                            this,
                            "Định dạng ngày hợp lệ là YYYY-MM-DD (hoặc chạm biểu tượng lịch bên cạnh).",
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

    private void renderSelectedBucketHint(RevenueChartAggregator.Bucket b) {
        if (b == null) {
            binding.tvChartSelectedDetail.setText(
                    "Chạm vào từng cột trên biểu đồ để xem chi tiết doanh thu.");
            return;
        }
        binding.tvChartSelectedDetail.setText(
                b.detailTitle
                        + " • Tổng: "
                        + AdminUxFormatter.formatVnd(b.totalRevenue)
                        + "\nĐã khóa: "
                        + AdminUxFormatter.formatVnd(b.lockedRevenue)
                        + " • Đang mở: "
                        + AdminUxFormatter.formatVnd(b.openRevenue)
                        + " • "
                        + b.orderCount
                        + " đơn");
    }

    private void switchTab(int tab) {
        activeTab = tab;
        styleTabs();
        renderActiveTab();
    }

    private void styleTabs() {
        TextView[] tabs = {binding.tabRevLedger, binding.tabRevEditRequests, binding.tabRevManualAdj};
        for (int i = 0; i < tabs.length; i++) {
            boolean active = i == activeTab;
            tabs[i].setBackgroundResource(active ? R.drawable.bg_segmented_active : 0);
            tabs[i].setTextColor(
                    ContextCompat.getColor(this, active ? R.color.text_primary : R.color.text_secondary));
        }
    }

    private void loadBranchesAndData() {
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
                                            loadAllRevenuePanels();
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Throwable t) {
                                loadAllRevenuePanels();
                            }
                        });
    }

    private void renderBranchStrip() {
        binding.revenueBranchStrip.removeAllViews();
        if (AdminAccessPolicy.canSwitchAllBranches(actorRole)) {
            binding.revenueBranchStrip.addView(makeChip("Tất cả chi nhánh", selectedBranchId == null, null));
        }
        for (AdminPlatformApi.AdminBranchDto b : branches) {
            boolean active = b.id != null && b.id.equals(selectedBranchId);
            binding.revenueBranchStrip.addView(makeChip(b.name, active, b.id));
        }
    }

    private TextView makeChip(String label, boolean active, String branchId) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12f);
        tv.setPadding(28, 12, 28, 12);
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
                    renderBranchStrip();
                    loadAllRevenuePanels();
                });
        return tv;
    }

    private void loadAllRevenuePanels() {
        String from = fromDate.toString();
        String to = toDate.toString();

        adminApi.getRevenueSummary(from, to, selectedBranchId)
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.RevenueSummaryDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.RevenueSummaryDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.RevenueSummaryDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                bindSummary(res.body().data);
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.RevenueSummaryDto>> call,
                                    @NonNull Throwable t) {}
                        });

        if (AdminAccessPolicy.canManageRevenue(actorRole)) {
            adminApi.getRevenueEditRequests(null)
                    .enqueue(
                            new Callback<ApiEnvelope<List<AdminPlatformApi.RevenueEditRequestDto>>>() {
                                @Override
                                public void onResponse(
                                        @NonNull Call<ApiEnvelope<List<AdminPlatformApi.RevenueEditRequestDto>>> call,
                                        @NonNull Response<ApiEnvelope<List<AdminPlatformApi.RevenueEditRequestDto>>> res) {
                                    runOnUiThread(
                                            () -> {
                                                if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                                    editRequests.clear();
                                                    editRequests.addAll(res.body().data);
                                                    long pendingCount =
                                                            editRequests.stream()
                                                                    .filter(r -> "PENDING".equalsIgnoreCase(r.status))
                                                                    .count();
                                                    binding.tabRevEditRequests.setText("Duyệt sửa (" + pendingCount + ")");
                                                    if (activeTab == TAB_EDIT_REQUESTS) renderActiveTab();
                                                }
                                            });
                                }

                                @Override
                                public void onFailure(
                                        @NonNull Call<ApiEnvelope<List<AdminPlatformApi.RevenueEditRequestDto>>> call,
                                        @NonNull Throwable t) {}
                            });
        }

        adminApi.getManualAdjustments(selectedBranchId)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.ManualAdjustmentAuditDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManualAdjustmentAuditDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ManualAdjustmentAuditDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                                manualAdjustments.clear();
                                                manualAdjustments.addAll(res.body().data);
                                                binding.tabRevManualAdj.setText(
                                                        "Đối soát (" + manualAdjustments.size() + ")");
                                                if (activeTab == TAB_MANUAL_ADJ) renderActiveTab();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManualAdjustmentAuditDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void bindSummary(AdminPlatformApi.RevenueSummaryDto s) {
        List<RevenueChartAggregator.Bucket> buckets =
                RevenueChartAggregator.aggregate(s.dailySeries, granularity, fromDate, toDate);
        binding.chartRevenueBars.setBuckets(buckets);
        if (buckets.isEmpty()) {
            binding.tvChartSelectedDetail.setText(
                    "Chưa có dữ liệu doanh thu trong khoảng " + fromDate + " đến " + toDate + ".");
        }

        binding.tvRevTotalHeading.setText("Tổng doanh thu (" + fromDate + " → " + toDate + ")");
        binding.tvRevTotalAmount.setText(AdminUxFormatter.formatVnd(s.totalRevenue));
        binding.tvRevSplitBreakdown.setText(
                "Đã khóa: "
                        + AdminUxFormatter.formatVnd(s.lockedRevenue)
                        + " ("
                        + s.lockedCount
                        + ") • Đang mở: "
                        + AdminUxFormatter.formatVnd(s.openRevenue)
                        + " ("
                        + s.openCount
                        + ") • "
                        + s.totalOrders
                        + " đơn");

        if (canViewLaborCost) {
            binding.containerRevLaborCost.setVisibility(View.VISIBLE);
            if (s.laborCostPercent != null) {
                binding.tvRevLaborPercent.setText(s.laborCostPercent.toPlainString() + "%");
                int colorRes =
                        "HIGH".equalsIgnoreCase(s.laborCostStatus)
                                ? R.color.danger
                                : ("WARNING".equalsIgnoreCase(s.laborCostStatus)
                                        ? R.color.warning_dark
                                        : R.color.success_dark);
                binding.tvRevLaborPercent.setTextColor(ContextCompat.getColor(this, colorRes));
            } else {
                binding.tvRevLaborPercent.setText("—");
                binding.tvRevLaborPercent.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            }
            binding.tvRevLaborStatus.setText(
                    "Quỹ lương: "
                            + AdminUxFormatter.formatVnd(s.totalPayrollCost)
                            + " • "
                            + AdminUxFormatter.formatLaborCostStatus(s.laborCostStatus));
        } else {
            binding.containerRevLaborCost.setVisibility(View.GONE);
        }

        if (s.overdueAlerts != null && !s.overdueAlerts.isEmpty()) {
            binding.tvRevOverdueBanner.setVisibility(View.VISIBLE);
            binding.tvRevOverdueBanner.setText(
                    "Cảnh báo chậm chốt khóa: "
                            + s.overdueAlerts.size()
                            + " ngày doanh thu chưa chốt ("
                            + s.overdueAlerts.get(0).message
                            + ")");
        } else {
            binding.tvRevOverdueBanner.setVisibility(View.GONE);
        }

        revenues.clear();
        if (s.revenues != null) {
            revenues.addAll(s.revenues);
        }
        binding.tabRevLedger.setText("Sổ ngày (" + revenues.size() + ")");
        if (activeTab == TAB_LEDGER) renderActiveTab();
    }

    private void renderActiveTab() {
        binding.containerRevenueContent.removeAllViews();
        if (activeTab == TAB_LEDGER) {
            renderLedgerTab();
        } else if (activeTab == TAB_EDIT_REQUESTS) {
            renderEditRequestsTab();
        } else {
            renderManualAdjustmentsTab();
        }
    }

    private void renderLedgerTab() {
        if (revenues.isEmpty()) {
            addEmpty(
                    canInputRevenue
                            ? "Chưa có doanh thu nào trong khoảng ngày chọn. Bấm '+ Nhập ngày' để ghi nhận."
                            : "Chưa có dữ liệu doanh thu nào trong khoảng ngày chọn.");
            return;
        }
        for (AdminPlatformApi.DailyRevenueDto r : revenues) {
            LinearLayout card = makeCard();
            boolean locked = "LOCKED".equalsIgnoreCase(r.status);
            addTitle(
                    card,
                    r.branchName
                            + " • "
                            + r.revenueDate
                            + "  ("
                            + AdminUxFormatter.formatVnd(r.totalRevenue)
                            + ")");
            String overdueNote =
                    (!locked && r.daysOpen >= 3) ? " • QUÁ " + r.daysOpen + " NGÀY CHƯA CHỐT" : "";
            addSub(
                    card,
                    AdminUxFormatter.formatRevenueStatus(r.status)
                            + " • "
                            + r.orderCount
                            + " đơn"
                            + overdueNote
                            + (r.note != null && !r.note.isEmpty() ? "\nGhi chú: " + r.note : "")
                            + (r.lockedByName != null ? "\nNgười chốt: " + r.lockedByName : ""));

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setPadding(0, 16, 0, 0);

            boolean canLockAndRequestEdit = AdminAccessPolicy.canInputRevenue(actorRole);
            if (canInputRevenue) {
                if (!locked) {
                    actions.addView(
                            makeActionPill(
                                    "Sửa số liệu",
                                    R.drawable.bg_pill_neutral,
                                    R.color.text_body,
                                    v -> showUpsertRevenueDialog(r),
                                    false));
                    if (canLockAndRequestEdit) {
                        actions.addView(
                                makeActionPill(
                                        "Chốt khóa",
                                        R.drawable.bg_pill_teal_solid,
                                        R.color.white,
                                        v -> confirmLockRevenue(r),
                                        true));
                    }
                } else if (canLockAndRequestEdit) {
                    actions.addView(
                            makeActionPill(
                                    "Xin sửa (kèm lý do)",
                                    R.drawable.bg_pill_warning,
                                    R.color.warning_dark,
                                    v -> showRequestEditDialog(r),
                                    false));
                }
                actions.addView(
                        makeActionPill(
                                "Lịch sử",
                                R.drawable.bg_pill_teal,
                                R.color.primary,
                                v -> showHistoryDialog(r),
                                actions.getChildCount() > 0));
            } else {
                // OWNER: chỉ xem biểu đồ/chi tiết & lịch sử thay đổi, không nhập/khóa doanh thu
                actions.addView(
                        makeActionPill(
                                "Lịch sử thay đổi",
                                R.drawable.bg_pill_teal,
                                R.color.primary,
                                v -> showHistoryDialog(r),
                                false));
            }

            card.addView(actions);
            binding.containerRevenueContent.addView(card);
        }
    }

    private void renderEditRequestsTab() {
        if (editRequests.isEmpty()) {
            addEmpty("Không có yêu cầu điều chỉnh doanh thu đã khóa nào.");
            return;
        }
        boolean canApprove = AdminAccessPolicy.canApproveLockedRevenueEdit(actorRole);
        for (AdminPlatformApi.RevenueEditRequestDto req : editRequests) {
            LinearLayout card = makeCard();
            addTitle(
                    card,
                    req.branchName
                            + " • "
                            + req.revenueDate
                            + " ("
                            + AdminUxFormatter.formatRevenueEditStatus(req.status)
                            + ")");
            addSub(
                    card,
                    "Hiện tại: "
                            + AdminUxFormatter.formatVnd(req.currentRevenue)
                            + "  →  Đề xuất: "
                            + AdminUxFormatter.formatVnd(req.proposedRevenue)
                            + " ("
                            + req.proposedOrderCount
                            + " đơn)\nLý do: "
                            + req.reason
                            + "\nNgười gửi: "
                            + req.requestedByName
                            + (req.decidedByName != null ? " • Người duyệt: " + req.decidedByName : ""));

            if (canApprove && "PENDING".equalsIgnoreCase(req.status)) {
                LinearLayout actions = new LinearLayout(this);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                actions.setPadding(0, 16, 0, 0);
                actions.addView(
                        makeActionPill(
                                "Phê duyệt",
                                R.drawable.bg_pill_teal_solid,
                                R.color.white,
                                v -> decideEditRequest(req, "APPROVE"),
                                false));
                actions.addView(
                        makeActionPill(
                                "Từ chối",
                                R.drawable.bg_pill_warning,
                                R.color.warning_dark,
                                v -> decideEditRequest(req, "REJECT"),
                                true));
                card.addView(actions);
            }
            binding.containerRevenueContent.addView(card);
        }
    }

    private void renderManualAdjustmentsTab() {
        if (manualAdjustments.isEmpty()) {
            addEmpty("Chưa có lượt chỉnh sửa giờ chấm công thủ công nào được duyệt.");
            return;
        }
        boolean canReview = AdminAccessPolicy.canReviewManualAdjustments(actorRole);
        for (AdminPlatformApi.ManualAdjustmentAuditDto m : manualAdjustments) {
            LinearLayout card = makeCard();
            String ccStatus = m.crossCheckStatus != null && !m.crossCheckStatus.isEmpty()
                    ? m.crossCheckStatus
                    : "UNREVIEWED";
            String ccBadge = "VERIFIED".equalsIgnoreCase(ccStatus)
                    ? " [Đã đối soát]"
                    : ("FLAGGED".equalsIgnoreCase(ccStatus) ? " [Nghi vấn]" : " [Chưa đối soát]");
            addTitle(card, m.employeeDisplay + " • " + (m.branchName != null ? m.branchName : "") + ccBadge);
            addSub(
                    card,
                    "Mục: "
                            + m.summary
                            + "\nLý do nhân viên: "
                            + m.employeeReason
                            + "\nNgười duyệt: "
                            + m.approverName
                            + " • Lý do duyệt: "
                            + m.approverComment
                            + (m.crossCheckNote != null && !m.crossCheckNote.isEmpty()
                                    ? "\nĐối soát: " + m.crossCheckNote
                                    : "")
                            + "\nThời gian: "
                            + AdminUxFormatter.formatIsoToShortVn(m.decidedAt));
            if (canReview) {
                LinearLayout actions = new LinearLayout(this);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                actions.setPadding(0, 14, 0, 0);
                actions.addView(makeActionPill("Xác nhận hợp lệ", R.drawable.bg_pill_teal_solid, R.color.white,
                        v -> submitManualReview(m, "VERIFIED", "Đã đối soát hợp lệ"), false));
                actions.addView(makeActionPill("Gắn cờ nghi vấn", R.drawable.bg_pill_warning, R.color.warning_dark,
                        v -> submitManualReview(m, "FLAGGED", "Cần giải trình lại lý do sửa công"), true));
                card.addView(actions);
            }
            binding.containerRevenueContent.addView(card);
        }
    }

    private void submitManualReview(
            AdminPlatformApi.ManualAdjustmentAuditDto item, String status, String note) {
        adminApi.reviewManualAdjustment(
                        item.requestId, new AdminPlatformApi.ReviewManualAdjustmentRequest(status, note))
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.ManualAdjustmentAuditDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.ManualAdjustmentAuditDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.ManualAdjustmentAuditDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful() && res.body() != null && res.body().success) {
                                                Toast.makeText(
                                                                AdminRevenueActivity.this,
                                                                "VERIFIED".equals(status)
                                                                        ? "Đã xác nhận hợp lệ bản ghi sửa công."
                                                                        : "Đã gắn cờ nghi vấn & thông báo Chủ/Quản lý.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                                loadBranchesAndData();
                                            } else {
                                                Toast.makeText(
                                                                AdminRevenueActivity.this,
                                                                AdminApiErrorParser.extractMessage(res, "Không thể cập nhật đối soát."),
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.ManualAdjustmentAuditDto>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                AdminRevenueActivity.this,
                                                                "Lỗi kết nối khi cập nhật đối soát.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void showUpsertRevenueDialog(AdminPlatformApi.DailyRevenueDto existing) {
        if (!canInputRevenue) {
            Toast.makeText(this, "Chỉ Kế toán được phép nhập doanh thu.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (branches.isEmpty()) {
            Toast.makeText(this, "Chưa có chi nhánh nào.", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        List<String> bNames = new ArrayList<>();
        int selIdx = 0;
        for (int i = 0; i < branches.size(); i++) {
            bNames.add(branches.get(i).name);
            String targetId = existing != null ? existing.branchId : selectedBranchId;
            if (targetId != null && targetId.equals(branches.get(i).id)) selIdx = i;
        }
        Spinner spnBranch = new Spinner(this);
        spnBranch.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, bNames));
        spnBranch.setSelection(selIdx);

        // Date input with inline Calendar icon picker
        LinearLayout dateRow = new LinearLayout(this);
        dateRow.setOrientation(LinearLayout.HORIZONTAL);
        dateRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText edtDate = makeInput("Ngày doanh thu (YYYY-MM-DD)", InputType.TYPE_CLASS_TEXT);
        edtDate.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        edtDate.setText(existing != null ? existing.revenueDate : AdminUxFormatter.todayDateString());

        ImageButton btnPickDialogDate = new ImageButton(this);
        btnPickDialogDate.setImageResource(R.drawable.ic_lucide_calendar);
        btnPickDialogDate.setColorFilter(ContextCompat.getColor(this, R.color.primary));
        btnPickDialogDate.setBackgroundResource(R.drawable.bg_pill_teal);
        btnPickDialogDate.setPadding(18, 18, 18, 18);
        btnPickDialogDate.setContentDescription("Chọn ngày doanh thu trên lịch");
        btnPickDialogDate.setOnClickListener(
                v -> {
                    LocalDate d0 = parseDateOrFallback(edtDate.getText().toString(), LocalDate.now(AdminUxFormatter.VN_ZONE));
                    new DatePickerDialog(
                                    this,
                                    (dp, y, m, day) ->
                                            edtDate.setText(
                                                    String.format(Locale.ROOT, "%04d-%02d-%02d", y, m + 1, day)),
                                    d0.getYear(),
                                    d0.getMonthValue() - 1,
                                    d0.getDayOfMonth())
                            .show();
                });
        dateRow.addView(edtDate);
        dateRow.addView(btnPickDialogDate);

        EditText edtAmount = makeInput("Tổng doanh thu (VNĐ)", InputType.TYPE_CLASS_NUMBER);
        if (existing != null && existing.totalRevenue != null) {
            edtAmount.setText(existing.totalRevenue.toBigInteger().toString());
        }

        EditText edtOrders = makeInput("Số đơn hàng", InputType.TYPE_CLASS_NUMBER);
        edtOrders.setText(existing != null ? String.valueOf(existing.orderCount) : "0");

        EditText edtNote = makeInput("Ghi chú cuối ngày (tùy chọn)", InputType.TYPE_CLASS_TEXT);
        if (existing != null && existing.note != null) edtNote.setText(existing.note);

        form.addView(spnBranch);
        form.addView(dateRow);
        form.addView(edtAmount);
        form.addView(edtOrders);
        form.addView(edtNote);

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Nhập doanh thu ngày" : "Cập nhật doanh thu (đang mở)")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu doanh thu",
                        (d, w) -> {
                            String date = edtDate.getText().toString().trim();
                            BigDecimal amt;
                            int orders;
                            try {
                                amt = new BigDecimal(edtAmount.getText().toString().trim());
                                orders = Integer.parseInt(edtOrders.getText().toString().trim());
                            } catch (Exception ex) {
                                Toast.makeText(this, "Vui lòng nhập số tiền và số đơn hợp lệ.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            String branchId = branches.get(spnBranch.getSelectedItemPosition()).id;
                            adminApi.upsertRevenue(
                                            new AdminPlatformApi.UpsertRevenueRequest(
                                                    branchId, date, amt, orders, edtNote.getText().toString().trim()))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.DailyRevenueDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.DailyRevenueDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.DailyRevenueDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminRevenueActivity.this,
                                                                                    "Đã lưu doanh thu ngày.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                    loadAllRevenuePanels();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminRevenueActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res,
                                                                                            "Không thể lưu doanh thu."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.DailyRevenueDto>> call,
                                                        @NonNull Throwable t) {
                                                    runOnUiThread(
                                                            () ->
                                                                    Toast.makeText(
                                                                                    AdminRevenueActivity.this,
                                                                                    "Lỗi kết nối máy chủ.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show());
                                                }
                                            });
                        })
                .show();
    }

    private void confirmLockRevenue(AdminPlatformApi.DailyRevenueDto r) {
        new AlertDialog.Builder(this)
                .setTitle("Chốt khóa doanh thu ngày " + r.revenueDate)
                .setMessage(
                        "Sau khi chốt khóa ("
                                + AdminUxFormatter.formatVnd(r.totalRevenue)
                                + "), dữ liệu sẽ không thể sửa trực tiếp. Mọi chỉnh sửa về sau phải gửi yêu cầu kèm lý do để Chủ hệ thống phê duyệt.")
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Xác nhận chốt khóa",
                        (d, w) ->
                                adminApi.lockRevenue(r.id, new AdminPlatformApi.LockRevenueRequest(r.version))
                                        .enqueue(
                                                new Callback<ApiEnvelope<AdminPlatformApi.DailyRevenueDto>>() {
                                                    @Override
                                                    public void onResponse(
                                                            @NonNull Call<ApiEnvelope<AdminPlatformApi.DailyRevenueDto>> call,
                                                            @NonNull Response<ApiEnvelope<AdminPlatformApi.DailyRevenueDto>> res) {
                                                        runOnUiThread(
                                                                () -> {
                                                                    if (res.isSuccessful()) {
                                                                        Toast.makeText(
                                                                                        AdminRevenueActivity.this,
                                                                                        "Đã chốt khóa doanh thu.",
                                                                                        Toast.LENGTH_SHORT)
                                                                                .show();
                                                                        loadAllRevenuePanels();
                                                                    } else {
                                                                        Toast.makeText(
                                                                                        AdminRevenueActivity.this,
                                                                                        AdminApiErrorParser.extractMessage(
                                                                                                res,
                                                                                                "Không thể chốt khóa."),
                                                                                        Toast.LENGTH_LONG)
                                                                                .show();
                                                                    }
                                                                });
                                                    }

                                                    @Override
                                                    public void onFailure(
                                                            @NonNull Call<ApiEnvelope<AdminPlatformApi.DailyRevenueDto>> call,
                                                            @NonNull Throwable t) {}
                                                }))
                .show();
    }

    private void showRequestEditDialog(AdminPlatformApi.DailyRevenueDto r) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        EditText edtAmt = makeInput("Doanh thu đề xuất mới (VNĐ)", InputType.TYPE_CLASS_NUMBER);
        edtAmt.setText(r.totalRevenue != null ? r.totalRevenue.toBigInteger().toString() : "0");
        EditText edtOrders = makeInput("Số đơn mới", InputType.TYPE_CLASS_NUMBER);
        edtOrders.setText(String.valueOf(r.orderCount));
        EditText edtReason = makeInput("Lý do điều chỉnh (BẮT BUỘC)", InputType.TYPE_CLASS_TEXT);

        form.addView(edtAmt);
        form.addView(edtOrders);
        form.addView(edtReason);

        new AlertDialog.Builder(this)
                .setTitle("Yêu cầu sửa doanh thu đã khóa")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Gửi Chủ hệ thống duyệt",
                        (d, w) -> {
                            String reason = edtReason.getText().toString().trim();
                            if (reason.isEmpty()) {
                                Toast.makeText(this, "Bắt buộc nhập lý do điều chỉnh.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            BigDecimal proposed;
                            int orders;
                            try {
                                proposed = new BigDecimal(edtAmt.getText().toString().trim());
                                orders = Integer.parseInt(edtOrders.getText().toString().trim());
                            } catch (Exception ex) {
                                Toast.makeText(this, "Số liệu đề xuất không hợp lệ.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            adminApi.requestEditRevenue(
                                            r.id,
                                            new AdminPlatformApi.CreateRevenueEditRequest(proposed, orders, reason))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.RevenueEditRequestDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.RevenueEditRequestDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.RevenueEditRequestDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminRevenueActivity.this,
                                                                                    "Đã gửi yêu cầu duyệt sửa doanh thu.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                    loadAllRevenuePanels();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminRevenueActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res,
                                                                                            "Không thể gửi yêu cầu."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.RevenueEditRequestDto>> call,
                                                        @NonNull Throwable t) {}
                                            });
                        })
                .show();
    }

    private void decideEditRequest(AdminPlatformApi.RevenueEditRequestDto req, String decision) {
        EditText edtNote = makeInput("Ghi chú xác nhận của Chủ hệ thống", InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
                .setTitle("APPROVE".equals(decision) ? "Phê duyệt sửa doanh thu" : "Từ chối sửa doanh thu")
                .setMessage(
                        req.branchName
                                + " ("
                                + req.revenueDate
                                + ")\n"
                                + AdminUxFormatter.formatVnd(req.currentRevenue)
                                + " → "
                                + AdminUxFormatter.formatVnd(req.proposedRevenue)
                                + "\nLý do: "
                                + req.reason)
                .setView(edtNote)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Xác nhận",
                        (d, w) ->
                                adminApi.decideRevenueEditRequest(
                                                req.id,
                                                new AdminPlatformApi.DecideRevenueEditRequest(
                                                        decision, req.version, edtNote.getText().toString().trim()))
                                        .enqueue(
                                                new Callback<ApiEnvelope<AdminPlatformApi.RevenueEditRequestDto>>() {
                                                    @Override
                                                    public void onResponse(
                                                            @NonNull Call<ApiEnvelope<AdminPlatformApi.RevenueEditRequestDto>> call,
                                                            @NonNull Response<ApiEnvelope<AdminPlatformApi.RevenueEditRequestDto>> res) {
                                                        runOnUiThread(
                                                                () -> {
                                                                    if (res.isSuccessful()) {
                                                                        Toast.makeText(
                                                                                        AdminRevenueActivity.this,
                                                                                        "Đã xử lý yêu cầu điều chỉnh.",
                                                                                        Toast.LENGTH_SHORT)
                                                                                .show();
                                                                        loadAllRevenuePanels();
                                                                    } else {
                                                                        Toast.makeText(
                                                                                        AdminRevenueActivity.this,
                                                                                        AdminApiErrorParser.extractMessage(
                                                                                                res,
                                                                                                "Không thể xử lý yêu cầu."),
                                                                                        Toast.LENGTH_LONG)
                                                                                .show();
                                                                    }
                                                                });
                                                    }

                                                    @Override
                                                    public void onFailure(
                                                            @NonNull Call<ApiEnvelope<AdminPlatformApi.RevenueEditRequestDto>> call,
                                                            @NonNull Throwable t) {}
                                                }))
                .show();
    }

    private void showHistoryDialog(AdminPlatformApi.DailyRevenueDto r) {
        adminApi.getRevenueHistory(r.id)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.RevenueChangeLogDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.RevenueChangeLogDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.RevenueChangeLogDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (!res.isSuccessful() || res.body() == null || res.body().data == null) {
                                                Toast.makeText(
                                                                AdminRevenueActivity.this,
                                                                "Không tải được lịch sử.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                                return;
                                            }
                                            StringBuilder sb = new StringBuilder();
                                            for (AdminPlatformApi.RevenueChangeLogDto l : res.body().data) {
                                                sb.append("• ")
                                                        .append(AdminUxFormatter.formatRevenueAction(l.action))
                                                        .append("\n  ")
                                                        .append(AdminUxFormatter.formatVnd(l.oldValue))
                                                        .append(" → ")
                                                        .append(AdminUxFormatter.formatVnd(l.newValue))
                                                        .append("\n  Người thực hiện: ")
                                                        .append(l.actorName);
                                                if (l.approvedByName != null) {
                                                    sb.append(" • Duyệt: ").append(l.approvedByName);
                                                }
                                                if (l.reason != null && !l.reason.isEmpty()) {
                                                    sb.append("\n  Lý do: ").append(l.reason);
                                                }
                                                sb.append("\n  ")
                                                        .append(AdminUxFormatter.formatIsoToShortVn(l.createdAt))
                                                        .append("\n\n");
                                            }
                                            new AlertDialog.Builder(AdminRevenueActivity.this)
                                                    .setTitle("Lịch sử bất biến • " + r.revenueDate)
                                                    .setMessage(sb.length() == 0 ? "Chưa có bản ghi." : sb.toString())
                                                    .setPositiveButton("Đóng", null)
                                                    .show();
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.RevenueChangeLogDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void runOverdueCheck() {
        adminApi.checkOverdueRevenues()
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.OverdueCheckResultDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.OverdueCheckResultDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.OverdueCheckResultDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                                AdminPlatformApi.OverdueCheckResultDto d = res.body().data;
                                                Toast.makeText(
                                                                AdminRevenueActivity.this,
                                                                "Đã quét xong: phát mới "
                                                                        + d.alertsTriggered
                                                                        + " cảnh báo, tổng "
                                                                        + (d.overdueEntries != null ? d.overdueEntries.size() : 0)
                                                                        + " ngày quá hạn chốt.",
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                                loadAllRevenuePanels();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.OverdueCheckResultDto>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private TextView makeActionPill(
            String text, int bgRes, int textColorRes, View.OnClickListener listener, boolean addLeftMargin) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setBackgroundResource(bgRes);
        tv.setTextColor(ContextCompat.getColor(this, textColorRes));
        tv.setTextSize(11.5f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(22, 10, 22, 10);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (addLeftMargin) lp.leftMargin = 12;
        tv.setLayoutParams(lp);
        tv.setOnClickListener(listener);
        return tv;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(34, 26, 34, 26);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 18;
        card.setLayoutParams(lp);
        return card;
    }

    private void addTitle(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tv.setTextSize(14f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        parent.addView(tv);
    }

    private void addSub(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_body));
        tv.setTextSize(12f);
        tv.setPadding(0, 6, 0, 0);
        parent.addView(tv);
    }

    private void addEmpty(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tv.setPadding(8, 20, 8, 20);
        binding.containerRevenueContent.addView(tv);
    }

    private EditText makeInput(String hint, int inputType) {
        EditText edt = new EditText(this);
        edt.setHint(hint);
        edt.setInputType(inputType);
        edt.setTextSize(14f);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 14;
        edt.setLayoutParams(lp);
        return edt;
    }
}
