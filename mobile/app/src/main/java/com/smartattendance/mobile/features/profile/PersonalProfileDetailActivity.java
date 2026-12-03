package com.smartattendance.mobile.features.profile;

import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityPersonalProfileDetailBinding;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 22 / Personal Profile Detail (Thông tin hồ sơ cá nhân).
 */
public class PersonalProfileDetailActivity extends AppCompatActivity {
    private ActivityPersonalProfileDetailBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPersonalProfileDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackProfileDetail.setOnClickListener(v -> finish());

        SecureSessionManager sm = new SecureSessionManager(this);
        binding.tvDetailFullName.setText(sm.getUserName());
        binding.tvDetailEmpCode.setText(sm.getUserCode());
        binding.tvDetailRole.setText(sm.isManagerOrOwner() ? "Quản lý" : "Nhân viên");
        binding.tvDetailFaceStatus.setText(sm.isFaceEnrolled() ? "Đã đăng ký" : "Chưa đăng ký");
        binding.tvDetailDevice.setText(Build.MODEL + " • Đang dùng");

        MobileExtendedApi api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);
        api.getMe().enqueue(new Callback<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>> call,
                                   @NonNull Response<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    MobileExtendedApi.UserProfileDetailDto d = response.body().data;
                    runOnUiThread(() -> {
                        binding.tvDetailFullName.setText(d.fullName);
                        binding.tvDetailEmpCode.setText(d.employeeCode);
                        binding.tvDetailRole.setText(d.roleLabel);
                        binding.tvDetailDept.setText(d.department);
                        binding.tvDetailWorkplace.setText(d.workplaceName);
                        binding.tvDetailContract.setText(d.contractType);
                        binding.tvDetailPayrollMode.setText(d.payrollModeLabel);
                        binding.tvDetailJoinDate.setText(d.joinDate);
                        binding.tvDetailFaceStatus.setText(d.faceEnrolled ? "Đã đăng ký" : "Chưa đăng ký");
                        binding.tvDetailDevice.setText(d.trustedDeviceName);
                    });
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>> call, @NonNull Throwable t) {}
        });
    }
}
