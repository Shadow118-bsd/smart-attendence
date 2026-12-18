package com.smartattendance.mobile.features.shifts;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import com.smartattendance.mobile.core.monitoring.AttendanceMonitoringService;
import com.smartattendance.mobile.core.monitoring.ShiftReminder;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.local.WorkShiftEntity;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.core.ui.BottomNavHelper;
import com.smartattendance.mobile.databinding.ActivityHomeBinding;
import com.smartattendance.mobile.features.admin.AdminAccessPolicy;
import com.smartattendance.mobile.features.attendance.AttendanceCorrectionActivity;
import com.smartattendance.mobile.features.attendance.AttendanceRepository;
import com.smartattendance.mobile.features.attendance.BreakTempOutActivity;
import com.smartattendance.mobile.features.attendance.CheckInWindow;
import com.smartattendance.mobile.features.attendance.FaceVerificationActivity;
import com.smartattendance.mobile.features.attendance.InOutHistoryActivity;
import com.smartattendance.mobile.features.manager.ApprovalListActivity;
import com.smartattendance.mobile.features.manager.BranchLocationSetupActivity;
import com.smartattendance.mobile.features.manager.ManagerLivePresenceActivity;
import com.smartattendance.mobile.features.notifications.NotificationsActivity;
import com.smartattendance.mobile.features.payroll.MonthlyTimesheetActivity;
import com.smartattendance.mobile.features.requests.RequestMenuActivity;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Màn hình 02 / Home Dashboard (Shift-Based) — khớp Figma 02 + REQ-UX-COPY. */
public class HomeActivity extends AppCompatActivity {
    private ActivityHomeBinding binding;
    private SecureSessionManager sessionManager;
    private AttendanceRepository attendanceRepository;
    private WorkShiftEntity selectedShift;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionManager = new SecureSessionManager(this);
        if (com.smartattendance.mobile.features.admin.AdminAccessPolicy.isExecutiveDashboardOnly(
                sessionManager.getUserRole())) {
            startActivity(
                    new Intent(
                            this,
                            com.smartattendance.mobile.features.admin.AdminHubActivity.class));
            finish();
            return;
        }
        binding = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        attendanceRepository =
                new AttendanceRepository(
                        this,
                        ApiClient.createSlice2Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL),
                        sessionManager);

        BottomNavHelper.bind(this, binding.getRoot(), BottomNavHelper.TAB_HOME);
        bindUserHeaderAndRbac();
        bindActions();
        // SyncWorker updates local session state before publishing the final Room receipt.
        attendanceRepository.observeQueueChanges().observe(this, ignored -> updateAttendanceCtaState());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding == null) return;
        com.smartattendance.mobile.core.sync.SyncWorker.enqueueNow(this);
        updateAttendanceCtaState();
        refreshAssignedBranches();
        refreshShifts();
        restoreOpenSession();
        binding.tvPresenceNotice.post(showPresence);
        // Let the authenticated server clock win before falling back to an offline session.
        if (isCurrentlyCheckedIn()) binding.tvPresenceNotice.postDelayed(resumeCached, 5000);
    }

    private final Runnable resumeCached = () -> {
        if (isCurrentlyCheckedIn()) resumeMonitoring();
    };

    private void resumeMonitoring() {
        binding.tvPresenceNotice.removeCallbacks(resumeCached);
        if (!getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return;
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED &&
                !getPreferences(MODE_PRIVATE).getBoolean("asked_notifications", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked_notifications", true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 204);
        }
        AttendanceMonitoringService.startIfEnabled(this, sessionManager.isHeartbeatEnabled());
    }

    private final Runnable showPresence = new Runnable() {
        @Override public void run() {
            if (binding == null || isFinishing() || isDestroyed()) return;
            String text = null;
            if (isCurrentlyCheckedIn()) {
                String state = sessionManager.getActiveSessionStatus();
                var active = sessionManager.shiftDetails();
                long now = Instant.now().getEpochSecond();
                boolean fixed = active != null && active.timing != null &&
                        "FIXED_WINDOW".equals(active.breakPolicy) && !"TEMPORARILY_AWAY".equals(state);
                if (fixed && active.timing.fixedAt(now)) state = "ON_BREAK";
                else if (fixed && "ON_BREAK".equals(state)) state = "PRESENT";
                boolean outside = "OUT_OF_BOUNDS".equals(state);
                if (!binding.tvShiftStatusPill.getText().toString().equals(getString(R.string.ci_pending))) {
                    binding.tvShiftStatusPill.setText(activeShiftLabel(state));
                    binding.tvShiftStatusPill.setBackgroundResource(outside ? R.drawable.bg_banner_danger : R.drawable.bg_pill_success);
                    binding.tvShiftStatusPill.setTextColor(getColor(outside ? R.color.danger_dark : R.color.success_dark));
                }
                if (active != null && active.timing != null) text = active.timing.reminder(active.breakPolicy, state, now);
                if (text == null && !"ON_BREAK".equals(state) && !"TEMPORARILY_AWAY".equals(state))
                    text = sessionManager.presenceNotice();
                if (text == null && outside) text = "Bạn đang ngoài phạm vi làm việc. Vui lòng quay lại chi nhánh.";
                if (text == null && !getSystemService(android.app.NotificationManager.class).areNotificationsEnabled())
                    text = "Thông báo đang tắt. Bật thông báo trong cài đặt để nhận nhắc nhở trong ca.";
            }
            binding.tvPresenceNotice.setText(text);
            binding.tvPresenceNotice.setVisibility(text == null ? View.GONE : View.VISIBLE);
            binding.tvPresenceNotice.postDelayed(this, 2000);
        }
    };

    @Override protected void onPause() {
        if (binding != null) {
            binding.tvPresenceNotice.removeCallbacks(showPresence);
            binding.tvPresenceNotice.removeCallbacks(resumeCached);
        }
        super.onPause();
    }

    private void refreshAssignedBranches() {
        String owner = sessionManager.queueOwner();
        if (owner == null) return;
        ApiClient.createSlice1Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL)
                .getAssignedBranches()
                .enqueue(
                        new retrofit2.Callback<
                                com.smartattendance.mobile.core.network.ApiEnvelope<
                                        List<Slice1Api.BranchDto>>>() {
                            @Override
                            public void onResponse(
                                    retrofit2.Call<
                                                    com.smartattendance.mobile.core.network
                                                                    .ApiEnvelope<
                                                            List<Slice1Api.BranchDto>>>
                                            call,
                                    retrofit2.Response<
                                                    com.smartattendance.mobile.core.network
                                                                    .ApiEnvelope<
                                                            List<Slice1Api.BranchDto>>>
                                            res) {
                                if (isFinishing()
                                        || isDestroyed()
                                        || !owner.equals(sessionManager.queueOwner())) return;
                                if (res.isSuccessful()
                                        && res.body() != null
                                        && res.body().success
                                        && res.body().data != null) {
                                    sessionManager.saveAssignedBranches(res.body().data);
                                }
                            }

                            @Override
                            public void onFailure(
                                    retrofit2.Call<
                                                    com.smartattendance.mobile.core.network
                                                                    .ApiEnvelope<
                                                            List<Slice1Api.BranchDto>>>
                                            call,
                                    Throwable t) {
                                // Offline: giữ nguyên cache GPS/Wi-Fi hiện có.
                            }
                        });
    }

    private void restoreOpenSession() {
        // FR-004. Restore timing and monitoring even if the local session survived process death.
        String previousClient = sessionManager.getActiveClientSessionId();
        String previousSession = sessionManager.getActiveSessionId();
        String previousStatus = sessionManager.getActiveSessionStatus();
        String owner = sessionManager.queueOwner();
        if (owner == null) return;
        ApiClient.createSlice2Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL)
                .activeSession()
                .enqueue(
                        new retrofit2.Callback<
                                com.smartattendance.mobile.core.network.ApiEnvelope<
                                        com.smartattendance.mobile.core.network.Slice2Api
                                                .ActiveSession>>() {
                            public void onResponse(
                                    retrofit2.Call<
                                                    com.smartattendance.mobile.core.network
                                                                    .ApiEnvelope<
                                                            com.smartattendance.mobile.core.network
                                                                    .Slice2Api.ActiveSession>>
                                            call,
                                    retrofit2.Response<
                                                    com.smartattendance.mobile.core.network
                                                                    .ApiEnvelope<
                                                            com.smartattendance.mobile.core.network
                                                                    .Slice2Api.ActiveSession>>
                                            res) {
                                if (isFinishing()
                                        || isDestroyed()
                                        || !owner.equals(sessionManager.queueOwner())
                                        || !java.util.Objects.equals(previousClient, sessionManager.getActiveClientSessionId())
                                        || !java.util.Objects.equals(previousSession, sessionManager.getActiveSessionId())
                                        || !java.util.Objects.equals(previousStatus, sessionManager.getActiveSessionStatus())
                                        || !res.isSuccessful()
                                        || res.body() == null || !res.body().success) return;
                                var active = res.body().data;
                                if (active != null && active.sessionId != null) {
                                    if (previousClient != null && !previousClient.equals(active.clientSessionId)) return;
                                    if (previousSession != null && !previousSession.equals(active.sessionId)) return;
                                    sessionManager.saveActiveShiftSession(
                                            active.sessionId,
                                            active.clientSessionId,
                                            active.branchId,
                                            active.heartbeatEnabled,
                                            active.checkInAt);
                                    if (!"OUT_OF_BOUNDS".equals(active.status)
                                            && "OUT_OF_BOUNDS".equals(previousStatus)) sessionManager.reportPresence(null);
                                    sessionManager.updateActiveSessionStatus(active.status);
                                    ShiftReminder.accept(getApplicationContext(), sessionManager, active);
                                    resumeMonitoring();
                                    updateAttendanceCtaState();
                                }
                            }

                            public void onFailure(
                                    retrofit2.Call<
                                                    com.smartattendance.mobile.core.network
                                                                    .ApiEnvelope<
                                                            com.smartattendance.mobile.core.network
                                                                    .Slice2Api.ActiveSession>>
                                            call,
                                    Throwable t) {}
                        });
    }

    private void bindUserHeaderAndRbac() {
        String name = sessionManager.getUserName();
        String code = sessionManager.getUserCode();
        Slice1Api.BranchDto branch = sessionManager.resolveBranch(null);
        String workplace =
                branch != null && branch.name != null ? branch.name : "Quán Cafe / Văn phòng";

        binding.tvGreeting.setText("Xin chào, " + name);
        binding.tvSubGreeting.setText(code + " • " + workplace);

        boolean isManager = sessionManager.isManagerOrOwner();
        boolean hasAdminHub = sessionManager.canAccessAdminHub();
        String upperRole =
                sessionManager.getUserRole() == null
                        ? "EMPLOYEE"
                        : sessionManager.getUserRole().trim().toUpperCase(Locale.ROOT);
        boolean isOrgOwnerOrAdmin = "OWNER".equals(upperRole) || "ADMIN".equals(upperRole);
        boolean isAccountant = "ACCOUNTANT".equals(upperRole);
        boolean isHourly =
                SecureSessionManager.isHourlyShiftWorker(sessionManager.getEmploymentType());
        if (isHourly) {
            binding.tvPayrollTileSub.setText("Lương giờ theo ca (Part-time)");
        } else {
            binding.tvPayrollTileSub.setText("Lương tháng cố định (Full-time)");
        }

        // Kế toán thấy ngay chức năng cốt lõi ở màn Trang chủ (ẩn Doanh thu khi tổ chức là OFFICE thuần)
        binding.sectionAccountantQuick.setVisibility(isAccountant ? View.VISIBLE : View.GONE);
        if (isAccountant) {
            boolean showRevenueShortcut =
                    AdminAccessPolicy.canAccessRevenueForOrg(upperRole, sessionManager.getOrgType());
            binding.cardHomeAccountantRevenue.setVisibility(
                    showRevenueShortcut ? View.VISIBLE : View.GONE);
        }
        binding.btnOpenAdminHub.setVisibility(hasAdminHub ? View.VISIBLE : View.GONE);
        if (isAccountant) {
            binding.btnOpenAdminHub.setText("Xem tổng quan Kế toán & Nhân sự →");
        }
        // Tránh trùng lặp hoàn toàn với Dashboard Quản trị:
        // - OWNER/ADMIN: ẩn khối Tiện ích cá nhân (Phê duyệt, Đơn từ, Công & Lương) vì mọi thao tác nằm trong Dashboard.
        // - MANAGER/HR/ACCOUNTANT: giữ 4 ô hoàn toàn là tiện ích CÁ NHÂN (ô 4 là Giải trình công cá nhân, KHÔNG lặp Phê duyệt).
        binding.sectionPersonalUtilities.setVisibility(isOrgOwnerOrAdmin ? View.GONE : View.VISIBLE);
        binding.sectionManagerQuick.setVisibility((isManager && !hasAdminHub) ? View.VISIBLE : View.GONE);

        if (hasAdminHub) {
            binding.tvPersonalUtilitiesHeader.setText("Tiện ích cá nhân của tôi");
            binding.tvFourthTileTitle.setText("Giải trình công");
            binding.tvFourthTileSub.setText("Bổ sung & minh chứng cá nhân");
        } else if (isManager) {
            binding.tvFourthTileTitle.setText("Phê duyệt");
            binding.tvFourthTileSub.setText("Đơn từ & giải trình");
        } else {
            binding.tvFourthTileTitle.setText("Giải trình công");
            binding.tvFourthTileSub.setText("Bổ sung & minh chứng");
        }
    }

    private void bindActions() {
        binding.btnNotifications.setOnClickListener(
                v -> startActivity(new Intent(this, NotificationsActivity.class)));

        binding.btnViewWeeklySchedule.setOnClickListener(
                v -> startActivity(new Intent(this, WeeklyShiftScheduleActivity.class)));

        binding.btnMainAttendanceAction.setOnClickListener(
                v -> {
                    if (isCurrentlyCheckedIn()) {
                        performCheckOut();
                    } else {
                        String rejection = CheckInWindow.rejection(this, selectedShift, Instant.now());
                        if (rejection != null) {
                            new androidx.appcompat.app.AlertDialog.Builder(this)
                                    .setMessage(rejection)
                                    .setPositiveButton(android.R.string.ok, null).show();
                            return;
                        }
                        startActivity(FaceVerificationActivity.checkInIntent(this, selectedShift));
                    }
                });

        // Implements: FR-004, BR-004
        binding.btnQuickBreakTempOut.setOnClickListener(
                v -> startActivity(new Intent(this, BreakTempOutActivity.class)));

        binding.cardHistory.setOnClickListener(
                v -> startActivity(new Intent(this, InOutHistoryActivity.class)));
        binding.cardRequests.setOnClickListener(
                v -> startActivity(new Intent(this, RequestMenuActivity.class)));
        binding.cardPayslip.setOnClickListener(
                v -> startActivity(new Intent(this, MonthlyTimesheetActivity.class)));
        binding.cardApprovalsOrAppeal.setOnClickListener(
                v -> {
                    if (sessionManager.isManagerOrOwner() && !sessionManager.canAccessAdminHub()) {
                        startActivity(new Intent(this, ApprovalListActivity.class));
                    } else {
                        startActivity(new Intent(this, AttendanceCorrectionActivity.class));
                    }
                });

        binding.cardHomeAccountantRevenue.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(
                                        this,
                                        com.smartattendance.mobile.features.admin.AdminRevenueActivity
                                                .class)));
        binding.cardHomeAccountantPayroll.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(
                                        this,
                                        com.smartattendance.mobile.features.admin.AdminPayrollActivity
                                                .class)));

        binding.btnOpenAdminHub.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(
                                        this,
                                        com.smartattendance.mobile.features.admin.AdminHubActivity
                                                .class)));
        binding.btnLivePresence.setOnClickListener(
                v -> startActivity(new Intent(this, ManagerLivePresenceActivity.class)));
        binding.btnPinBranch.setOnClickListener(
                v -> startActivity(new Intent(this, BranchLocationSetupActivity.class)));
    }

    private boolean isCurrentlyCheckedIn() {
        String s1 = sessionManager.getActiveSessionId();
        String s2 = sessionManager.getActiveClientSessionId();
        return (s1 != null && !s1.isEmpty()) || (s2 != null && !s2.isEmpty());
    }

    // FR-004, BR-004: show the current session state, not the selected roster entry.
    static String activeShiftLabel(String status) {
        if ("OUT_OF_BOUNDS".equals(status)) return "• Ngoài phạm vi";
        if ("ON_BREAK".equals(status)) return "• Đang giải lao";
        if ("TEMPORARILY_AWAY".equals(status)) return "• Đang ra ngoài tạm";
        return "• Đang trong ca";
    }

    private int checkoutRequest;

    private void updateAttendanceCtaState() {
        int token = ++checkoutRequest;
        binding.btnMainAttendanceAction.setEnabled(true);
        if (isCurrentlyCheckedIn()) {
            binding.tvShiftStatusPill.setText(activeShiftLabel(sessionManager.getActiveSessionStatus()));
            binding.tvShiftStatusPill.setBackgroundResource(R.drawable.bg_pill_success);
            binding.tvShiftStatusPill.setTextColor(
                    ContextCompat.getColor(this, R.color.success_dark));
            Instant captured = CheckInWindow.parse(sessionManager.getActiveCheckInAt());
            binding.tvCheckInTime.setText(captured == null ? "--:--"
                    : DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
                            .withZone(ZoneId.systemDefault()).format(captured));
            binding.btnMainAttendanceAction.setText("Ra ca làm việc (Check-out)");
            attendanceRepository.checkCheckout(state -> {
                if (token != checkoutRequest || isFinishing() || isDestroyed()) return;
                if (state == AttendanceRepository.CheckoutState.WAITING) {
                    binding.tvShiftStatusPill.setText(R.string.ci_pending);
                    binding.btnMainAttendanceAction.setText(R.string.co_waiting_button);
                    binding.btnMainAttendanceAction.setEnabled(false);
                }
            });
            binding.btnMainAttendanceAction.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.warning)));
        } else {
            binding.tvCheckInTime.setText("--:--");
            binding.tvShiftStatusPill.setText("• Sẵn sàng vào ca");
            binding.tvShiftStatusPill.setBackgroundResource(R.drawable.bg_pill_teal);
            binding.tvShiftStatusPill.setTextColor(ContextCompat.getColor(this, R.color.primary));
            binding.btnMainAttendanceAction.setText("Vào ca làm việc (Check-in)");
            binding.btnMainAttendanceAction.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.primary)));
        }
    }

    private int rosterRequest;

    private void refreshShifts() {
        int token = ++rosterRequest;
        String owner = sessionManager.queueOwner();
        attendanceRepository.syncUpcomingShifts(shifts -> runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed() && token == rosterRequest
                    && owner != null && owner.equals(sessionManager.queueOwner()))
                renderShiftPills(shifts);
        }));
    }

    private void renderShiftPills(List<WorkShiftEntity> shifts) {
        binding.shiftSelectorStrip.removeAllViews();
        if (shifts == null || shifts.isEmpty()) {
            selectedShift = null;
            binding.tvActiveShiftTitle.setText("CHƯA CÓ CA PHÂN CÔNG HÔM NAY");
            return;
        }
        String selectedId = selectedShift == null ? null : selectedShift.shiftId;
        selectedShift = shifts.get(0);
        for (WorkShiftEntity shift : shifts) {
            if (shift.shiftId.equals(selectedId)) selectedShift = shift;
        }
        for (WorkShiftEntity shift : shifts) {
            boolean active = selectedShift != null && shift.shiftId.equals(selectedShift.shiftId);
            TextView pill = new TextView(this);
            pill.setText("• " + shift.title);
            pill.setTextSize(12f);
            pill.setPadding(30, 16, 30, 16);
            pill.setBackgroundResource(
                    active ? R.drawable.bg_pill_teal_solid : R.drawable.bg_pill_neutral);
            pill.setTextColor(
                    ContextCompat.getColor(this, active ? R.color.white : R.color.text_body));
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = 16;
            pill.setLayoutParams(lp);
            pill.setOnClickListener(
                    v -> {
                        selectedShift = shift;
                        binding.tvActiveShiftTitle.setText(shift.title.toUpperCase(Locale.ROOT));
                        renderShiftPills(shifts);
                    });
            binding.shiftSelectorStrip.addView(pill);
        }
        binding.tvActiveShiftTitle.setText(selectedShift.title.toUpperCase(Locale.ROOT));
    }

    private void performCheckOut() {
        Intent verify = new Intent(this, FaceVerificationActivity.class);
        verify.putExtra(FaceVerificationActivity.EXTRA_MODE, FaceVerificationActivity.MODE_CHECK_OUT);
        startActivity(verify);
    }
}
