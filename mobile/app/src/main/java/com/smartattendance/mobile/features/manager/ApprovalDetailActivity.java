package com.smartattendance.mobile.features.manager;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityApprovalDetailBinding;
import com.smartattendance.mobile.features.requests.RequestApprovalRepository;
import com.smartattendance.mobile.features.requests.RequestMenuActivity;

import java.util.Locale;

/**
 * Màn hình 18 / Approval Detail + Proof Viewer (Chi tiết phê duyệt & xem thông tin bằng chứng thật).
 * Implements: FR-005.
 */
public class ApprovalDetailActivity extends AppCompatActivity {
    public static final String EXTRA_ID = "req_id";
    public static final String EXTRA_VERSION = "req_version";
    public static final String EXTRA_REQUESTER = "req_name";
    public static final String EXTRA_TYPE = "req_type";
    public static final String EXTRA_SUMMARY = "req_summary";
    public static final String EXTRA_REASON = "req_reason";
    public static final String EXTRA_PROOF_LABEL = "req_proof_label";

    private ActivityApprovalDetailBinding binding;
    private RequestApprovalRepository repository;
    private String requestId;
    private long version;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityApprovalDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackApprovalDetail.setOnClickListener(v -> finish());

        SecureSessionManager sm = new SecureSessionManager(this);
        repository =
                new RequestApprovalRepository(
                        ApiClient.createSlice3Api(this, sm, ApiClient.DEFAULT_BASE_URL), sm);

        requestId = getIntent().getStringExtra(EXTRA_ID);
        version = getIntent().getLongExtra(EXTRA_VERSION, 0L);
        String requester = getIntent().getStringExtra(EXTRA_REQUESTER);
        String type = getIntent().getStringExtra(EXTRA_TYPE);
        String summary = getIntent().getStringExtra(EXTRA_SUMMARY);
        String reason = getIntent().getStringExtra(EXTRA_REASON);
        String proofLabel = getIntent().getStringExtra(EXTRA_PROOF_LABEL);

        String displayRequester =
                (requester != null && !requester.trim().isEmpty())
                        ? requester.trim()
                        : "Nhân viên";
        binding.tvDetailRequesterName.setText(displayRequester);
        String[] p = displayRequester.split("\\s+");
        String ini =
                p.length >= 2
                        ? ("" + p[p.length - 2].charAt(0) + p[p.length - 1].charAt(0))
                                .toUpperCase(Locale.ROOT)
                        : displayRequester
                                .substring(0, Math.min(2, displayRequester.length()))
                                .toUpperCase(Locale.ROOT);
        binding.tvDetailRequesterInitials.setText(ini);
        binding.tvDetailRequestSubtitle.setText(RequestMenuActivity.humanType(type));
        binding.tvDetailSummaryLine.setText(
                summary != null && !summary.trim().isEmpty()
                        ? summary
                        : "Đơn yêu cầu chờ phê duyệt");
        binding.tvDetailReasonLine.setText(
                "Lý do: "
                        + (reason != null && !reason.trim().isEmpty()
                                ? reason
                                : "Không có ghi chú bổ sung."));

        boolean hasProof = proofLabel != null && !proofLabel.trim().isEmpty();
        binding.tvProofSectionLabel.setVisibility(hasProof ? View.VISIBLE : View.GONE);
        binding.boxProofPreview.setVisibility(hasProof ? View.VISIBLE : View.GONE);
        if (hasProof) {
            binding.tvProofFileName.setText(proofLabel.trim());
            binding.boxProofPreview.setOnClickListener(
                    v ->
                            new AlertDialog.Builder(this)
                                    .setTitle("Minh chứng đính kèm")
                                    .setMessage(
                                            "Tệp đã đăng ký: "
                                                    + proofLabel.trim()
                                                    + "\nMã đơn: "
                                                    + (requestId != null ? requestId : "--"))
                                    .setPositiveButton("Đóng", null)
                                    .show());
        }

        binding.btnDetailReject.setOnClickListener(
                v -> {
                    String comment =
                            binding.edtManagerComment.getText() != null
                                    ? binding.edtManagerComment.getText().toString().trim()
                                    : "";
                    if (comment.isEmpty()) {
                        Toast.makeText(
                                        this,
                                        "Vui lòng nhập ghi chú lý do từ chối.",
                                        Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    submitDecision("REJECT", comment);
                });

        binding.btnDetailApprove.setOnClickListener(
                v -> {
                    String comment =
                            binding.edtManagerComment.getText() != null
                                    ? binding.edtManagerComment.getText().toString().trim()
                                    : "";
                    submitDecision(
                            "APPROVE", comment.isEmpty() ? "Đã phê duyệt & giữ công" : comment);
                });
    }

    private void submitDecision(String decision, String comment) {
        if (requestId == null || requestId.isEmpty()) {
            finish();
            return;
        }
        repository.decideApproval(
                requestId,
                decision,
                version,
                comment,
                new RequestApprovalRepository.CallbackResult<Slice3Api.HrRequestDto>() {
                    @Override
                    public void onSuccess(Slice3Api.HrRequestDto data) {
                        runOnUiThread(
                                () -> {
                                    Toast.makeText(
                                                    ApprovalDetailActivity.this,
                                                    "Đã cập nhật: "
                                                            + RequestMenuActivity.humanStatus(
                                                                    data.status),
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                    finish();
                                });
                    }

                    @Override
                    public void onError(String code, String message) {
                        runOnUiThread(
                                () ->
                                        Toast.makeText(
                                                        ApprovalDetailActivity.this,
                                                        message,
                                                        Toast.LENGTH_LONG)
                                                .show());
                    }
                });
    }
}
