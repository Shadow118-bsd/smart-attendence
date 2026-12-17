package com.smartattendance.mobile.features.admin;

import android.app.AlertDialog;
import android.content.Intent;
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
import com.smartattendance.mobile.databinding.ActivityAdminBranchesBinding;
import com.smartattendance.mobile.features.manager.BranchLocationSetupActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Quản lý Mô hình tổ chức & Chi nhánh (Tạo chi nhánh mới, xem GPS/Wi-Fi, đổi mô hình tổ chức).
 */
public class AdminBranchesActivity extends AppCompatActivity {

    private static final String[] ORG_CODES = {"HYBRID", "OFFICE", "CAFE"};
    private static final String[] ORG_LABELS = {
        "Kết hợp (Văn phòng & Cafe)", "Văn phòng / Doanh nghiệp", "Quán Cafe / F&B"
    };

    private ActivityAdminBranchesBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private String role;
    private String orgName = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminBranchesBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        role = sessionManager.getUserRole();
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        binding.btnBackAdminBranches.setOnClickListener(v -> finish());

        boolean canCreateBranch = AdminAccessPolicy.canManageOrgAndBranches(role);
        boolean canChangeOrg = AdminAccessPolicy.canChangeOrgType(role);
        binding.btnAddBranch.setVisibility(canCreateBranch ? View.VISIBLE : View.GONE);
        binding.sectionOrgModeEdit.setVisibility(canChangeOrg ? View.VISIBLE : View.GONE);

        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ORG_LABELS);
        binding.spnOrgModeSwitch.setAdapter(adapter);

        binding.btnSaveOrgMode.setOnClickListener(v -> saveOrgMode());
        binding.btnAddBranch.setOnClickListener(v -> showCreateBranchDialog());
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadOrgMode();
        loadBranches();
    }

    private void loadOrgMode() {
        adminApi.getOrgMode()
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                AdminPlatformApi.OrganizationModeDto d = res.body().data;
                                                orgName = d.organizationName != null ? d.organizationName : "";
                                                binding.tvOrgModeCurrent.setText(
                                                        orgName
                                                                + " • "
                                                                + AdminUxFormatter.formatOrgType(d.orgType)
                                                                + " ("
                                                                + d.activeBranchCount
                                                                + " chi nhánh)");
                                                for (int i = 0; i < ORG_CODES.length; i++) {
                                                    if (ORG_CODES[i].equalsIgnoreCase(d.orgType)) {
                                                        binding.spnOrgModeSwitch.setSelection(i);
                                                        break;
                                                    }
                                                }
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void saveOrgMode() {
        String code = ORG_CODES[binding.spnOrgModeSwitch.getSelectedItemPosition()];
        binding.btnSaveOrgMode.setEnabled(false);
        adminApi.updateOrgMode(new AdminPlatformApi.OrgModeRequest(code, orgName.isEmpty() ? null : orgName))
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            binding.btnSaveOrgMode.setEnabled(true);
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                sessionManager.saveOrgType(res.body().data.orgType);
                                                Toast.makeText(
                                                                AdminBranchesActivity.this,
                                                                "Đã cập nhật mô hình tổ chức thành công.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                                loadOrgMode();
                                            } else {
                                                Toast.makeText(
                                                                AdminBranchesActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể đổi mô hình tổ chức."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.OrganizationModeDto>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () -> {
                                            binding.btnSaveOrgMode.setEnabled(true);
                                            Toast.makeText(
                                                            AdminBranchesActivity.this,
                                                            "Không thể kết nối máy chủ.",
                                                            Toast.LENGTH_SHORT)
                                                    .show();
                                        });
                            }
                        });
    }

    private void loadBranches() {
        adminApi.getBranches()
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                renderBranches(res.body().data);
                                            } else {
                                                Toast.makeText(
                                                                AdminBranchesActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể tải danh sách chi nhánh."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                AdminBranchesActivity.this,
                                                                "Lỗi kết nối khi tải chi nhánh.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void renderBranches(List<AdminPlatformApi.AdminBranchDto> list) {
        binding.tvBranchesCountLabel.setText("Danh sách chi nhánh (" + list.size() + ")");
        binding.containerBranchesList.removeAllViews();

        if (list.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Chưa có chi nhánh nào trong phạm vi quản lý.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 16, 8, 16);
            binding.containerBranchesList.addView(empty);
            return;
        }

        for (AdminPlatformApi.AdminBranchDto b : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card_zinc);
            card.setPadding(36, 32, 36, 32);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 24;
            card.setLayoutParams(lp);

            TextView title = new TextView(this);
            title.setText(b.name + "  •  " + AdminUxFormatter.formatBranchType(b.branchType));
            title.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            title.setTextSize(15f);
            title.setTypeface(null, android.graphics.Typeface.BOLD);
            card.addView(title);

            TextView coords = new TextView(this);
            coords.setText(
                    String.format(
                            Locale.US,
                            "Tọa độ GPS: %.4f, %.4f  •  Bán kính %dm",
                            b.latitude,
                            b.longitude,
                            b.geofenceRadiusMeters));
            coords.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            coords.setTextSize(12.5f);
            coords.setPadding(0, 10, 0, 0);
            card.addView(coords);

            String wifiList =
                    (b.approvedBssids != null && !b.approvedBssids.isEmpty())
                            ? String.join(", ", b.approvedBssids)
                            : "Chưa gán Wi-Fi BSSID";
            TextView wifi = new TextView(this);
            wifi.setText("Wi-Fi hợp lệ: " + wifiList);
            wifi.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            wifi.setTextSize(12f);
            wifi.setPadding(0, 6, 0, 0);
            card.addView(wifi);

            String countLabel =
                    b.maxTempOutCount == null
                            ? "Không giới hạn"
                            : (b.maxTempOutCount == 0 ? "Không cho phép" : b.maxTempOutCount + " lần/ca");
            String minLabel =
                    b.maxTempOutMinutes == null
                            ? "Không giới hạn phút"
                            : (b.maxTempOutMinutes + " phút/lượt");
            TextView tempOutPolicy = new TextView(this);
            tempOutPolicy.setText("Ra ngoài tạm thời: " + countLabel + "  •  " + minLabel);
            tempOutPolicy.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tempOutPolicy.setTextSize(12f);
            tempOutPolicy.setPadding(0, 6, 0, 0);
            card.addView(tempOutPolicy);

            if (AdminAccessPolicy.canPinBranchLocation(role)) {
                TextView btnPin = new TextView(this);
                btnPin.setText("Cấu hình GPS & Wi-Fi chi nhánh →");
                btnPin.setTextColor(ContextCompat.getColor(this, R.color.primary));
                btnPin.setTextSize(12.5f);
                btnPin.setTypeface(null, android.graphics.Typeface.BOLD);
                btnPin.setPadding(0, 18, 0, 0);
                btnPin.setOnClickListener(
                        v -> startActivity(new Intent(this, BranchLocationSetupActivity.class)));
                card.addView(btnPin);
            }

            if (AdminAccessPolicy.canManageBranchTempOutPolicy(role)) {
                TextView btnTempPolicy = new TextView(this);
                btnTempPolicy.setText("Quy định số lần & phút ra ngoài →");
                btnTempPolicy.setTextColor(ContextCompat.getColor(this, R.color.primary_dark));
                btnTempPolicy.setTextSize(12.5f);
                btnTempPolicy.setTypeface(null, android.graphics.Typeface.BOLD);
                btnTempPolicy.setPadding(0, 12, 0, 0);
                btnTempPolicy.setOnClickListener(v -> showTempOutPolicyDialog(b));
                card.addView(btnTempPolicy);
            }

            binding.containerBranchesList.addView(card);
        }
    }

    private void showCreateBranchDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        EditText edtName = makeInput("Tên chi nhánh (VD: Cafe Quận 7)", InputType.TYPE_CLASS_TEXT);
        EditText edtAddress = makeInput("Địa chỉ (tùy chọn)", InputType.TYPE_CLASS_TEXT);
        Spinner spnType = new Spinner(this);
        spnType.setAdapter(
                new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        new String[] {"Quán Cafe", "Văn phòng"}));
        EditText edtLat =
                makeInput("Vĩ độ Latitude (mặc định 10.7769)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        edtLat.setText("10.7769");
        EditText edtLng =
                makeInput("Kinh độ Longitude (mặc định 106.7009)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        edtLng.setText("106.7009");
        EditText edtRadius = makeInput("Bán kính GPS (mét)", InputType.TYPE_CLASS_NUMBER);
        edtRadius.setText("150");
        EditText edtBssid = makeInput("Wi-Fi BSSID (VD: CC:33:44:55:66:77)", InputType.TYPE_CLASS_TEXT);

        form.addView(edtName);
        form.addView(edtAddress);
        form.addView(spnType);
        form.addView(edtLat);
        form.addView(edtLng);
        form.addView(edtRadius);
        form.addView(edtBssid);

        new AlertDialog.Builder(this)
                .setTitle("Tạo chi nhánh mới")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Tạo chi nhánh",
                        (d, w) -> {
                            String name = edtName.getText().toString().trim();
                            if (name.isEmpty()) {
                                Toast.makeText(this, "Vui lòng nhập tên chi nhánh.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            double lat = parseDoubleOr(edtLat.getText().toString(), 10.7769);
                            double lng = parseDoubleOr(edtLng.getText().toString(), 106.7009);
                            int radius = Math.max(20, parseIntOr(edtRadius.getText().toString(), 150));
                            String type = spnType.getSelectedItemPosition() == 0 ? "CAFE" : "OFFICE";
                            List<String> bssids = new ArrayList<>();
                            String rawBssid = edtBssid.getText().toString().trim();
                            if (!rawBssid.isEmpty()) {
                                for (String part : rawBssid.split(",")) {
                                    if (!part.trim().isEmpty()) bssids.add(part.trim().toUpperCase(Locale.ROOT));
                                }
                            }
                            createBranch(
                                    new AdminPlatformApi.CreateBranchRequest(
                                            name,
                                            edtAddress.getText().toString().trim(),
                                            lat,
                                            lng,
                                            radius,
                                            type,
                                            bssids));
                        })
                .show();
    }

    private void showTempOutPolicyDialog(AdminPlatformApi.AdminBranchDto branch) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        EditText edtMaxCount =
                makeInput("Số lần ra ngoài tối đa/ca (0 = cấm, trống = không giới hạn)", InputType.TYPE_CLASS_NUMBER);
        if (branch.maxTempOutCount != null) {
            edtMaxCount.setText(String.valueOf(branch.maxTempOutCount));
        }
        EditText edtMaxMinutes =
                makeInput("Số phút tối đa mỗi lượt (trống = không giới hạn)", InputType.TYPE_CLASS_NUMBER);
        if (branch.maxTempOutMinutes != null) {
            edtMaxMinutes.setText(String.valueOf(branch.maxTempOutMinutes));
        }

        form.addView(edtMaxCount);
        form.addView(edtMaxMinutes);

        new AlertDialog.Builder(this)
                .setTitle("Quy định ra ngoài • " + branch.name)
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu quy định",
                        (d, w) -> {
                            String rawCount = edtMaxCount.getText().toString().trim();
                            String rawMinutes = edtMaxMinutes.getText().toString().trim();
                            Integer count = rawCount.isEmpty() ? null : parseIntOr(rawCount, -1);
                            Integer minutes = rawMinutes.isEmpty() ? null : parseIntOr(rawMinutes, -1);
                            if ((count != null && count < 0) || (minutes != null && minutes < 1)) {
                                Toast.makeText(this, "Giá trị số lần (>=0) hoặc số phút (>=1) không hợp lệ.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            adminApi.updateBranchTempOutPolicy(
                                            branch.id,
                                            new AdminPlatformApi.BranchTempOutPolicyRequest(count, minutes))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.AdminBranchDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.AdminBranchDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.AdminBranchDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminBranchesActivity.this,
                                                                                    "Đã cập nhật quy định ra ngoài chi nhánh.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                    loadBranches();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminBranchesActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res,
                                                                                            "Không thể cập nhật quy định ra ngoài."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.AdminBranchDto>> call,
                                                        @NonNull Throwable t) {
                                                    runOnUiThread(
                                                            () ->
                                                                    Toast.makeText(
                                                                                    AdminBranchesActivity.this,
                                                                                    "Lỗi kết nối máy chủ.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show());
                                                }
                                            });
                        })
                .show();
    }

    private void createBranch(AdminPlatformApi.CreateBranchRequest req) {
        adminApi.createBranch(req)
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.AdminBranchDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.AdminBranchDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.AdminBranchDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()) {
                                                Toast.makeText(
                                                                AdminBranchesActivity.this,
                                                                "Đã tạo chi nhánh mới thành công.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                                loadOrgMode();
                                                loadBranches();
                                            } else {
                                                Toast.makeText(
                                                                AdminBranchesActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể tạo chi nhánh."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.AdminBranchDto>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                AdminBranchesActivity.this,
                                                                "Lỗi kết nối máy chủ.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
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

    private static double parseDoubleOr(String s, double fallback) {
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private static int parseIntOr(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }
}
