package com.smartattendance.mobile.features.admin;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.AdminPlatformApi;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityAdminAuditLogsBinding;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình xem Nhật ký kiểm toán 6 trường bất biến (BR-006) trực tiếp trên Android.
 */
public class AdminAuditLogsActivity extends AppCompatActivity {

    private ActivityAdminAuditLogsBinding binding;
    private AdminPlatformApi adminApi;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminAuditLogsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        SecureSessionManager sm = new SecureSessionManager(this);
        adminApi = ApiClient.createAdminApi(this, sm, ApiClient.DEFAULT_BASE_URL);

        binding.btnBackAdminAudit.setOnClickListener(v -> finish());
        binding.btnRefreshAudit.setOnClickListener(v -> loadLogs());
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadLogs();
    }

    private void loadLogs() {
        binding.btnRefreshAudit.setEnabled(false);
        binding.btnRefreshAudit.setText("Đang tải...");
        adminApi.getAuditLogs(50)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.AuditLogEntryDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AuditLogEntryDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.AuditLogEntryDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            binding.btnRefreshAudit.setEnabled(true);
                                            binding.btnRefreshAudit.setText("Làm mới");
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                renderLogs(res.body().data);
                                            } else {
                                                Toast.makeText(
                                                                AdminAuditLogsActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể tải nhật ký kiểm toán."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AuditLogEntryDto>>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () -> {
                                            binding.btnRefreshAudit.setEnabled(true);
                                            binding.btnRefreshAudit.setText("Làm mới");
                                            Toast.makeText(
                                                            AdminAuditLogsActivity.this,
                                                            "Lỗi kết nối máy chủ.",
                                                            Toast.LENGTH_SHORT)
                                                    .show();
                                        });
                            }
                        });
    }

    private void renderLogs(List<AdminPlatformApi.AuditLogEntryDto> list) {
        binding.tvAuditCount.setText("Các sự kiện gần đây (" + list.size() + ")");
        binding.containerAuditList.removeAllViews();

        if (list.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("Chưa có sự kiện kiểm toán nào được ghi nhận.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 16, 8, 16);
            binding.containerAuditList.addView(empty);
            return;
        }

        for (AdminPlatformApi.AuditLogEntryDto entry : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card_zinc);
            card.setPadding(34, 26, 34, 26);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 18;
            card.setLayoutParams(lp);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);

            TextView action = new TextView(this);
            action.setText(AdminUxFormatter.formatAuditAction(entry.action));
            action.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            action.setTextSize(14f);
            action.setTypeface(null, android.graphics.Typeface.BOLD);
            action.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(action);

            boolean denied =
                    "DENIED".equalsIgnoreCase(entry.result) || "FAILED".equalsIgnoreCase(entry.result);
            TextView pill = new TextView(this);
            pill.setText(AdminUxFormatter.formatAuditResult(entry.result));
            pill.setTextSize(11f);
            pill.setTypeface(null, android.graphics.Typeface.BOLD);
            pill.setPadding(18, 6, 18, 6);
            pill.setBackgroundResource(denied ? R.drawable.bg_pill_danger : R.drawable.bg_pill_success);
            pill.setTextColor(
                    ContextCompat.getColor(this, denied ? R.color.danger_dark : R.color.success_dark));
            top.addView(pill);
            card.addView(top);

            TextView meta = new TextView(this);
            String resShort =
                    entry.resourceId != null && entry.resourceId.length() > 12
                            ? entry.resourceId.substring(0, 12) + "…"
                            : (entry.resourceId != null ? entry.resourceId : "—");
            meta.setText(
                    AdminUxFormatter.formatIsoToShortVn(entry.createdAt)
                            + "  •  "
                            + AdminUxFormatter.formatResourceType(entry.resourceType)
                            + " (#"
                            + resShort
                            + ")");
            meta.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            meta.setTextSize(12f);
            meta.setPadding(0, 8, 0, 0);
            card.addView(meta);

            binding.containerAuditList.addView(card);
        }
    }
}
