package com.smartattendance.mobile.features.requests;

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
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityRequestHistoryBinding;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình 09 / Request History (Lịch sử đơn từ + Lọc trạng thái + Hủy đơn chờ duyệt).
 */
public class RequestHistoryActivity extends AppCompatActivity {
    private ActivityRequestHistoryBinding binding;
    private Slice3Api slice3Api;
    private final List<Slice3Api.HrRequestDto> allRequests = new ArrayList<>();
    private String filter = "ALL";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRequestHistoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackReqHistory.setOnClickListener(v -> finish());
        SecureSessionManager sm = new SecureSessionManager(this);
        slice3Api = ApiClient.createSlice3Api(this, sm, ApiClient.DEFAULT_BASE_URL);

        binding.chipHistAll.setOnClickListener(v -> { filter = "ALL"; renderList(); });
        binding.chipHistPending.setOnClickListener(v -> { filter = "PENDING"; renderList(); });
        binding.chipHistApproved.setOnClickListener(v -> { filter = "APPROVED"; renderList(); });

        loadHistory();
    }

    private void loadHistory() {
        slice3Api.getMyRequests().enqueue(new Callback<ApiEnvelope<List<Slice3Api.HrRequestDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<Slice3Api.HrRequestDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<Slice3Api.HrRequestDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    allRequests.clear();
                    allRequests.addAll(response.body().data);
                    runOnUiThread(() -> updateChipCountsAndRender());
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<Slice3Api.HrRequestDto>>> call, @NonNull Throwable t) {
                runOnUiThread(() -> Toast.makeText(RequestHistoryActivity.this, "Không tải được lịch sử đơn từ.", Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void updateChipCountsAndRender() {
        int pending = 0, approved = 0;
        for (Slice3Api.HrRequestDto r : allRequests) {
            if ("PENDING".equals(r.status)) pending++;
            else if ("APPROVED".equals(r.status)) approved++;
        }
        binding.chipHistAll.setText("Tất cả (" + allRequests.size() + ")");
        binding.chipHistPending.setText("• Chờ duyệt (" + pending + ")");
        binding.chipHistApproved.setText("• Đã duyệt (" + approved + ")");
        renderList();
    }

    private void renderList() {
        binding.containerRequestHistory.removeAllViews();
        int shown = 0;
        for (Slice3Api.HrRequestDto item : allRequests) {
            if (!"ALL".equals(filter) && !filter.equals(item.status)) continue;
            shown++;
            binding.containerRequestHistory.addView(buildCard(item));
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("Chưa có đơn từ nào trong mục này.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 24, 8, 24);
            binding.containerRequestHistory.addView(empty);
        }
    }

    private View buildCard(Slice3Api.HrRequestDto item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(34, 28, 34, 28);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 22;
        card.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        tvTitle.setText(RequestMenuActivity.humanType(item.requestType));
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvTitle.setTextSize(15f);
        tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);

        boolean isPending = "PENDING".equals(item.status);
        boolean isApproved = "APPROVED".equals(item.status);
        TextView pill = new TextView(this);
        pill.setText("• " + RequestMenuActivity.humanStatus(item.status));
        pill.setBackgroundResource(isApproved ? R.drawable.bg_pill_success : (isPending ? R.drawable.bg_pill_warning : R.drawable.bg_pill_neutral));
        pill.setTextColor(ContextCompat.getColor(this, isApproved ? R.color.success_dark : (isPending ? R.color.warning_dark : R.color.text_body)));
        pill.setTextSize(11f);
        pill.setPadding(22, 8, 22, 8);

        top.addView(tvTitle);
        top.addView(pill);
        card.addView(top);

        TextView tvSummary = new TextView(this);
        tvSummary.setText(item.summary != null ? item.summary : "");
        tvSummary.setTextColor(ContextCompat.getColor(this, R.color.primary));
        tvSummary.setTextSize(13f);
        tvSummary.setTypeface(null, android.graphics.Typeface.BOLD);
        tvSummary.setPadding(0, 10, 0, 6);
        card.addView(tvSummary);

        TextView tvReason = new TextView(this);
        tvReason.setText(item.reason != null ? item.reason : "");
        tvReason.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvReason.setTextSize(12f);
        card.addView(tvReason);

        if (isPending) {
            TextView btnCancel = new TextView(this);
            btnCancel.setText("Hủy đơn này");
            btnCancel.setGravity(Gravity.CENTER);
            btnCancel.setBackgroundResource(R.drawable.bg_btn_danger_soft);
            btnCancel.setTextColor(ContextCompat.getColor(this, R.color.danger));
            btnCancel.setTextSize(13f);
            btnCancel.setTypeface(null, android.graphics.Typeface.BOLD);
            btnCancel.setPadding(0, 22, 0, 22);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cLp.topMargin = 20;
            btnCancel.setLayoutParams(cLp);
            btnCancel.setOnClickListener(v -> cancelRequest(item.id));
            card.addView(btnCancel);
        }
        if ("CORRECTION".equals(item.requestType) && item.id != null && !item.id.trim().isEmpty()) {
            card.setOnClickListener(v -> {
                android.content.Intent i = new android.content.Intent(
                        this,
                        com.smartattendance.mobile.features.attendance.AttendanceCorrectionActivity.class);
                i.putExtra(
                        com.smartattendance.mobile.features.attendance.AttendanceCorrectionActivity.EXTRA_CORRECTION_ID,
                        item.id);
                startActivity(i);
            });
        }
        return card;
    }

    private void cancelRequest(String id) {
        slice3Api.cancelRequest(id).enqueue(new Callback<ApiEnvelope<Slice3Api.HrRequestDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<Slice3Api.HrRequestDto>> call,
                                   @NonNull Response<ApiEnvelope<Slice3Api.HrRequestDto>> response) {
                runOnUiThread(() -> {
                    Toast.makeText(RequestHistoryActivity.this, "Đã hủy đơn thành công.", Toast.LENGTH_SHORT).show();
                    loadHistory();
                });
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<Slice3Api.HrRequestDto>> call, @NonNull Throwable t) {
                runOnUiThread(() -> Toast.makeText(RequestHistoryActivity.this, "Không thể hủy đơn lúc này.", Toast.LENGTH_SHORT).show());
            }
        });
    }
}
