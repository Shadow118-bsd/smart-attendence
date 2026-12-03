package com.smartattendance.mobile.features.manager;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityApprovalListBinding;
import com.smartattendance.mobile.features.requests.RequestApprovalRepository;
import com.smartattendance.mobile.features.requests.RequestMenuActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình 10 / Manager Approvals (RBAC) — nối sang 18 / Approval Detail + Proof Viewer.
 */
public class ApprovalListActivity extends AppCompatActivity {
    private ActivityApprovalListBinding binding;
    private RequestApprovalRepository repository;
    private final List<Slice3Api.HrRequestDto> allPending = new ArrayList<>();
    private String selectedFilter = "ALL";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityApprovalListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackApprovals.setOnClickListener(v -> finish());

        SecureSessionManager sm = new SecureSessionManager(this);
        if (!sm.isManagerOrOwner()) {
            Toast.makeText(this, "Không có quyền phê duyệt.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        repository = new RequestApprovalRepository(ApiClient.createSlice3Api(this, sm, ApiClient.DEFAULT_BASE_URL), sm);

        binding.chipAppAll.setOnClickListener(v -> setFilter("ALL"));
        binding.chipAppLeave.setOnClickListener(v -> setFilter("LEAVE"));
        binding.chipAppOt.setOnClickListener(v -> setFilter("OVERTIME"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadPending();
    }

    private void setFilter(String f) {
        selectedFilter = f;
        styleChip(binding.chipAppAll, "ALL".equals(f));
        styleChip(binding.chipAppLeave, "LEAVE".equals(f));
        styleChip(binding.chipAppOt, "OVERTIME".equals(f));
        renderItems();
    }

    private void styleChip(TextView chip, boolean active) {
        chip.setBackgroundResource(active ? R.drawable.bg_pill_teal_solid : R.drawable.bg_pill_neutral);
        chip.setTextColor(ContextCompat.getColor(this, active ? R.color.white : R.color.text_body));
    }

    private void loadPending() {
        repository.getPendingApprovals(new RequestApprovalRepository.CallbackResult<List<Slice3Api.HrRequestDto>>() {
            @Override
            public void onSuccess(List<Slice3Api.HrRequestDto> data) {
                allPending.clear();
                if (data != null) allPending.addAll(data);
                runOnUiThread(() -> {
                    binding.chipAppAll.setText("Chờ duyệt (" + allPending.size() + ")");
                    renderItems();
                });
            }

            @Override
            public void onError(String code, String message) {
                runOnUiThread(() -> Toast.makeText(ApprovalListActivity.this, message, Toast.LENGTH_LONG).show());
            }
        });
    }

    private void renderItems() {
        binding.containerApprovals.removeAllViews();
        int shown = 0;
        for (Slice3Api.HrRequestDto item : allPending) {
            if (!"ALL".equals(selectedFilter) && !selectedFilter.equals(item.requestType)) continue;
            shown++;
            binding.containerApprovals.addView(buildApprovalCard(item));
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("Không có đơn nào đang chờ duyệt.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 24, 8, 24);
            binding.containerApprovals.addView(empty);
        }
    }

    private View buildApprovalCard(Slice3Api.HrRequestDto item) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(34, 28, 34, 28);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 24;
        card.setLayoutParams(lp);

        // Top row: avatar + name
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView av = new TextView(this);
        av.setText(initials(item.requesterName));
        av.setGravity(Gravity.CENTER);
        av.setBackgroundResource(R.drawable.bg_avatar_teal_soft);
        av.setTextColor(ContextCompat.getColor(this, R.color.primary));
        av.setTextSize(13f);
        av.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(98, 98);
        avLp.rightMargin = 24;
        av.setLayoutParams(avLp);

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.VERTICAL);
        TextView tvName = new TextView(this);
        tvName.setText(item.requesterName != null ? item.requesterName : "Nhân viên");
        tvName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvName.setTextSize(15f);
        tvName.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView tvRole = new TextView(this);
        tvRole.setText(RequestMenuActivity.humanType(item.requestType) + " • Chạm để xem chi tiết");
        tvRole.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvRole.setTextSize(12f);

        meta.addView(tvName);
        meta.addView(tvRole);
        top.addView(av);
        top.addView(meta);
        card.addView(top);

        // Gray Summary Box
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_segmented_container);
        box.setPadding(26, 20, 26, 20);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = 20;
        bLp.bottomMargin = 20;
        box.setLayoutParams(bLp);

        TextView tvSum = new TextView(this);
        tvSum.setText(item.summary);
        tvSum.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tvSum.setTextSize(13f);
        tvSum.setTypeface(null, android.graphics.Typeface.BOLD);

        TextView tvReason = new TextView(this);
        tvReason.setText(item.reason);
        tvReason.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvReason.setTextSize(12f);
        tvReason.setPadding(0, 6, 0, 0);

        box.addView(tvSum);
        box.addView(tvReason);
        card.addView(box);

        // Tap box/header -> 18 Approval Detail + Proof Viewer
        box.setOnClickListener(v -> openDetail(item));
        top.setOnClickListener(v -> openDetail(item));

        // 2 Action Buttons: Từ chối | Phê duyệt
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        TextView btnReject = new TextView(this);
        btnReject.setText("Từ chối");
        btnReject.setGravity(Gravity.CENTER);
        btnReject.setBackgroundResource(R.drawable.bg_btn_danger_soft);
        btnReject.setTextColor(ContextCompat.getColor(this, R.color.danger));
        btnReject.setTextSize(13f);
        btnReject.setTypeface(null, android.graphics.Typeface.BOLD);
        btnReject.setPadding(0, 24, 0, 24);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rLp.rightMargin = 14;
        btnReject.setLayoutParams(rLp);
        btnReject.setOnClickListener(v -> decide(item, "REJECT"));

        TextView btnApprove = new TextView(this);
        btnApprove.setText("Phê duyệt");
        btnApprove.setGravity(Gravity.CENTER);
        btnApprove.setBackgroundResource(R.drawable.bg_logo_teal_solid);
        btnApprove.setTextColor(ContextCompat.getColor(this, R.color.white));
        btnApprove.setTextSize(13f);
        btnApprove.setTypeface(null, android.graphics.Typeface.BOLD);
        btnApprove.setPadding(0, 24, 0, 24);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        aLp.leftMargin = 14;
        btnApprove.setLayoutParams(aLp);
        btnApprove.setOnClickListener(v -> decide(item, "APPROVE"));

        actions.addView(btnReject);
        actions.addView(btnApprove);
        card.addView(actions);
        return card;
    }

    private void openDetail(Slice3Api.HrRequestDto item) {
        Intent i = new Intent(this, ApprovalDetailActivity.class);
        i.putExtra(ApprovalDetailActivity.EXTRA_ID, item.id);
        i.putExtra(ApprovalDetailActivity.EXTRA_VERSION, item.version);
        i.putExtra(ApprovalDetailActivity.EXTRA_REQUESTER, item.requesterName);
        i.putExtra(ApprovalDetailActivity.EXTRA_TYPE, item.requestType);
        i.putExtra(ApprovalDetailActivity.EXTRA_SUMMARY, item.summary);
        i.putExtra(ApprovalDetailActivity.EXTRA_REASON, item.reason);
        startActivity(i);
    }

    private void decide(Slice3Api.HrRequestDto item, String decision) {
        repository.decideApproval(item.id, decision, item.version, "Xử lý trên Mobile",
                new RequestApprovalRepository.CallbackResult<Slice3Api.HrRequestDto>() {
                    @Override
                    public void onSuccess(Slice3Api.HrRequestDto data) {
                        runOnUiThread(() -> {
                            Toast.makeText(ApprovalListActivity.this, "Đã cập nhật: " + RequestMenuActivity.humanStatus(data.status), Toast.LENGTH_SHORT).show();
                            loadPending();
                        });
                    }

                    @Override
                    public void onError(String code, String message) {
                        runOnUiThread(() -> Toast.makeText(ApprovalListActivity.this, message, Toast.LENGTH_LONG).show());
                    }
                });
    }

    private static String initials(String name) {
        if (name == null || name.trim().isEmpty()) return "NV";
        String[] p = name.trim().split("\\s+");
        if (p.length == 1) return p[0].substring(0, Math.min(2, p[0].length())).toUpperCase(Locale.ROOT);
        return ("" + p[p.length - 2].charAt(0) + p[p.length - 1].charAt(0)).toUpperCase(Locale.ROOT);
    }
}
