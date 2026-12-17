package com.smartattendance.mobile.features.shifts;

import android.os.Bundle;
import android.view.Gravity;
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
import com.smartattendance.mobile.databinding.ActivityShiftSwapBinding;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 17 / Shift Swap Request (Đổi ca / Nhờ đồng nghiệp rảnh lịch đứng ca).
 */
public class ShiftSwapActivity extends AppCompatActivity {
    public static final String EXTRA_SHIFT_ID = "shift_id";
    public static final String EXTRA_SHIFT_TITLE = "shift_title";
    public static final String EXTRA_BRANCH_NAME = "branch_name";
    public static final String EXTRA_SHIFT_POSITION = "shift_position";

    private ActivityShiftSwapBinding binding;
    private MobileExtendedApi api;
    private final List<MobileExtendedApi.SwapCandidateDto> candidates = new ArrayList<>();
    private String selectedCandidateId;
    private String selectedCandidateName;
    private String shiftId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityShiftSwapBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackSwap.setOnClickListener(v -> finish());

        shiftId = getIntent().getStringExtra(EXTRA_SHIFT_ID);
        if (shiftId == null || shiftId.trim().isEmpty()) {
            Toast.makeText(this, "Không tìm thấy ca làm việc cần đổi.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        String sTitle = getIntent().getStringExtra(EXTRA_SHIFT_TITLE);
        String bName = getIntent().getStringExtra(EXTRA_BRANCH_NAME);
        String pos = getIntent().getStringExtra(EXTRA_SHIFT_POSITION);
        if (sTitle != null && !sTitle.isEmpty()) binding.tvSwapShiftTitle.setText(sTitle);
        String subText = bName != null && !bName.isEmpty() ? bName : "Chi nhánh làm việc";
        if (pos != null && !pos.isEmpty()) {
            subText = subText + " • Vị trí: " + pos;
        }
        binding.tvSwapShiftSub.setText(subText);

        SecureSessionManager sm = new SecureSessionManager(this);
        api = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);

        loadCandidates();

        binding.btnSubmitSwap.setOnClickListener(v -> {
            String reason = binding.edtSwapReason.getText() != null ? binding.edtSwapReason.getText().toString().trim() : "";
            if (reason.isEmpty()) {
                Toast.makeText(this, "Vui lòng nhập lý do đổi ca.", Toast.LENGTH_SHORT).show();
                return;
            }
            api.submitShiftSwap(shiftId, new MobileExtendedApi.ShiftSwapSubmitRequest(selectedCandidateId, selectedCandidateName, reason))
                    .enqueue(new Callback<ApiEnvelope<Map<String, Object>>>() {
                        @Override
                        public void onResponse(@NonNull Call<ApiEnvelope<Map<String, Object>>> call,
                                               @NonNull Response<ApiEnvelope<Map<String, Object>>> response) {
                            runOnUiThread(() -> {
                                if (response.isSuccessful()) {
                                    Toast.makeText(ShiftSwapActivity.this, "Đã gửi yêu cầu đổi ca thành công.", Toast.LENGTH_SHORT).show();
                                    finish();
                                } else {
                                    String errMsg = com.smartattendance.mobile.features.admin.AdminApiErrorParser
                                            .extractMessage(response, "Không thể gửi yêu cầu đổi ca lúc này.");
                                    Toast.makeText(ShiftSwapActivity.this, errMsg, Toast.LENGTH_LONG).show();
                                }
                            });
                        }

                        @Override
                        public void onFailure(@NonNull Call<ApiEnvelope<Map<String, Object>>> call, @NonNull Throwable t) {
                            runOnUiThread(() -> Toast.makeText(ShiftSwapActivity.this, "Lỗi kết nối máy chủ.", Toast.LENGTH_SHORT).show());
                        }
                    });
        });
    }

    private void loadCandidates() {
        api.getSwapCandidates(shiftId).enqueue(new Callback<ApiEnvelope<List<MobileExtendedApi.SwapCandidateDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.SwapCandidateDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<MobileExtendedApi.SwapCandidateDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    candidates.clear();
                    candidates.addAll(response.body().data);
                    if (!candidates.isEmpty()) {
                        selectedCandidateId = candidates.get(0).id;
                        selectedCandidateName = candidates.get(0).fullName;
                    }
                    runOnUiThread(() -> renderCandidates());
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<MobileExtendedApi.SwapCandidateDto>>> call, @NonNull Throwable t) {}
        });
    }

    private void renderCandidates() {
        binding.containerSwapCandidates.removeAllViews();
        for (MobileExtendedApi.SwapCandidateDto c : candidates) {
            boolean selected = c.id.equals(selectedCandidateId);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(selected ? R.drawable.bg_btn_teal_outlined : R.drawable.bg_card_zinc);
            row.setPadding(28, 24, 28, 24);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 16;
            row.setLayoutParams(lp);

            TextView av = new TextView(this);
            av.setText(c.initials);
            av.setGravity(Gravity.CENTER);
            av.setBackgroundResource(selected ? R.drawable.bg_avatar_teal_solid : R.drawable.bg_pill_neutral);
            av.setTextColor(ContextCompat.getColor(this, selected ? R.color.white : R.color.text_body));
            av.setTextSize(13f);
            av.setTypeface(null, android.graphics.Typeface.BOLD);
            LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(96, 96);
            avLp.rightMargin = 24;
            av.setLayoutParams(avLp);
            row.addView(av);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(this);
            tvName.setText(c.fullName);
            tvName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tvName.setTextSize(14f);
            tvName.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView tvAvail = new TextView(this);
            tvAvail.setText(c.availabilityNote);
            tvAvail.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            tvAvail.setTextSize(11f);
            info.addView(tvName);
            info.addView(tvAvail);
            row.addView(info);

            if (selected) {
                TextView pill = new TextView(this);
                pill.setText("Đã chọn");
                pill.setBackgroundResource(R.drawable.bg_pill_teal_solid);
                pill.setTextColor(ContextCompat.getColor(this, R.color.white));
                pill.setTextSize(11f);
                pill.setPadding(22, 8, 22, 8);
                row.addView(pill);
            }

            row.setOnClickListener(v -> {
                selectedCandidateId = c.id;
                selectedCandidateName = c.fullName;
                renderCandidates();
            });
            binding.containerSwapCandidates.addView(row);
        }
    }
}
