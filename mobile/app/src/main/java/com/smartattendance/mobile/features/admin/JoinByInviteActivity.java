package com.smartattendance.mobile.features.admin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.AdminPlatformApi;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityJoinByInviteBinding;
import com.smartattendance.mobile.features.shifts.HomeActivity;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Nhân viên tự đăng ký và gia nhập chi nhánh qua mã mời có hạn 60 phút.
 * Xử lý trạng thái duyệt (PENDING_APPROVAL), vào thẳng (APPROVED), hết hạn, hoặc khóa 1 chi nhánh.
 */
public class JoinByInviteActivity extends AppCompatActivity {

    private ActivityJoinByInviteBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityJoinByInviteBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        binding.btnBackJoinInvite.setOnClickListener(v -> finish());
        binding.btnSubmitJoinInvite.setOnClickListener(v -> submitJoin());
    }

    private void submitJoin() {
        String code = textOf(binding.edtInviteCode);
        String fullName = textOf(binding.edtJoinFullName);
        String jobTitle = textOf(binding.edtJoinJobTitle);
        String email = textOf(binding.edtJoinEmail);
        String password = textOf(binding.edtJoinPassword);

        if (code.isEmpty() || fullName.isEmpty() || email.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập mã mời, họ tên và email.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (password.length() < 6) {
            Toast.makeText(this, "Mật khẩu cần tối thiểu 6 ký tự.", Toast.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);
        binding.tvJoinResultBanner.setVisibility(View.GONE);

        adminApi.joinByCode(
                        new AdminPlatformApi.JoinByCodeRequest(
                                code, fullName, email, password, jobTitle.isEmpty() ? null : jobTitle))
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.JoinByCodeResponseDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.JoinByCodeResponseDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.JoinByCodeResponseDto>> response) {
                                runOnUiThread(
                                        () -> {
                                            setLoading(false);
                                            if (response.isSuccessful()
                                                    && response.body() != null
                                                    && response.body().success
                                                    && response.body().data != null) {
                                                AdminPlatformApi.JoinByCodeResponseDto data = response.body().data;
                                                if ("APPROVED".equalsIgnoreCase(data.joinStatus)
                                                        && data.accessToken != null
                                                        && !data.accessToken.isEmpty()) {
                                                    sessionManager.saveTokens(data.accessToken, data.refreshToken);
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
                                                                    JoinByInviteActivity.this,
                                                                    data.message != null
                                                                            ? data.message
                                                                            : "Gia nhập chi nhánh thành công!",
                                                                    Toast.LENGTH_LONG)
                                                            .show();
                                                    Intent i = new Intent(JoinByInviteActivity.this, HomeActivity.class);
                                                    i.addFlags(
                                                            Intent.FLAG_ACTIVITY_NEW_TASK
                                                                    | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                                                    startActivity(i);
                                                    finish();
                                                } else {
                                                    binding.tvJoinResultBanner.setVisibility(View.VISIBLE);
                                                    binding.tvJoinResultBanner.setText(
                                                            data.message != null
                                                                    ? data.message
                                                                    : "Yêu cầu gia nhập đã được gửi. Vui lòng chờ quản lý chi nhánh duyệt.");
                                                }
                                            } else {
                                                String msg =
                                                        AdminApiErrorParser.extractMessage(
                                                                response, "Không thể tham gia bằng mã mời này.");
                                                binding.tvJoinResultBanner.setVisibility(View.VISIBLE);
                                                binding.tvJoinResultBanner.setText(msg);
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.JoinByCodeResponseDto>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () -> {
                                            setLoading(false);
                                            Toast.makeText(
                                                            JoinByInviteActivity.this,
                                                            "Không thể kết nối máy chủ. Vui lòng thử lại.",
                                                            Toast.LENGTH_LONG)
                                                    .show();
                                        });
                            }
                        });
    }

    private void setLoading(boolean loading) {
        binding.btnSubmitJoinInvite.setEnabled(!loading);
        binding.progressJoinInvite.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private static String textOf(android.widget.EditText edt) {
        return edt.getText() == null ? "" : edt.getText().toString().trim();
    }
}
