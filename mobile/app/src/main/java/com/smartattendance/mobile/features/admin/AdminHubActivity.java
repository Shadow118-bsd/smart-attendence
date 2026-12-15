package com.smartattendance.mobile.features.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.AdminPlatformApi;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.core.ui.BottomNavHelper;
import com.smartattendance.mobile.databinding.ActivityAdminHubBinding;
import com.smartattendance.mobile.features.manager.ApprovalListActivity;
import com.smartattendance.mobile.features.manager.ManagerLivePresenceActivity;
import com.smartattendance.mobile.features.notifications.NotificationsActivity;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import retrofit2.Response;

/**
 * Trung tâm Quản trị & Dashboard theo Role (OWNER / ADMIN / HR / ACCOUNTANT / MANAGER).
 * Hiển thị Doanh thu & Labor Cost % (CAFE), Chi tiết chi nhánh (Họ tên - Chức danh),
 * KPI + 2 biểu đồ Canvas native và tải song song các API bằng ExecutorService.
 */
public class AdminHubActivity extends AppCompatActivity {

    private ActivityAdminHubBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private Slice3Api slice3Api;
    private final ExecutorService executor = Executors.newFixedThreadPool(5);

    private final List<AdminPlatformApi.AdminBranchDto> branches = new ArrayList<>();
    private String selectedBranchId = null; // null == ALL (for tenant-wide roles)
    private String role;
    private String orgType = "HYBRID";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminHubBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        role = sessionManager.getUserRole();
        orgType = sessionManager.getOrgType();

        if (!AdminAccessPolicy.canAccessAdminHub(role)) {
            Toast.makeText(this, "Tài khoản không có quyền truy cập khu vực quản trị.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        slice3Api = ApiClient.createSlice3Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        bindHeaderAndPermissions();
        bindActions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadDashboardParallel();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    private void bindHeaderAndPermissions() {
        boolean isExecutiveHome = AdminAccessPolicy.isExecutiveDashboardOnly(role);
        binding.btnBackAdminHub.setVisibility(isExecutiveHome ? View.GONE : View.VISIBLE);
        binding.btnHubNotifications.setVisibility(isExecutiveHome ? View.VISIBLE : View.GONE);
        binding.containerHubBottomNav.setVisibility(isExecutiveHome ? View.VISIBLE : View.GONE);
        if (isExecutiveHome) {
            BottomNavHelper.bind(this, binding.getRoot(), BottomNavHelper.TAB_HOME);
        }

        binding.tvAdminHubTitle.setText("Dashboard • " + AdminUxFormatter.formatRole(role));
        binding.tvAdminHubSubtitle.setText(
                sessionManager.getUserName() + " • " + AdminUxFormatter.formatOrgType(orgType));

        if (!AdminAccessPolicy.canManageOrgAndBranches(role)) {
            binding.tvCardBranchesSub.setText("Xem thông tin chi nhánh");
        }
        if (!AdminAccessPolicy.canCreateOrEditUsers(role)) {
            binding.tvCardUsersSub.setText(
                    AdminAccessPolicy.canManageBranchInvites(role)
                            ? "Nhân sự, Mã mời 1h & Reset máy"
                            : "Xem danh sách nhân sự");
        } else {
            binding.tvCardUsersSub.setText("Tài khoản, Mã mời 1h & Reset máy");
        }

        boolean canRevenue = AdminAccessPolicy.canViewRevenue(role);
        boolean canLabor = AdminAccessPolicy.canViewLaborCost(role);
        boolean isAccountantOnly = "ACCOUNTANT".equalsIgnoreCase(role);
        binding.sectionCafeFinance.setVisibility(canRevenue ? View.VISIBLE : View.GONE);
        binding.containerHubLaborMetric.setVisibility(canLabor ? View.VISIBLE : View.GONE);

        // Giao diện Dashboard Kế toán: gọn gàng, đưa thẳng 2 chức năng Doanh thu & Làm lương lên đầu, ẩn phần vận hành ca
        binding.sectionHubAccountantWorkspace.setVisibility(isAccountantOnly ? View.VISIBLE : View.GONE);
        binding.sectionHubOpsDashboard.setVisibility(isAccountantOnly ? View.GONE : View.VISIBLE);

        if (!isAccountantOnly) {
            binding.cardAdminRevenue.setVisibility(canRevenue ? View.VISIBLE : View.GONE);
            if (canRevenue) {
                binding.tvCardRevenueTitle.setText("Chi tiết Doanh thu & Labor Cost");
                binding.tvCardRevenueSub.setText("Biểu đồ ngày/tuần/quý, duyệt sửa & đối soát công");
            }
            binding.cardAdminApprovals.setVisibility(
                    AdminAccessPolicy.canApproveRequests(role) ? View.VISIBLE : View.GONE);
        }
    }

    private void bindActions() {
        binding.btnBackAdminHub.setOnClickListener(v -> finish());
        binding.btnHubNotifications.setOnClickListener(
                v -> startActivity(new Intent(this, NotificationsActivity.class)));
        binding.btnRefreshAdminHub.setOnClickListener(v -> loadDashboardParallel());

        binding.cardKpiInShift.setOnClickListener(
                v -> startActivity(new Intent(this, ManagerLivePresenceActivity.class)));
        binding.cardKpiWarnings.setOnClickListener(
                v -> startActivity(new Intent(this, ManagerLivePresenceActivity.class)));
        binding.cardKpiEmployees.setOnClickListener(
                v -> startActivity(new Intent(this, AdminUsersActivity.class)));
        binding.cardKpiPending.setOnClickListener(
                v -> {
                    if (AdminAccessPolicy.canApproveRequests(role)) {
                        startActivity(new Intent(this, ApprovalListActivity.class));
                    }
                });

        binding.sectionCafeFinance.setOnClickListener(
                v -> startActivity(new Intent(this, AdminRevenueActivity.class)));
        binding.cardAccPrimaryRevenue.setOnClickListener(
                v -> startActivity(new Intent(this, AdminRevenueActivity.class)));
        binding.cardAccPrimaryPayroll.setOnClickListener(
                v -> startActivity(new Intent(this, AdminPayrollActivity.class)));
        binding.cardAccUtilUsers.setOnClickListener(
                v -> startActivity(new Intent(this, AdminUsersActivity.class)));
        binding.cardAccUtilAudit.setOnClickListener(
                v -> startActivity(new Intent(this, AdminAuditLogsActivity.class)));
        binding.cardAdminRevenue.setOnClickListener(
                v -> startActivity(new Intent(this, AdminRevenueActivity.class)));

        binding.cardAdminBranches.setOnClickListener(
                v -> startActivity(new Intent(this, AdminBranchesActivity.class)));
        binding.cardAdminUsers.setOnClickListener(
                v -> startActivity(new Intent(this, AdminUsersActivity.class)));
        binding.cardAdminRoster.setOnClickListener(
                v -> startActivity(new Intent(this, AdminRosterActivity.class)));
        binding.cardAdminPayroll.setOnClickListener(
                v -> startActivity(new Intent(this, AdminPayrollActivity.class)));
        binding.cardAdminAudit.setOnClickListener(
                v -> startActivity(new Intent(this, AdminAuditLogsActivity.class)));
        binding.cardAdminApprovals.setOnClickListener(
                v -> startActivity(new Intent(this, ApprovalListActivity.class)));
        binding.btnHubLivePresence.setOnClickListener(
                v -> startActivity(new Intent(this, ManagerLivePresenceActivity.class)));
    }

    private void loadDashboardParallel() {
        binding.btnRefreshAdminHub.setEnabled(false);
        binding.btnRefreshAdminHub.setText("Đang tải...");

        final String branchParam = selectedBranchId;
        final boolean fetchRevenue = AdminAccessPolicy.canManageRevenue(role);
        final LocalDate today = LocalDate.now(AdminUxFormatter.VN_ZONE);
        final String fromDate = today.minusDays(29).toString();
        final String toDate = today.toString();

        executor.execute(
                () -> {
                    try {
                        Future<Response<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>>> fBranches =
                                executor.submit(() -> adminApi.getBranches().execute());
                        Future<Response<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>>> fOrg =
                                executor.submit(() -> adminApi.getOrgMode().execute());
                        Future<Response<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>>> fUsers =
                                executor.submit(() -> adminApi.getUsers(branchParam).execute());
                        Future<Response<ApiEnvelope<MobileExtendedApi.LivePresenceSummaryDto>>> fLive =
                                executor.submit(() -> adminApi.getLivePresence(branchParam).execute());
                        Future<Response<ApiEnvelope<List<Slice3Api.HrRequestDto>>>> fApprovals =
                                executor.submit(
                                        () ->
                                                AdminAccessPolicy.canApproveRequests(role)
                                                        ? slice3Api.getPendingApprovals().execute()
                                                        : null);
                        Future<Response<ApiEnvelope<AdminPlatformApi.RevenueSummaryDto>>> fRevenue =
                                executor.submit(
                                        () ->
                                                fetchRevenue
                                                        ? adminApi.getRevenueSummary(fromDate, toDate, branchParam).execute()
                                                        : null);

                        List<AdminPlatformApi.AdminBranchDto> branchList = unwrap(fBranches.get());
                        AdminPlatformApi.OrganizationModeDto orgDto = unwrap(fOrg.get());
                        List<AdminPlatformApi.ManagedUserDto> userList = unwrap(fUsers.get());
                        MobileExtendedApi.LivePresenceSummaryDto liveDto = unwrap(fLive.get());
                        List<Slice3Api.HrRequestDto> pendingList =
                                fApprovals.get() != null ? unwrap(fApprovals.get()) : null;
                        AdminPlatformApi.RevenueSummaryDto revenueSummary =
                                fRevenue.get() != null ? unwrap(fRevenue.get()) : null;

                        runOnUiThread(
                                () -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    binding.btnRefreshAdminHub.setEnabled(true);
                                    binding.btnRefreshAdminHub.setText("Làm mới");

                                    if (orgDto != null && orgDto.orgType != null) {
                                        orgType = orgDto.orgType;
                                        sessionManager.saveOrgType(orgType);
                                        binding.tvAdminHubSubtitle.setText(
                                                (orgDto.organizationName != null
                                                                ? orgDto.organizationName
                                                                : sessionManager.getUserName())
                                                        + " • "
                                                        + AdminUxFormatter.formatOrgType(orgType));
                                    }

                                    if (branchList != null) {
                                        branches.clear();
                                        branches.addAll(branchList);
                                        if (!AdminAccessPolicy.canSwitchAllBranches(role)
                                                && selectedBranchId == null
                                                && !branches.isEmpty()) {
                                            selectedBranchId = branches.get(0).id;
                                        }
                                        renderBranchFilterStrip();
                                    }

                                    int inShift = liveDto != null ? liveDto.inShiftCount : 0;
                                    int warnings = liveDto != null ? liveDto.warningCount : 0;
                                    int empCount = userList != null ? userList.size() : 0;
                                    int pendingCount = pendingList != null ? pendingList.size() : 0;

                                    binding.tvKpiInShift.setText(String.valueOf(inShift));
                                    binding.tvKpiEmployees.setText(String.valueOf(empCount));
                                    binding.tvKpiBranchesCount.setText(branches.size() + " chi nhánh");
                                    binding.tvKpiPendingApprovals.setText(String.valueOf(pendingCount));
                                    binding.tvKpiWarnings.setText(String.valueOf(warnings));
                                    binding.tvKpiWarningHint.setText(
                                            warnings == 0
                                                    ? "An toàn tại chi nhánh"
                                                    : "Cần xác minh ngay");

                                    AdminPlatformApi.AdminBranchDto activeBranch = findBranch(selectedBranchId);
                                    binding.tvKpiScopeHint.setText(
                                            activeBranch != null
                                                    ? activeBranch.name
                                                    : "Toàn hệ thống");

                                    bindCafeFinanceSummary(revenueSummary);
                                    renderSelectedBranchDetail(activeBranch, userList, revenueSummary);
                                    updateCharts(activeBranch, Math.max(1, empCount));
                                });
                    } catch (Exception e) {
                        runOnUiThread(
                                () -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    binding.btnRefreshAdminHub.setEnabled(true);
                                    binding.btnRefreshAdminHub.setText("Làm mới");
                                    Toast.makeText(
                                                    AdminHubActivity.this,
                                                    "Không thể tải đầy đủ dữ liệu tổng quan.",
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                });
                    }
                });
    }

    private void bindCafeFinanceSummary(AdminPlatformApi.RevenueSummaryDto s) {
        if (s == null || !AdminAccessPolicy.canViewRevenue(role)) {
            return;
        }
        boolean canLabor = AdminAccessPolicy.canViewLaborCost(role);
        binding.sectionCafeFinance.setVisibility(View.VISIBLE);
        binding.containerHubLaborMetric.setVisibility(canLabor ? View.VISIBLE : View.GONE);
        binding.tvHubRevenueTotal.setText(AdminUxFormatter.formatVnd(s.totalRevenue));

        if (canLabor) {
            binding.tvHubRevenueSub.setText(
                    "Đã khóa: "
                            + AdminUxFormatter.formatVnd(s.lockedRevenue)
                            + " • Quỹ lương: "
                            + AdminUxFormatter.formatVnd(s.totalPayrollCost));

            if (s.laborCostPercent != null) {
                binding.tvHubLaborPercent.setText(s.laborCostPercent.toPlainString() + "%");
                int colorRes =
                        "HIGH".equalsIgnoreCase(s.laborCostStatus)
                                ? R.color.danger
                                : ("WARNING".equalsIgnoreCase(s.laborCostStatus)
                                        ? R.color.warning_dark
                                        : R.color.success_dark);
                binding.tvHubLaborPercent.setTextColor(ContextCompat.getColor(this, colorRes));
            } else {
                binding.tvHubLaborPercent.setText("—");
                binding.tvHubLaborPercent.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            }
        } else {
            binding.tvHubRevenueSub.setText(
                    "Đã khóa: "
                            + AdminUxFormatter.formatVnd(s.lockedRevenue)
                            + " • Đang mở: "
                            + AdminUxFormatter.formatVnd(s.openRevenue));
        }

        if (s.overdueAlerts != null && !s.overdueAlerts.isEmpty()) {
            binding.tvHubOverdueWarning.setVisibility(View.VISIBLE);
            binding.tvHubOverdueWarning.setText(
                    "Cảnh báo: Có " + s.overdueAlerts.size() + " ngày doanh thu quá hạn chưa chốt khóa.");
        } else {
            binding.tvHubOverdueWarning.setVisibility(View.GONE);
        }
    }

    private void renderSelectedBranchDetail(
            AdminPlatformApi.AdminBranchDto activeBranch,
            List<AdminPlatformApi.ManagedUserDto> users,
            AdminPlatformApi.RevenueSummaryDto revenueSummary) {
        if (activeBranch == null) {
            binding.sectionBranchDetail.setVisibility(View.GONE);
            return;
        }
        binding.sectionBranchDetail.setVisibility(View.VISIBLE);
        binding.tvBranchDetailTitle.setText("Chi tiết • " + activeBranch.name);

        int wifiCount = activeBranch.approvedBssids != null ? activeBranch.approvedBssids.size() : 0;
        String closing =
                activeBranch.closingTime != null && !activeBranch.closingTime.isEmpty()
                        ? " • Đóng cửa: " + activeBranch.closingTime
                        : "";
        StringBuilder meta = new StringBuilder();
        meta.append(AdminUxFormatter.formatBranchType(activeBranch.branchType))
                .append(" • Bán kính ")
                .append(activeBranch.geofenceRadiusMeters)
                .append("m • ")
                .append(wifiCount)
                .append(" Wi-Fi")
                .append(closing);
        if (activeBranch.address != null && !activeBranch.address.isEmpty()) {
            meta.append("\nĐịa chỉ: ").append(activeBranch.address);
        }
        if (revenueSummary != null && revenueSummary.branches != null) {
            for (AdminPlatformApi.BranchRevenueBreakdownDto br : revenueSummary.branches) {
                if (activeBranch.id.equals(br.branchId)) {
                    meta.append("\nDoanh thu 30 ngày: ")
                            .append(AdminUxFormatter.formatVnd(br.totalRevenue));
                    if (AdminAccessPolicy.canViewLaborCost(role)) {
                        meta.append(" • Labor Cost: ")
                                .append(
                                        br.laborCostPercent != null
                                                ? br.laborCostPercent.toPlainString() + "%"
                                                : "—");
                    }
                    break;
                }
            }
        }
        binding.tvBranchDetailMeta.setText(meta.toString());

        binding.containerBranchStaff.removeAllViews();
        if (users == null || users.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Chưa có nhân sự gắn với chi nhánh này.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setTextSize(12f);
            binding.containerBranchStaff.addView(empty);
            return;
        }

        TextView header = new TextView(this);
        header.setText("Nhân sự chi nhánh (" + users.size() + "):");
        header.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        header.setTextSize(12.5f);
        header.setTypeface(null, android.graphics.Typeface.BOLD);
        binding.containerBranchStaff.addView(header);

        for (AdminPlatformApi.ManagedUserDto u : users) {
            String display =
                    (u.displayNameWithTitle != null && !u.displayNameWithTitle.isEmpty())
                            ? u.displayNameWithTitle
                            : (u.fullName + " - " + AdminUxFormatter.formatRole(u.role));
            String rateText =
                    u.hourlyRate != null ? "  •  " + AdminUxFormatter.formatHourlyRate(u.hourlyRate) : "";
            TextView row = new TextView(this);
            row.setText("• " + display + rateText);
            row.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            row.setTextSize(12f);
            row.setPadding(0, 6, 0, 2);
            binding.containerBranchStaff.addView(row);
        }
    }

    private void renderBranchFilterStrip() {
        binding.branchFilterStrip.removeAllViews();
        if (AdminAccessPolicy.canSwitchAllBranches(role)) {
            binding.branchFilterStrip.addView(
                    createFilterChip("Toàn hệ thống", selectedBranchId == null, null));
        }
        for (AdminPlatformApi.AdminBranchDto b : branches) {
            boolean active = b.id != null && b.id.equals(selectedBranchId);
            binding.branchFilterStrip.addView(createFilterChip(b.name, active, b.id));
        }
    }

    private TextView createFilterChip(String label, boolean active, String branchId) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(12f);
        tv.setPadding(30, 14, 30, 14);
        tv.setBackgroundResource(active ? R.drawable.bg_pill_teal_solid : R.drawable.bg_pill_neutral);
        tv.setTextColor(ContextCompat.getColor(this, active ? R.color.white : R.color.text_body));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = 14;
        tv.setLayoutParams(lp);
        tv.setOnClickListener(
                v -> {
                    selectedBranchId = branchId;
                    renderBranchFilterStrip();
                    loadDashboardParallel();
                });
        return tv;
    }

    private void updateCharts(AdminPlatformApi.AdminBranchDto activeBranch, int scaleBase) {
        boolean officeScope =
                (activeBranch != null && "OFFICE".equalsIgnoreCase(activeBranch.branchType))
                        || (activeBranch == null && "OFFICE".equalsIgnoreCase(orgType));
        boolean cafeScope =
                (activeBranch != null && "CAFE".equalsIgnoreCase(activeBranch.branchType))
                        || (activeBranch == null && "CAFE".equalsIgnoreCase(orgType));

        float factor = Math.max(1f, scaleBase / 4f);
        binding.chartWeeklyTrend.setData(
                new String[] {"T2", "T3", "T4", "T5", "T6", "T7", "CN"},
                new float[] {
                    28 * factor, 32 * factor, 30 * factor, 36 * factor, 34 * factor, 38 * factor, 35 * factor
                },
                new float[] {
                    25 * factor, 29 * factor, 28 * factor, 32 * factor, 31 * factor, 34 * factor, 32 * factor
                });

        List<ShiftDonutChartView.Slice> slices;
        if (officeScope) {
            slices =
                    Arrays.asList(
                            new ShiftDonutChartView.Slice("Ca hành chính (64%)", 64, 0xFF16A34A),
                            new ShiftDonutChartView.Slice("Giờ linh hoạt (24%)", 24, 0xFF0D9488),
                            new ShiftDonutChartView.Slice("Tăng ca OT (12%)", 12, 0xFFD97706));
        } else if (cafeScope) {
            slices =
                    Arrays.asList(
                            new ShiftDonutChartView.Slice("Ca ngắn / gãy (52%)", 52, 0xFF0D9488),
                            new ShiftDonutChartView.Slice("Ca xoay / 8h (28%)", 28, 0xFF16A34A),
                            new ShiftDonutChartView.Slice("Ca đêm +30% (20%)", 20, 0xFF6366F1));
        } else {
            slices =
                    Arrays.asList(
                            new ShiftDonutChartView.Slice("Ca gãy Cafe (46%)", 46, 0xFF0D9488),
                            new ShiftDonutChartView.Slice("Ca hành chính (29%)", 29, 0xFF16A34A),
                            new ShiftDonutChartView.Slice("Ca đêm +30% (16%)", 16, 0xFF6366F1),
                            new ShiftDonutChartView.Slice("Tăng ca OT (9%)", 9, 0xFFD97706));
        }
        binding.chartShiftDonut.setSlices(
                slices, "100%", activeBranch != null ? "Chi nhánh" : "Toàn hệ thống");

        binding.containerDonutLegend.removeAllViews();
        for (ShiftDonutChartView.Slice s : slices) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rlp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = 10;
            row.setLayoutParams(rlp);

            View dot = new View(this);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(22, 22);
            dlp.rightMargin = 14;
            dot.setLayoutParams(dlp);
            dot.setBackgroundColor(s.color);
            row.addView(dot);

            TextView tv = new TextView(this);
            tv.setText(s.label);
            tv.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            tv.setTextSize(12f);
            row.addView(tv);

            binding.containerDonutLegend.addView(row);
        }
    }

    private AdminPlatformApi.AdminBranchDto findBranch(String id) {
        if (id == null) return null;
        for (AdminPlatformApi.AdminBranchDto b : branches) {
            if (id.equals(b.id)) return b;
        }
        return null;
    }

    private static <T> T unwrap(Response<ApiEnvelope<T>> res) {
        if (res != null && res.isSuccessful() && res.body() != null && res.body().success) {
            return res.body().data;
        }
        return null;
    }
}
