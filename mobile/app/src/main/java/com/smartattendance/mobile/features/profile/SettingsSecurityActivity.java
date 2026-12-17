package com.smartattendance.mobile.features.profile;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivitySettingsSecurityBinding;
import com.smartattendance.mobile.features.admin.AdminApiErrorParser;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.util.Map;

/**
 * Màn hình 21 / Settings & Change Password (Cài đặt, Bảo mật & Yêu cầu đổi thiết bị FR-002).
 */
public class SettingsSecurityActivity extends AppCompatActivity {
    private ActivitySettingsSecurityBinding binding;
    private Slice1Api slice1Api;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsSecurityBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackSettings.setOnClickListener(v -> finish());
        binding.rowLocationCameraPerm.setOnClickListener(v -> openAppSettings());
        binding.rowBatteryOpt.setOnClickListener(v -> openAppSettings());

        SecureSessionManager sm = new SecureSessionManager(this);
        MobileExtendedApi api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);
        slice1Api = ApiClient.createSlice1Api(this, sm, ApiClient.DEFAULT_BASE_URL);

        binding.btnUpdatePassword.setOnClickListener(
                v -> {
                    String cur =
                            binding.edtCurrentPassword.getText() != null
                                    ? binding.edtCurrentPassword.getText().toString().trim()
                                    : "";
                    String next =
                            binding.edtNewPassword.getText() != null
                                    ? binding.edtNewPassword.getText().toString().trim()
                                    : "";
                    String confirm =
                            binding.edtConfirmPassword.getText() != null
                                    ? binding.edtConfirmPassword.getText().toString().trim()
                                    : "";

                    if (cur.isEmpty() || next.length() < 8) {
                        Toast.makeText(
                                        this,
                                        "Mật khẩu mới cần tối thiểu 8 ký tự.",
                                        Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    if (!next.equals(confirm)) {
                        Toast.makeText(this, "Mật khẩu nhập lại không khớp.", Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }

                    api.changePassword(new MobileExtendedApi.ChangePasswordRequest(cur, next))
                            .enqueue(
                                    new Callback<ApiEnvelope<Map<String, Object>>>() {
                                        @Override
                                        public void onResponse(
                                                @NonNull Call<ApiEnvelope<Map<String, Object>>> call,
                                                @NonNull
                                                        Response<ApiEnvelope<Map<String, Object>>>
                                                                response) {
                                            runOnUiThread(
                                                    () -> {
                                                        if (response.isSuccessful()) {
                                                            Toast.makeText(
                                                                            SettingsSecurityActivity
                                                                                    .this,
                                                                            "Đã cập nhật mật khẩu mới thành công.",
                                                                            Toast.LENGTH_SHORT)
                                                                    .show();
                                                            binding.edtCurrentPassword.setText("");
                                                            binding.edtNewPassword.setText("");
                                                            binding.edtConfirmPassword.setText("");
                                                        } else {
                                                            Toast.makeText(
                                                                            SettingsSecurityActivity
                                                                                    .this,
                                                                            AdminApiErrorParser
                                                                                    .extractMessage(
                                                                                            response,
                                                                                            "Không thể đổi mật khẩu lúc này."),
                                                                            Toast.LENGTH_LONG)
                                                                    .show();
                                                        }
                                                    });
                                        }

                                        @Override
                                        public void onFailure(
                                                @NonNull Call<ApiEnvelope<Map<String, Object>>> call,
                                                @NonNull Throwable t) {
                                            runOnUiThread(
                                                    () ->
                                                            Toast.makeText(
                                                                            SettingsSecurityActivity
                                                                                    .this,
                                                                            "Lỗi kết nối máy chủ.",
                                                                            Toast.LENGTH_SHORT)
                                                                    .show());
                                        }
                                    });
                });

        binding.btnRequestDeviceReset.setOnClickListener(v -> showDeviceResetDialog());
    }

    // Implements: FR-002 — POST /api/v1/devices/reset-request
    private void showDeviceResetDialog() {
        EditText input = new EditText(this);
        input.setHint("Nhập lý do đổi thiết bị (vd: đổi điện thoại mới, hỏng máy)...");
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("Yêu cầu mở khóa / đổi thiết bị")
                .setMessage(
                        "Quản lý hoặc Chủ tổ chức sẽ duyệt yêu cầu để bạn liên kết điện thoại mới.")
                .setView(input)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Gửi yêu cầu",
                        (dialog, which) -> {
                            String reason =
                                    input.getText() != null
                                            ? input.getText().toString().trim()
                                            : "";
                            if (reason.isEmpty()) {
                                Toast.makeText(
                                                this,
                                                "Vui lòng nhập lý do đổi thiết bị.",
                                                Toast.LENGTH_SHORT)
                                        .show();
                                return;
                            }
                            submitDeviceResetRequest(reason);
                        })
                .show();
    }

    private void submitDeviceResetRequest(String reason) {
        slice1Api
                .requestDeviceReset(new Slice1Api.DeviceResetRequest(reason))
                .enqueue(
                        new Callback<ApiEnvelope<Map<String, Object>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<Map<String, Object>>> call,
                                    @NonNull Response<ApiEnvelope<Map<String, Object>>> response) {
                                runOnUiThread(
                                        () -> {
                                            if (response.isSuccessful()) {
                                                Toast.makeText(
                                                                SettingsSecurityActivity.this,
                                                                "Đã gửi yêu cầu đổi thiết bị tới Quản lý.",
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            } else {
                                                Toast.makeText(
                                                                SettingsSecurityActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        response,
                                                                        "Không thể gửi yêu cầu đổi thiết bị lúc này."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<Map<String, Object>>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                SettingsSecurityActivity.this,
                                                                "Lỗi kết nối máy chủ.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void openAppSettings() {
        Intent i =
                new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
        startActivity(i);
    }
}
