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

        boolean canRevenue = AdminAccessPolicy.canAccessRevenueForOrg(role, orgType);
        boolean canLabor = AdminAccessPolicy.canViewLaborCost(role);
        boolean isAccountantOnly = "ACCOUNTANT".equalsIgnoreCase(role);
        boolean isAdminIt = "ADMIN".equalsIgnoreCase(role);
        binding.sectionCafeFinance.setVisibility(canRevenue ? View.VISIBLE : View.GONE);
        binding.containerHubLaborMetric.setVisibility(canLabor ? View.VISIBLE : View.GONE);

        // Giao diện Dashboard Kế toán: gọn gàng, tập trung Doanh thu, Làm lương & Xem giờ công nhân sự
        binding.sectionHubAccountantWorkspace.setVisibility(isAccountantOnly ? View.VISIBLE : View.GONE);
        binding.sectionHubOpsDashboard.setVisibility(isAccountantOnly ? View.GONE : View.VISIBLE);

        if (!isAccountantOnly) {
            binding.cardAdminRevenue.setVisibility(canRevenue ? View.VISIBLE : View.GONE);
            if (canRevenue) {
                binding.tvCardRevenueTitle.setText(
                        canLabor ? "Chi tiết Doanh thu & Labor Cost" : "Doanh thu chi nhánh (Chỉ xem)");
                binding.tvCardRevenueSub.setText(
                        canLabor
                                ? "Biểu đồ ngày/tuần/quý, duyệt sửa & đối soát công"
                                : "Xem biểu đồ doanh thu chi nhánh phụ trách (không nhập)");
            }
            if ("MANAGER".equalsIgnoreCase(role)) {
                binding.tvCardPayrollTitle.setText("Giờ công & Hệ số lương NV");
                binding.tvCardPayrollSub.setText("Xem đơn giá, hệ số lương & kiểm tra công chi nhánh");
            }
            binding.cardAdminApprovals.setVisibility(
                    AdminAccessPolicy.canApproveRequests(role) ? View.VISIBLE : View.GONE);
            binding.cardAdminBranches.setVisibility(
                    AdminAccessPolicy.canViewBranches(role) ? View.VISIBLE : View.GONE);
            binding.cardAdminRoster.setVisibility(
                    AdminAccessPolicy.canManageRoster(role) ? View.VISIBLE : View.GONE);
            binding.cardAdminPayroll.setVisibility(
                    AdminAccessPolicy.canPreviewPayroll(role) ? View.VISIBLE : View.GONE);
            binding.cardAdminWorkHours.setVisibility(
                    AdminAccessPolicy.canViewWorkHours(role) ? View.VISIBLE : View.GONE);
            binding.btnHubLivePresence.setVisibility(
                    AdminAccessPolicy.canViewLivePresence(role) ? View.VISIBLE : View.GONE);

            binding.cardKpiInShift.setVisibility(View.VISIBLE);
            binding.cardKpiEmployees.setVisibility(View.VISIBLE);
            binding.cardKpiPending.setVisibility(View.VISIBLE);
            binding.cardKpiWarnings.setVisibility(View.VISIBLE);

            if (isAdminIt) {
                binding.tvKpiInShiftTitle.setText("Đang trong ca");
                binding.tvKpiEmployeesTitle.setText("Tài khoản hệ thống");
                binding.tvKpiPendingTitle.setText("Chi nhánh GPS / Wi-Fi");
                binding.tvKpiPendingHint.setText("Chạm cấu hình hạ tầng");
                binding.tvKpiWarningsTitle.setText("Cảnh báo rời vùng");
            } else {
                binding.tvKpiInShiftTitle.setText("Đang trong ca");
                binding.tvKpiEmployeesTitle.setText("Nhân sự hoạt động");
                binding.tvKpiPendingTitle.setText("Đơn chờ duyệt");
                binding.tvKpiPendingHint.setText("Nghỉ • OT • Đổi ca");
                binding.tvKpiWarningsTitle.setText("Cảnh báo rời vùng");
            }
        }
    }

    private void bindActions() {
        binding.btnBackAdminHub.setOnClickListener(v -> finish());
        binding.btnHubNotifications.setOnClickListener(
                v -> startActivity(new Intent(this, NotificationsActivity.class)));
        binding.btnRefreshAdminHub.setOnClickListener(v -> loadDashboardParallel());

        boolean isAccountant = "ACCOUNTANT".equalsIgnoreCase(role);
        boolean isAdminIt = "ADMIN".equalsIgnoreCase(role);

        binding.cardKpiInShift.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(
                                        this,
                                        isAccountant
                                                ? AdminPayrollActivity.class
                                                : ManagerLivePresenceActivity.class)));
        binding.cardKpiWarnings.setOnClickListener(
                v -> {
                    if (isAccountant) {
                        Class<?> target =
                                AdminAccessPolicy.canAccessRevenueForOrg(role, orgType)
                                        ? AdminRevenueActivity.class
                                        : AdminAuditLogsActivity.class;
                        startActivity(new Intent(this, target));
                    } else {
                        startActivity(new Intent(this, ManagerLivePresenceActivity.class));
                    }
                });
        binding.cardKpiEmployees.setOnClickListener(
                v -> startActivity(new Intent(this, AdminUsersActivity.class)));
        binding.cardKpiPending.setOnClickListener(
                v -> {
                    if (isAdminIt) {
                        startActivity(new Intent(this, AdminBranchesActivity.class));
                    } else if (AdminAccessPolicy.canApproveRequests(role)) {
                        startActivity(new Intent(this, ApprovalListActivity.class));
                    }
                });

        binding.sectionCafeFinance.setOnClickListener(
                v -> startActivity(new Intent(this, AdminRevenueActivity.class)));
        binding.cardAccPrimaryRevenue.setOnClickListener(
                v -> startActivity(new Intent(this, AdminRevenueActivity.class)));
        binding.cardAccPrimaryPayroll.setOnClickListener(
                v -> startActivity(new Intent(this, AdminPayrollActivity.class)));
        binding.cardAccWorkHours.setOnClickListener(
                v -> startActivity(new Intent(this, AdminWorkHoursActivity.class)));
        binding.cardAccUtilUsers.setOnClickListener(
                v -> startActivity(new Intent(this, AdminUsersActivity.class)));
        binding.cardAccUtilAudit.setOnClickListener(
                v -> startActivity(new Intent(this, AdminAuditLogsActivity.class)));
        binding.cardAccWeeklyRoster.setOnClickListener(
                v -> startActivity(new Intent(this, BranchWeeklyRosterActivity.class)));
        binding.cardAdminWorkHours.setOnClickListener(
                v -> startActivity(new Intent(this, AdminWorkHoursActivity.class)));
        binding.cardAdminRevenue.setOnClickListener(
                v -> startActivity(new Intent(this, AdminRevenueActivity.class)));

        binding.cardAdminBranches.setOnClickListener(
                v -> startActivity(new Intent(this, AdminBranchesActivity.class)));
        binding.cardAdminUsers.setOnClickListener(
                v -> startActivity(new Intent(this, AdminUsersActivity.class)));
        binding.cardAdminRoster.setOnClickListener(
                v -> {
                    Intent intent = new Intent(this, BranchWeeklyRosterActivity.class);
                    if (selectedBranchId != null) {
                        intent.putExtra(BranchWeeklyRosterActivity.EXTRA_BRANCH_ID, selectedBranchId);
                    }
                    startActivity(intent);
                });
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
        final boolean fetchLive = AdminAccessPolicy.canViewLivePresence(role);
        final boolean fetchRevenue = AdminAccessPolicy.canAccessRevenueForOrg(role, orgType);
        final boolean isAccountant = "ACCOUNTANT".equalsIgnoreCase(role);
        final boolean isAdminIt = "ADMIN".equalsIgnoreCase(role);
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
                                executor.submit(
                                        () ->
                                                fetchLive
                                                        ? adminApi.getLivePresence(branchParam).execute()
                                                        : null);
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
                        Future<Response<ApiEnvelope<List<AdminPlatformApi.PayrollRunHeaderDto>>>> fRuns =
                                executor.submit(
                                        () ->
                                                isAccountant
                                                        ? adminApi.getPayrollRuns().execute()
                                                        : null);
                        Future<Response<ApiEnvelope<List<AdminPlatformApi.ManualAdjustmentAuditDto>>>> fManuals =
                                executor.submit(
                                        () ->
                                                isAccountant
                                                        ? adminApi.getManualAdjustments(branchParam).execute()
                                                        : null);

                        List<AdminPlatformApi.AdminBranchDto> branchList = unwrap(fBranches.get());
                        AdminPlatformApi.OrganizationModeDto orgDto = unwrap(fOrg.get());
                        List<AdminPlatformApi.ManagedUserDto> userList = unwrap(fUsers.get());
                        MobileExtendedApi.LivePresenceSummaryDto liveDto =
                                fLive.get() != null ? unwrap(fLive.get()) : null;
                        List<Slice3Api.HrRequestDto> pendingList =
                                fApprovals.get() != null ? unwrap(fApprovals.get()) : null;
                        AdminPlatformApi.RevenueSummaryDto revenueSummary =
                                fRevenue.get() != null ? unwrap(fRevenue.get()) : null;
                        List<AdminPlatformApi.PayrollRunHeaderDto> payrollRuns =
                                fRuns.get() != null ? unwrap(fRuns.get()) : null;
                        List<AdminPlatformApi.ManualAdjustmentAuditDto> manualAdjustments =
                                fManuals.get() != null ? unwrap(fManuals.get()) : null;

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
                                        boolean canRevForOrg =
                                                AdminAccessPolicy.canAccessRevenueForOrg(role, orgType);
                                        binding.cardAdminRevenue.setVisibility(
                                                canRevForOrg ? View.VISIBLE : View.GONE);
                                        binding.sectionCafeFinance.setVisibility(
                                                canRevForOrg ? View.VISIBLE : View.GONE);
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
                                    int ftCount = 0;
                                    int ptCount = 0;
                                    if (userList != null) {
                                        for (AdminPlatformApi.ManagedUserDto u : userList) {
                                            if ("HOURLY_SHIFT".equalsIgnoreCase(u.employmentType)) {
                                                ptCount++;
                                            } else {
                                                ftCount++;
                                            }
                                        }
                                    }

                                    AdminPlatformApi.AdminBranchDto activeBranch = findBranch(selectedBranchId);
                                    if (isAccountant) {
                                        int totalRuns = payrollRuns != null ? payrollRuns.size() : 0;
                                        int lockedRuns = 0;
                                        int paidRuns = 0;
                                        if (payrollRuns != null) {
                                            for (AdminPlatformApi.PayrollRunHeaderDto r : payrollRuns) {
                                                if ("PAID".equalsIgnoreCase(r.status)) paidRuns++;
                                                else if ("LOCKED".equalsIgnoreCase(r.status)) lockedRuns++;
                                            }
                                        }
                                        int totalManual = manualAdjustments != null ? manualAdjustments.size() : 0;
                                        int unreviewedManual = 0;
                                        if (manualAdjustments != null) {
                                            for (AdminPlatformApi.ManualAdjustmentAuditDto m : manualAdjustments) {
                                                if (m.crossCheckStatus == null
                                                        || m.crossCheckStatus.isEmpty()
                                                        || "UNREVIEWED".equalsIgnoreCase(m.crossCheckStatus)) {
                                                    unreviewedManual++;
                                                }
                                            }
                                        }
                                        binding.tvKpiInShift.setText(String.valueOf(totalRuns));
                                        binding.tvKpiScopeHint.setText(
                                                lockedRuns + " khóa • " + paidRuns + " đã trả");
                                        binding.tvKpiEmployees.setText(String.valueOf(empCount));
                                        binding.tvKpiBranchesCount.setText(
                                                ftCount + " FT • " + ptCount + " PT");
                                        binding.tvKpiPendingApprovals.setText(String.valueOf(pendingCount));
                                        binding.tvKpiWarnings.setText(String.valueOf(unreviewedManual));
                                        binding.tvKpiWarningHint.setText(
                                                unreviewedManual == 0
                                                        ? "Đã đối soát (" + totalManual + " bản ghi)"
                                                        : "Chạm để đối soát ngay");
                                    } else if (isAdminIt) {
                                        binding.tvKpiInShift.setText(String.valueOf(inShift));
                                        binding.tvKpiScopeHint.setText(
                                                activeBranch != null ? activeBranch.name : "Toàn hệ thống");
                                        binding.tvKpiEmployees.setText(String.valueOf(empCount));
                                        binding.tvKpiBranchesCount.setText(branches.size() + " chi nhánh");
                                        binding.tvKpiPendingApprovals.setText(String.valueOf(branches.size()));
                                        binding.tvKpiWarnings.setText(String.valueOf(warnings));
                                        binding.tvKpiWarningHint.setText(
                                                warnings == 0
                                                        ? "Thiết bị & vùng GPS ổn định"
                                                        : "Cần kiểm tra thiết bị/GPS");
                                    } else {
                                        binding.tvKpiInShift.setText(String.valueOf(inShift));
                                        binding.tvKpiEmployees.setText(String.valueOf(empCount));
                                        binding.tvKpiBranchesCount.setText(
                                                "HR".equalsIgnoreCase(role)
                                                        ? (ftCount + " FT • " + ptCount + " PT")
                                                        : (branches.size() + " chi nhánh"));
                                        binding.tvKpiPendingApprovals.setText(String.valueOf(pendingCount));
                                        binding.tvKpiWarnings.setText(String.valueOf(warnings));
                                        binding.tvKpiWarningHint.setText(
                                                warnings == 0
                                                        ? "An toàn tại chi nhánh"
                                                        : "Cần xác minh ngay");
                                        binding.tvKpiScopeHint.setText(
                                                activeBranch != null
                                                        ? activeBranch.name
                                                        : "Toàn hệ thống");
                                    }

                                    bindCafeFinanceSummary(revenueSummary);
                                    renderSelectedBranchDetail(activeBranch, userList, revenueSummary);
                                    updateCharts(activeBranch, userList, revenueSummary);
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
        if (s == null || !AdminAccessPolicy.canAccessRevenueForOrg(role, orgType)) {
            binding.sectionCafeFinance.setVisibility(View.GONE);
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

    private void updateCharts(
            AdminPlatformApi.AdminBranchDto activeBranch,
            List<AdminPlatformApi.ManagedUserDto> users,
            AdminPlatformApi.RevenueSummaryDto revenueSummary) {
        // 1. Weekly trend chart từ dữ liệu thật (chuỗi dailySeries nếu có, nếu chưa có thì hiển thị 0 trung thực)
        if (revenueSummary != null
                && revenueSummary.dailySeries != null
                && !revenueSummary.dailySeries.isEmpty()) {
            List<AdminPlatformApi.DailySeriesPointDto> series = revenueSummary.dailySeries;
            int start = Math.max(0, series.size() - 7);
            int count = series.size() - start;
            String[] labels = new String[count];
            float[] totalVals = new float[count];
            float[] lockedVals = new float[count];
            for (int i = 0; i < count; i++) {
                AdminPlatformApi.DailySeriesPointDto pt = series.get(start + i);
                labels[i] =
                        pt.date != null && pt.date.length() >= 10
                                ? pt.date.substring(8, 10) + "/" + pt.date.substring(5, 7)
                                : "N" + (i + 1);
                totalVals[i] = pt.totalRevenue != null ? pt.totalRevenue.floatValue() / 1_000_000f : 0f;
                lockedVals[i] = pt.lockedRevenue != null ? pt.lockedRevenue.floatValue() / 1_000_000f : 0f;
            }
            binding.chartWeeklyTrend.setData(labels, totalVals, lockedVals);
        } else {
            binding.chartWeeklyTrend.setData(
                    new String[] {"T2", "T3", "T4", "T5", "T6", "T7", "CN"},
                    new float[] {0f, 0f, 0f, 0f, 0f, 0f, 0f},
                    new float[] {0f, 0f, 0f, 0f, 0f, 0f, 0f});
        }

        // 2. Donut chart tính từ cơ cấu nhân sự thật trong DB (Full-time vs Part-time / Tạm khóa)
        int monthlyCount = 0;
        int hourlyCount = 0;
        int inactiveCount = 0;
        if (users != null) {
            for (AdminPlatformApi.ManagedUserDto u : users) {
                if (!u.active) {
                    inactiveCount++;
                } else if ("HOURLY_SHIFT".equalsIgnoreCase(u.employmentType)) {
                    hourlyCount++;
                } else {
                    monthlyCount++;
                }
            }
        }
        int totalUsers = monthlyCount + hourlyCount + inactiveCount;
        List<ShiftDonutChartView.Slice> slices = new ArrayList<>();
        if (totalUsers == 0) {
            slices.add(new ShiftDonutChartView.Slice("Chưa có dữ liệu nhân sự", 1, 0xFFCBD5E1));
        } else {
            if (monthlyCount > 0) {
                int pct = Math.round(monthlyCount * 100f / totalUsers);
                slices.add(
                        new ShiftDonutChartView.Slice(
                                "Lương tháng Full-time: " + monthlyCount + " (" + pct + "%)",
                                monthlyCount,
                                0xFF16A34A));
            }
            if (hourlyCount > 0) {
                int pct = Math.round(hourlyCount * 100f / totalUsers);
                slices.add(
                        new ShiftDonutChartView.Slice(
                                "Lương giờ / ca Part-time: " + hourlyCount + " (" + pct + "%)",
                                hourlyCount,
                                0xFF0D9488));
            }
            if (inactiveCount > 0) {
                int pct = Math.round(inactiveCount * 100f / totalUsers);
                slices.add(
                        new ShiftDonutChartView.Slice(
                                "Tạm khóa: " + inactiveCount + " (" + pct + "%)",
                                inactiveCount,
                                0xFFD97706));
            }
        }
        binding.chartShiftDonut.setSlices(
                slices,
                totalUsers + " NV",
                activeBranch != null ? activeBranch.name : "Toàn hệ thống");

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
