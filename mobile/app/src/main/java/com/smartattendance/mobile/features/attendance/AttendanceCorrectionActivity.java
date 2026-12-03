package com.smartattendance.mobile.features.attendance;

import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityAttendanceCorrectionBinding;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 15 / Violation Explanation (Appeal) — Giải trình vi phạm kèm ảnh minh chứng.
 */
public class AttendanceCorrectionActivity extends AppCompatActivity {
    private ActivityAttendanceCorrectionBinding binding;
    private AttendanceCorrectionRepository repository;
    private SecureSessionManager sessionManager;
    private String attachedProofName = "";

    private final ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), (Uri uri) -> {
                if (uri != null) {
                    attachedProofName = uri.getLastPathSegment() != null ? uri.getLastPathSegment() : "anh_minh_chung.jpg";
                    binding.tvProofTitle.setText("Đã đính kèm: " + attachedProofName);
                    binding.tvProofSub.setText("Sẵn sàng gửi kèm đơn giải trình tới HR/Quản lý");
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAttendanceCorrectionBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackCorrection.setOnClickListener(v -> finish());

        sessionManager = new SecureSessionManager(this);
        Slice3Api api = ApiClient.createSlice3Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        repository = new AttendanceCorrectionRepository(api);

        loadViolationHeader();

        binding.btnAttachProof.setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        binding.btnSubmitCorrection.setOnClickListener(v -> {
            String reason = binding.edtReason.getText() != null ? binding.edtReason.getText().toString().trim() : "";
            if (reason.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập lý do giải trình.", Toast.LENGTH_SHORT).show();
                return;
            }
            String finalReason = attachedProofName.isEmpty() ? reason : reason + " [Đính kèm: " + attachedProofName + "]";
            repository.submitCorrection(
                    sessionManager.getActiveSessionId(),
                    sessionManager.getActiveClientSessionId(),
                    null,
                    "2026-12-03T17:00:00+07:00",
                    finalReason,
                    new AttendanceCorrectionRepository.CorrectionCallback() {
                        @Override
                        public void onSubmitted(Slice3Api.HrRequestDto created) {
                            runOnUiThread(() -> {
                                Toast.makeText(AttendanceCorrectionActivity.this, "Đã gửi đơn giải trình thành công.", Toast.LENGTH_SHORT).show();
                                finish();
                            });
                        }

                        @Override
                        public void onError(String message) {
                            runOnUiThread(() -> Toast.makeText(AttendanceCorrectionActivity.this, message, Toast.LENGTH_LONG).show());
                        }
                    }
            );
        });
    }

    private void loadViolationHeader() {
        MobileExtendedApi extApi = ApiClient.createExtendedApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        extApi.getViolations().enqueue(new Callback<ApiEnvelope<List<MobileExtendedApi.ViolationDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.ViolationDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<MobileExtendedApi.ViolationDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null && !response.body().data.isEmpty()) {
                    MobileExtendedApi.ViolationDto v = response.body().data.get(0);
                    runOnUiThread(() -> {
                        binding.tvViolationTitle.setText(v.title);
                        binding.tvViolationCode.setText(v.code);
                        binding.tvAppealDeadlinePill.setText("• Còn " + v.remainingHoursToAppeal + "h nộp");
                        binding.tvViolationDetail.setText(v.shiftDateLabel + " • Rời khu vực làm việc từ "
                                + v.awayWindow + " (" + v.awayMinutes + " phút) khi chưa báo ra ngoài tạm.");
                    });
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.ViolationDto>>> call, @NonNull Throwable t) {}
        });
    }
}
