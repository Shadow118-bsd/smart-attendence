package com.smartattendance.mobile.features.profile;

import android.content.Intent;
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
import com.smartattendance.mobile.core.ui.BottomNavHelper;
import com.smartattendance.mobile.databinding.ActivityProfileBinding;
import com.smartattendance.mobile.features.attendance.AttendanceCorrectionActivity;
import com.smartattendance.mobile.features.attendance.FaceEnrollmentActivity;
import com.smartattendance.mobile.features.auth.LoginActivity;
import com.smartattendance.mobile.features.manager.BranchLocationSetupActivity;
import com.smartattendance.mobile.features.notifications.NotificationsActivity;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 14 / Profile & Notifications (Tab Hồ sơ).
 */
public class ProfileActivity extends AppCompatActivity {
    private ActivityProfileBinding binding;
    private SecureSessionManager sessionManager;
    private MobileExtendedApi extendedApi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityProfileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        extendedApi = ApiClient.createExtendedApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        BottomNavHelper.bind(this, binding.getRoot(), BottomNavHelper.TAB_PROFILE);

        bindLocalInfo();
        bindActions();
        loadRemoteProfileAndNotifications();
    }

    private void bindLocalInfo() {
        String name = sessionManager.getUserName();
        binding.tvProfileFullName.setText(name);
        binding.tvProfileInitials.setText(extractInitials(name));
        binding.tvProfileCodeEmail.setText(sessionManager.getUserCode() + " • " + sessionManager.getUserEmail());
        String roleText = sessionManager.isManagerOrOwner() ? "Quản lý" : "Nhân viên";
        binding.tvProfileRoleBadge.setText("• " + roleText);
        binding.btnOpenWorkplaceSetup.setVisibility(sessionManager.isManagerOrOwner() ? View.VISIBLE : View.GONE);
    }

    private void bindActions() {
        binding.cardProfileSummary.setOnClickListener(v ->
                startActivity(new Intent(this, PersonalProfileDetailActivity.class)));
        binding.btnOpenFaceEnroll.setOnClickListener(v ->
                startActivity(new Intent(this, FaceEnrollmentActivity.class)));
        binding.btnOpenSettings.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsSecurityActivity.class)));
        binding.btnOpenWorkplaceSetup.setOnClickListener(v ->
                startActivity(new Intent(this, BranchLocationSetupActivity.class)));
        binding.btnViewAllNotifications.setOnClickListener(v ->
                startActivity(new Intent(this, NotificationsActivity.class)));
        binding.btnLogout.setOnClickListener(v -> performLogout());
    }

    private void loadRemoteProfileAndNotifications() {
        extendedApi.getMe().enqueue(new Callback<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>> call,
                                   @NonNull Response<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    MobileExtendedApi.UserProfileDetailDto me = response.body().data;
                    runOnUiThread(() -> {
                        String displayTitle = (me.displayNameWithTitle != null && !me.displayNameWithTitle.isEmpty())
                                ? me.displayNameWithTitle
                                : me.fullName;
                        binding.tvProfileFullName.setText(displayTitle);
                        binding.tvProfileInitials.setText(extractInitials(me.fullName));
                        binding.tvProfileCodeEmail.setText(me.employeeCode + " • " + me.email);
                        binding.tvProfileRoleBadge.setText("• " + me.roleLabel + " • " + me.workplaceName);
                        String rateSuffix = me.hourlyRate != null
                                ? " • Mức lương: " + com.smartattendance.mobile.features.admin.AdminUxFormatter.formatHourlyRate(me.hourlyRate)
                                : "";
                        binding.tvProfileWorkplaceBanner.setText("Nơi làm việc: Đã liên kết " + me.linkedWifiCount
                                + " mạng Wi-Fi • Phạm vi " + me.geofenceRadiusMeters + "m" + rateSuffix);
                    });
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>> call, @NonNull Throwable t) {}
        });

        extendedApi.getNotifications().enqueue(new Callback<ApiEnvelope<List<MobileExtendedApi.NotificationDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.NotificationDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<MobileExtendedApi.NotificationDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    List<MobileExtendedApi.NotificationDto> list = response.body().data;
                    runOnUiThread(() -> renderRecentNotifications(list));
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.NotificationDto>>> call, @NonNull Throwable t) {}
        });
    }

    private void renderRecentNotifications(List<MobileExtendedApi.NotificationDto> list) {
        binding.containerRecentNotifs.removeAllViews();
        int limit = Math.min(list.size(), 2);
        for (int i = 0; i < limit; i++) {
            MobileExtendedApi.NotificationDto n = list.get(i);
            boolean isAlert = "VIOLATION_ALERT".equals(n.type);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(isAlert ? R.drawable.bg_banner_danger : R.drawable.bg_card_zinc);
            card.setPadding(32, 26, 32, 26);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 18;
            card.setLayoutParams(lp);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(n.title);
            tvTitle.setTextColor(ContextCompat.getColor(this, isAlert ? R.color.danger_dark : R.color.text_primary));
            tvTitle.setTextSize(14f);
            tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView tvBody = new TextView(this);
            tvBody.setText(n.timeLabel + " • " + n.body);
            tvBody.setTextColor(ContextCompat.getColor(this, isAlert ? R.color.danger : R.color.text_secondary));
            tvBody.setTextSize(12f);
            tvBody.setPadding(0, 6, 0, 0);

            card.addView(tvTitle);
            card.addView(tvBody);
            if (isAlert) {
                card.setOnClickListener(v -> startActivity(new Intent(this, AttendanceCorrectionActivity.class)));
            }
            binding.containerRecentNotifs.addView(card);
        }
    }

    private void performLogout() {
        extendedApi.logout().enqueue(new Callback<ApiEnvelope<Map<String, Object>>>() {
            @Override public void onResponse(@NonNull Call<ApiEnvelope<Map<String, Object>>> call, @NonNull Response<ApiEnvelope<Map<String, Object>>> response) {}
            @Override public void onFailure(@NonNull Call<ApiEnvelope<Map<String, Object>>> call, @NonNull Throwable t) {}
        });
        sessionManager.clearSession();
        Toast.makeText(this, "Đã đăng xuất tài khoản.", Toast.LENGTH_SHORT).show();
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
    }

    private static String extractInitials(String name) {
        if (name == null || name.trim().isEmpty()) return "NV";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.ROOT);
        return ("" + parts[parts.length - 2].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase(Locale.ROOT);
    }
}
