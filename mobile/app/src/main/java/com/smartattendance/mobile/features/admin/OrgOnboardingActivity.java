package com.smartattendance.mobile.features.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.AdminPlatformApi;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityOrgOnboardingBinding;
import com.smartattendance.mobile.features.shifts.HomeActivity;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Đăng ký tổ chức / doanh nghiệp / quán cafe mới (Multi-Tenant Onboarding) trực tiếp trên Android.
 */
public class OrgOnboardingActivity extends AppCompatActivity {

    private static final String[] ORG_TYPE_CODES = {"CAFE", "HYBRID", "OFFICE"};
    private static final String[] ORG_TYPE_LABELS = {
        "Quán Cafe / Chuỗi F&B",
        "Kết hợp (Văn phòng & Quán Cafe)",
        "Văn phòng / Doanh nghiệp"
    };

    private static final String[] BRANCH_TYPE_CODES = {"CAFE", "OFFICE"};
    private static final String[] BRANCH_TYPE_LABELS = {"Quán Cafe", "Văn phòng"};

    private ActivityOrgOnboardingBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOrgOnboardingBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        binding.btnBackOnboarding.setOnClickListener(v -> finish());

        ArrayAdapter<String> orgAdapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, ORG_TYPE_LABELS);
        binding.spnOrgType.setAdapter(orgAdapter);

        ArrayAdapter<String> branchAdapter =
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, BRANCH_TYPE_LABELS);
        binding.spnFirstBranchType.setAdapter(branchAdapter);

        binding.btnSubmitOnboarding.setOnClickListener(v -> submitOnboarding());
    }

    private void submitOnboarding() {
        String orgName = textOf(binding.edtOrgName);
        String branchName = textOf(binding.edtFirstBranchName);
        String ownerName = textOf(binding.edtOwnerName);
        String ownerEmail = textOf(binding.edtOwnerEmail);
        String ownerPassword = textOf(binding.edtOwnerPassword);

        if (orgName.isEmpty() || branchName.isEmpty() || ownerName.isEmpty() || ownerEmail.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập đầy đủ thông tin tổ chức và chủ hệ thống.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (ownerPassword.length() < 6) {
            Toast.makeText(this, "Mật khẩu cần tối thiểu 6 ký tự.", Toast.LENGTH_SHORT).show();
            return;
        }

        String orgType = ORG_TYPE_CODES[binding.spnOrgType.getSelectedItemPosition()];
        String branchType = BRANCH_TYPE_CODES[binding.spnFirstBranchType.getSelectedItemPosition()];

        setLoading(true);
        boolean seedDemo = binding.chkSeedCafeDemo.isChecked() && "CAFE".equals(orgType);
        AdminPlatformApi.OnboardingRequest req =
                new AdminPlatformApi.OnboardingRequest(
                        orgName, orgType, branchName, branchType, ownerName, ownerEmail, ownerPassword,
                        seedDemo, "CAFE".equals(orgType) ? "22:00" : null);

        adminApi.onboardOrganization(req)
                .enqueue(
                        new Callback<ApiEnvelope<Slice1Api.LoginData>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<Slice1Api.LoginData>> call,
                                    @NonNull Response<ApiEnvelope<Slice1Api.LoginData>> response) {
                                runOnUiThread(
                                        () -> {
                                            setLoading(false);
                                            if (response.isSuccessful()
                                                    && response.body() != null
                                                    && response.body().success
                                                    && response.body().data != null) {
                                                Slice1Api.LoginData data = response.body().data;
                                                sessionManager.saveTokens(
                                                        data.accessToken, data.refreshToken);
                                                sessionManager.saveOrgType(data.orgType);
                                                if (data.user != null) {
                                                    sessionManager.saveUserProfile(
                                                            data.user.role,
                                                            data.user.employmentType,
                                                            data.user.fullName,
                                                            data.assignedBranches);
                                                    sessionManager.saveUserIdentityMeta(
                                                            data.user.employeeCode,
                                                            data.user.email);
                                                }
                                                Toast.makeText(
                                                                OrgOnboardingActivity.this,
                                                                "Đã khởi tạo tổ chức mới thành công.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                                Intent i =
                                                        new Intent(
                                                                OrgOnboardingActivity.this,
                                                                AdminHubActivity.class);
                                                i.addFlags(
                                                        Intent.FLAG_ACTIVITY_NEW_TASK
                                                                | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                                                startActivity(i);
                                                finish();
                                            } else {
                                                Toast.makeText(
                                                                OrgOnboardingActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        response,
                                                                        "Không thể khởi tạo tổ chức mới."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<Slice1Api.LoginData>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () -> {
                                            setLoading(false);
                                            Toast.makeText(
                                                            OrgOnboardingActivity.this,
                                                            "Không thể kết nối máy chủ. Vui lòng thử lại.",
                                                            Toast.LENGTH_LONG)
                                                    .show();
                                        });
                            }
                        });
    }

    private void setLoading(boolean loading) {
        binding.btnSubmitOnboarding.setEnabled(!loading);
        binding.progressOnboarding.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private static String textOf(android.widget.EditText edt) {
        return edt.getText() == null ? "" : edt.getText().toString().trim();
    }
}
