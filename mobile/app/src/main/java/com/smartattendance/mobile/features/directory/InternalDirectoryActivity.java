package com.smartattendance.mobile.features.directory;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageButton;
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
import com.smartattendance.mobile.databinding.ActivityInternalDirectoryBinding;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 13 / Internal Directory (Danh bạ nội bộ — Tab Danh bạ).
 */
public class InternalDirectoryActivity extends AppCompatActivity {
    private ActivityInternalDirectoryBinding binding;
    private final List<MobileExtendedApi.DirectoryEmployeeDto> allEmployees = new ArrayList<>();
    private String selectedDept = "ALL";
    private String searchQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityInternalDirectoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        BottomNavHelper.bind(this, binding.getRoot(), BottomNavHelper.TAB_DIRECTORY);

        binding.chipDirAll.setOnClickListener(v -> selectDept("ALL"));
        binding.chipDirTech.setOnClickListener(v -> selectDept("Kỹ thuật"));
        binding.chipDirCafe.setOnClickListener(v -> selectDept("Pha chế Cafe"));

        binding.edtSearchDirectory.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                renderList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        loadDirectory();
    }

    private void selectDept(String dept) {
        selectedDept = dept;
        styleChip(binding.chipDirAll, "ALL".equals(dept));
        styleChip(binding.chipDirTech, "Kỹ thuật".equals(dept));
        styleChip(binding.chipDirCafe, "Pha chế Cafe".equals(dept));
        renderList();
    }

    private void styleChip(TextView chip, boolean active) {
        chip.setBackgroundResource(active ? R.drawable.bg_pill_dark_solid : R.drawable.bg_pill_neutral);
        chip.setTextColor(ContextCompat.getColor(this, active ? R.color.white : R.color.text_body));
    }

    private void loadDirectory() {
        SecureSessionManager sm = new SecureSessionManager(this);
        MobileExtendedApi api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);
        api.getDirectory().enqueue(new Callback<ApiEnvelope<List<MobileExtendedApi.DirectoryEmployeeDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.DirectoryEmployeeDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<MobileExtendedApi.DirectoryEmployeeDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    allEmployees.clear();
                    allEmployees.addAll(response.body().data);
                    runOnUiThread(() -> {
                        binding.chipDirAll.setText("Tất cả (" + allEmployees.size() + ")");
                        renderList();
                    });
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.DirectoryEmployeeDto>>> call, @NonNull Throwable t) {
                runOnUiThread(() -> Toast.makeText(InternalDirectoryActivity.this, "Không tải được danh bạ nội bộ.", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void renderList() {
        binding.containerDirectoryList.removeAllViews();
        for (MobileExtendedApi.DirectoryEmployeeDto emp : allEmployees) {
            if (!"ALL".equals(selectedDept) && (emp.department == null || !emp.department.equalsIgnoreCase(selectedDept))) {
                continue;
            }
            if (!searchQuery.isEmpty()) {
                String hay = (emp.fullName + " " + emp.employeeCode + " " + emp.department + " " + emp.roleTitle).toLowerCase(Locale.ROOT);
                if (!hay.contains(searchQuery)) continue;
            }
            binding.containerDirectoryList.addView(buildEmployeeCard(emp));
        }
    }

    private View buildEmployeeCard(MobileExtendedApi.DirectoryEmployeeDto emp) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(32, 28, 28, 28);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 22;
        card.setLayoutParams(lp);

        TextView avatar = new TextView(this);
        avatar.setText(emp.initials != null ? emp.initials : "NV");
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackgroundResource(R.drawable.bg_avatar_teal_soft);
        avatar.setTextColor(ContextCompat.getColor(this, R.color.primary));
        avatar.setTextSize(14f);
        avatar.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(110, 110);
        avLp.rightMargin = 28;
        avatar.setLayoutParams(avLp);
        card.addView(avatar);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(this);
        tvName.setText(emp.fullName);
        tvName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvName.setTextSize(14f);
        tvName.setTypeface(null, android.graphics.Typeface.BOLD);
        info.addView(tvName);

        TextView tvMeta = new TextView(this);
        tvMeta.setText(emp.roleTitle + " • " + emp.workplace);
        tvMeta.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvMeta.setTextSize(12f);
        info.addView(tvMeta);

        TextView pill = new TextView(this);
        pill.setText("• " + emp.presenceLabel);
        pill.setTextSize(11f);
        pill.setTypeface(null, android.graphics.Typeface.BOLD);
        pill.setPadding(22, 6, 22, 6);
        if ("TEMP_OUT".equals(emp.presenceStatus)) {
            pill.setBackgroundResource(R.drawable.bg_pill_warning);
            pill.setTextColor(ContextCompat.getColor(this, R.color.warning_dark));
        } else if ("ON_BREAK".equals(emp.presenceStatus)) {
            pill.setBackgroundResource(R.drawable.bg_pill_teal);
            pill.setTextColor(ContextCompat.getColor(this, R.color.primary));
        } else {
            pill.setBackgroundResource(R.drawable.bg_pill_success);
            pill.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
        }
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = 10;
        pill.setLayoutParams(pLp);
        info.addView(pill);
        card.addView(info);

        ImageButton btnCall = new ImageButton(this);
        btnCall.setImageResource(R.drawable.ic_lucide_phone);
        btnCall.setBackgroundResource(R.drawable.bg_pill_teal);
        btnCall.setPadding(22, 22, 22, 22);
        btnCall.setContentDescription("Gọi điện");
        btnCall.setOnClickListener(v -> {
            if (emp.phoneNumber != null && !emp.phoneNumber.isEmpty()) {
                startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + emp.phoneNumber)));
            }
        });
        card.addView(btnCall);
        return card;
    }
}
