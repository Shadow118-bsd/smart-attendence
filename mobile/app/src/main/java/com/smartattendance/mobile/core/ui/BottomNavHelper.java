package com.smartattendance.mobile.core.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.features.directory.InternalDirectoryActivity;
import com.smartattendance.mobile.features.profile.ProfileActivity;
import com.smartattendance.mobile.features.shifts.HomeActivity;

/**
 * Điều hướng 3 tab đáy dùng chung (Trang chủ | Danh bạ | Hồ sơ) khớp Figma 02, 13, 14.
 */
public final class BottomNavHelper {
    public static final int TAB_HOME = 0;
    public static final int TAB_DIRECTORY = 1;
    public static final int TAB_PROFILE = 2;

    private BottomNavHelper() {}

    public static void bind(Activity activity, View root, int activeTab) {
        TextView tabHome = root.findViewById(R.id.navTabHome);
        TextView tabDir = root.findViewById(R.id.navTabDirectory);
        TextView tabProfile = root.findViewById(R.id.navTabProfile);
        if (tabHome == null || tabDir == null || tabProfile == null) return;

        int activeColor = ContextCompat.getColor(activity, R.color.primary);
        int inactiveColor = ContextCompat.getColor(activity, R.color.text_secondary);

        tabHome.setTextColor(activeTab == TAB_HOME ? activeColor : inactiveColor);
        tabDir.setTextColor(activeTab == TAB_DIRECTORY ? activeColor : inactiveColor);
        tabProfile.setTextColor(activeTab == TAB_PROFILE ? activeColor : inactiveColor);

        tabHome.setOnClickListener(v -> {
            if (activeTab != TAB_HOME) {
                com.smartattendance.mobile.core.security.SecureSessionManager sm =
                        new com.smartattendance.mobile.core.security.SecureSessionManager(activity);
                boolean executiveOnly =
                        com.smartattendance.mobile.features.admin.AdminAccessPolicy
                                .isExecutiveDashboardOnly(sm.getUserRole());
                Class<?> homeTarget =
                        executiveOnly
                                ? com.smartattendance.mobile.features.admin.AdminHubActivity.class
                                : HomeActivity.class;
                Intent i = new Intent(activity, homeTarget);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                activity.startActivity(i);
                activity.overridePendingTransition(0, 0);
            }
        });
        tabDir.setOnClickListener(v -> {
            if (activeTab != TAB_DIRECTORY) {
                Intent i = new Intent(activity, InternalDirectoryActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                activity.startActivity(i);
                activity.overridePendingTransition(0, 0);
            }
        });
        tabProfile.setOnClickListener(v -> {
            if (activeTab != TAB_PROFILE) {
                Intent i = new Intent(activity, ProfileActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                activity.startActivity(i);
                activity.overridePendingTransition(0, 0);
            }
        });
    }
}
