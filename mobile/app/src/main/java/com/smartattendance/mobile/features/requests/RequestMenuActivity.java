package com.smartattendance.mobile.features.requests;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityRequestMenuBinding;

/**
 * Màn hình 08 / Create Request (Nghỉ phép | Tăng ca OT | Thôi việc) + mở 09 / Lịch sử đơn từ.
 */
public class RequestMenuActivity extends AppCompatActivity {
    private ActivityRequestMenuBinding binding;
    private RequestApprovalRepository repository;
    private String selectedType = "LEAVE";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRequestMenuBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackRequest.setOnClickListener(v -> finish());
        SecureSessionManager sm = new SecureSessionManager(this);
        repository = new RequestApprovalRepository(ApiClient.createSlice3Api(this, sm, ApiClient.DEFAULT_BASE_URL), sm);

        binding.tabReqLeave.setOnClickListener(v -> selectTab("LEAVE"));
        binding.tabReqOt.setOnClickListener(v -> selectTab("OVERTIME"));
        binding.tabReqResign.setOnClickListener(v -> selectTab("RESIGNATION"));

        binding.btnOpenRequestHistory.setOnClickListener(v ->
                startActivity(new Intent(this, RequestHistoryActivity.class)));

        binding.btnSubmitRequest.setOnClickListener(v -> submit());
        selectTab("LEAVE");
    }

    private void selectTab(String type) {
        selectedType = type;
        styleTab(binding.tabReqLeave, "LEAVE".equals(type));
        styleTab(binding.tabReqOt, "OVERTIME".equals(type));
        styleTab(binding.tabReqResign, "RESIGNATION".equals(type));

        if ("LEAVE".equals(type)) {
            binding.tvSubTypeLabel.setText("Loại nghỉ phép");
            binding.edtSummary.setText("Nghỉ phép năm (Hưởng lương)");
            binding.tvReasonLabel.setText("Lý do xin nghỉ");
            binding.btnSubmitRequest.setText("Gửi đơn xin nghỉ phép");
        } else if ("OVERTIME".equals(type)) {
            binding.tvSubTypeLabel.setText("Nội dung tăng ca OT");
            binding.edtSummary.setText("Đăng ký Tăng ca OT (3h)");
            binding.tvReasonLabel.setText("Lý do đăng ký tăng ca");
            binding.btnSubmitRequest.setText("Gửi đơn đăng ký tăng ca");
        } else {
            binding.tvSubTypeLabel.setText("Tiêu đề đơn thôi việc");
            binding.edtSummary.setText("Đơn xin thôi việc (Báo trước 30 ngày)");
            binding.tvReasonLabel.setText("Lý do & kế hoạch bàn giao");
            binding.btnSubmitRequest.setText("Gửi đơn xin thôi việc");
        }
    }

    private void styleTab(TextView tab, boolean active) {
        if (active) {
            tab.setBackgroundResource(R.drawable.bg_segmented_active);
            tab.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        } else {
            tab.setBackground(null);
            tab.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        }
    }

    private void submit() {
        String summary = binding.edtSummary.getText() != null ? binding.edtSummary.getText().toString().trim() : "";
        String reason = binding.edtReason.getText() != null ? binding.edtReason.getText().toString().trim() : "";
        String from = binding.edtFromDate.getText() != null ? binding.edtFromDate.getText().toString().trim() : "";
        String to = binding.edtToDate.getText() != null ? binding.edtToDate.getText().toString().trim() : "";

        if (reason.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập lý do.", Toast.LENGTH_SHORT).show();
            return;
        }
        String fullSummary = summary + (from.isEmpty() ? "" : " (" + from + (to.isEmpty() ? "" : " – " + to) + ")");
        repository.submitRequest(selectedType, fullSummary, "2026-12-03T08:00:00+07:00", "2026-12-04T17:30:00+07:00", reason,
                new RequestApprovalRepository.CallbackResult<Slice3Api.HrRequestDto>() {
                    @Override
                    public void onSuccess(Slice3Api.HrRequestDto data) {
                        runOnUiThread(() -> {
                            Toast.makeText(RequestMenuActivity.this, "Đã gửi đơn " + humanType(data.requestType) + " thành công.", Toast.LENGTH_SHORT).show();
                            binding.edtReason.setText("");
                            startActivity(new Intent(RequestMenuActivity.this, RequestHistoryActivity.class));
                        });
                    }

                    @Override
                    public void onError(String code, String message) {
                        runOnUiThread(() -> Toast.makeText(RequestMenuActivity.this, message, Toast.LENGTH_LONG).show());
                    }
                });
    }

    public static String humanType(String type) {
        if (type == null) return "Đơn từ";
        switch (type) {
            case "LEAVE": return "Nghỉ phép";
            case "OVERTIME": return "Tăng ca (OT)";
            case "SHIFT_SWAP": return "Đổi ca làm việc";
            case "CORRECTION": return "Giải trình công";
            case "RESIGNATION": return "Đơn thôi việc";
            default: return "Đơn từ";
        }
    }

    public static String humanStatus(String status) {
        if (status == null) return "Chờ duyệt";
        switch (status) {
            case "APPROVED": return "Đã duyệt";
            case "REJECTED": return "Từ chối";
            case "CANCELLED": return "Đã hủy";
            default: return "Chờ duyệt";
        }
    }
}
