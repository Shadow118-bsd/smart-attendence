package com.smartattendance.mobile.features.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityLoginBinding;
import com.smartattendance.mobile.features.shifts.HomeActivity;

public class LoginActivity extends AppCompatActivity {
    private ActivityLoginBinding binding;
    private SecureSessionManager sessionManager;
    private AuthRepository authRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionManager = new SecureSessionManager(this);

        if (sessionManager.getAccessToken() != null && !sessionManager.getAccessToken().isEmpty()) {
            goToHome();
            return;
        }

        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        Slice1Api api = ApiClient.createSlice1Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        authRepository = new AuthRepository(api, sessionManager);

        binding.btnLogin.setOnClickListener(v -> performLogin());
        binding.btnOpenOnboarding.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(
                                        this,
                                        com.smartattendance.mobile.features.admin
                                                .OrgOnboardingActivity.class)));
        binding.btnOpenJoinInvite.setOnClickListener(
                v ->
                        startActivity(
                                new Intent(
                                        this,
                                        com.smartattendance.mobile.features.admin
                                                .JoinByInviteActivity.class)));
    }

    private void performLogin() {
        String email = binding.edtEmail.getText() != null ? binding.edtEmail.getText().toString().trim() : "";
        String password = binding.edtPassword.getText() != null ? binding.edtPassword.getText().toString() : "";
        if (email.isEmpty() || password.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập đầy đủ email và mật khẩu.", Toast.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);
        authRepository.login(email, password, new AuthRepository.ResultCallback<Slice1Api.LoginData>() {
            @Override
            public void onSuccess(Slice1Api.LoginData data) {
                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(LoginActivity.this, "Đăng nhập thành công.", Toast.LENGTH_SHORT).show();
                    goToHome();
                });
            }

            @Override
            public void onError(String errorCode, String message) {
                runOnUiThread(() -> {
                    setLoading(false);
                    if ("DEVICE_MISMATCH".equals(errorCode)) {
                        new androidx.appcompat.app.AlertDialog.Builder(LoginActivity.this)
                                .setTitle("Thiết bị chưa được liên kết")
                                .setMessage(
                                        message
                                                + "\n\nNếu bạn vừa đổi điện thoại, hãy gửi yêu cầu mở khóa trên thiết bị cũ (Cài đặt & Bảo mật) hoặc liên hệ Quản lý / Chủ quán để duyệt Reset thiết bị.")
                                .setPositiveButton("Đã hiểu", null)
                                .show();
                    } else {
                        Toast.makeText(LoginActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void setLoading(boolean loading) {
        binding.btnLogin.setEnabled(!loading);
        binding.progressLogin.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private void goToHome() {
        boolean executiveOnly =
                com.smartattendance.mobile.features.admin.AdminAccessPolicy.isExecutiveDashboardOnly(
                        sessionManager.getUserRole());
        Class<?> target =
                executiveOnly
                        ? com.smartattendance.mobile.features.admin.AdminHubActivity.class
                        : HomeActivity.class;
        startActivity(new Intent(this, target));
        finish();
    }
}
