package com.smartattendance.mobile.features.requests;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityRequestMenuBinding;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;

/**
 * Màn hình 08 / Create Request (Nghỉ phép | Tăng ca OT | Thôi việc) + mở 09 / Lịch sử đơn từ.
 * Implements: FR-005.
 */
public class RequestMenuActivity extends AppCompatActivity {
    private ActivityRequestMenuBinding binding;
    private RequestApprovalRepository repository;
    private MobileExtendedApi extendedApi;
    private String selectedType = "LEAVE";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRequestMenuBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackRequest.setOnClickListener(v -> finish());
        SecureSessionManager sm = new SecureSessionManager(this);
        repository =
                new RequestApprovalRepository(
                        ApiClient.createSlice3Api(this, sm, ApiClient.DEFAULT_BASE_URL), sm);
        extendedApi = ApiClient.createExtendedApi(this, sm, ApiClient.DEFAULT_BASE_URL);

        LocalDate today = LocalDate.now();
        binding.edtFromDate.setText(RequestDateRangeParser.formatDisplay(today));
        binding.edtToDate.setText(RequestDateRangeParser.formatDisplay(today));
        bindDatePicker(binding.edtFromDate);
        bindDatePicker(binding.edtToDate);

        binding.tabReqLeave.setOnClickListener(v -> selectTab("LEAVE"));
        binding.tabReqOt.setOnClickListener(v -> selectTab("OVERTIME"));
        binding.tabReqResign.setOnClickListener(v -> selectTab("RESIGNATION"));

        binding.btnOpenRequestHistory.setOnClickListener(
                v -> startActivity(new Intent(this, RequestHistoryActivity.class)));

        binding.btnSubmitRequest.setOnClickListener(v -> submit());
        selectTab("LEAVE");
        loadRemainingLeave();
    }

    private void bindDatePicker(EditText target) {
        target.setFocusable(false);
        target.setClickable(true);
        target.setOnClickListener(
                v -> {
                    LocalDate initial = RequestDateRangeParser.parseDate(target.getText().toString());
                    if (initial == null) initial = LocalDate.now();
                    new DatePickerDialog(
                                    this,
                                    (view, year, month, dayOfMonth) -> {
                                        LocalDate picked = LocalDate.of(year, month + 1, dayOfMonth);
                                        target.setText(RequestDateRangeParser.formatDisplay(picked));
                                    },
                                    initial.getYear(),
                                    initial.getMonthValue() - 1,
                                    initial.getDayOfMonth())
                            .show();
                });
    }

    private void loadRemainingLeave() {
        binding.tvRemainingLeavePill.setText("• Đang tải phép...");
        extendedApi
                .getMe()
                .enqueue(
                        new Callback<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull
                                            Call<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>>
                                                    call,
                                    @NonNull
                                            Response<
                                                            ApiEnvelope<
                                                                    MobileExtendedApi
                                                                            .UserProfileDetailDto>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().data != null) {
                                    double days = response.body().data.remainingLeaveDays;
                                    String formatted =
                                            days == Math.floor(days)
                                                    ? String.format(Locale.US, "%.0f", days)
                                                    : String.format(Locale.US, "%.1f", days);
                                    runOnUiThread(
                                            () ->
                                                    binding.tvRemainingLeavePill.setText(
                                                            "• Còn " + formatted + " phép"));
                                } else {
                                    runOnUiThread(
                                            () ->
                                                    binding.tvRemainingLeavePill.setText(
                                                            "• Quỹ phép năm"));
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull
                                            Call<ApiEnvelope<MobileExtendedApi.UserProfileDetailDto>>
                                                    call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                binding.tvRemainingLeavePill.setText(
                                                        "• Quỹ phép năm"));
                            }
                        });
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
            binding.edtSummary.setText("Đăng ký Tăng ca OT");
            binding.tvReasonLabel.setText("Lý do đăng ký tăng ca");
            binding.btnSubmitRequest.setText("Gửi đơn đăng ký tăng ca");
        } else {
            binding.tvSubTypeLabel.setText("Tiêu đề đơn thôi việc");
            binding.edtSummary.setText("Đơn xin thôi việc");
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
        String summary =
                binding.edtSummary.getText() != null
                        ? binding.edtSummary.getText().toString().trim()
                        : "";
        String reason =
                binding.edtReason.getText() != null
                        ? binding.edtReason.getText().toString().trim()
                        : "";
        String from =
                binding.edtFromDate.getText() != null
                        ? binding.edtFromDate.getText().toString().trim()
                        : "";
        String to =
                binding.edtToDate.getText() != null
                        ? binding.edtToDate.getText().toString().trim()
                        : "";

        if (reason.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập lý do.", Toast.LENGTH_SHORT).show();
            return;
        }
        RequestDateRangeParser.ParsedRange parsedRange;
        try {
            parsedRange = RequestDateRangeParser.parseRange(from, to, ZoneId.systemDefault());
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }

        String dateSuffix =
                parsedRange.fromDate.equals(parsedRange.toDate)
                        ? RequestDateRangeParser.formatDisplay(parsedRange.fromDate)
                        : RequestDateRangeParser.formatDisplay(parsedRange.fromDate)
                                + " – "
                                + RequestDateRangeParser.formatDisplay(parsedRange.toDate);
        String fullSummary = summary + " (" + dateSuffix + ")";
        repository.submitRequest(
                selectedType,
                fullSummary,
                parsedRange.startAtIso,
                parsedRange.endAtIso,
                reason,
                new RequestApprovalRepository.CallbackResult<Slice3Api.HrRequestDto>() {
                    @Override
                    public void onSuccess(Slice3Api.HrRequestDto data) {
                        runOnUiThread(
                                () -> {
                                    Toast.makeText(
                                                    RequestMenuActivity.this,
                                                    "Đã gửi đơn "
                                                            + humanType(data.requestType)
                                                            + " thành công.",
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                    binding.edtReason.setText("");
                                    startActivity(
                                            new Intent(
                                                    RequestMenuActivity.this,
                                                    RequestHistoryActivity.class));
                                });
                    }

                    @Override
                    public void onError(String code, String message) {
                        runOnUiThread(
                                () ->
                                        Toast.makeText(
                                                        RequestMenuActivity.this,
                                                        message,
                                                        Toast.LENGTH_LONG)
                                                .show());
                    }
                });
    }

    public static String humanType(String type) {
        if (type == null) return "Đơn từ";
        switch (type) {
            case "LEAVE":
                return "Nghỉ phép";
            case "OVERTIME":
                return "Tăng ca (OT)";
            case "SHIFT_SWAP":
                return "Đổi ca làm việc";
            case "CORRECTION":
                return "Giải trình công";
            case "RESIGNATION":
                return "Đơn thôi việc";
            default:
                return "Đơn từ";
        }
    }

    public static String humanStatus(String status) {
        if (status == null) return "Chờ duyệt";
        switch (status) {
            case "APPROVED":
                return "Đã duyệt";
            case "REJECTED":
                return "Từ chối";
            case "CANCELLED":
                return "Đã hủy";
            default:
                return "Chờ duyệt";
        }
    }
}
