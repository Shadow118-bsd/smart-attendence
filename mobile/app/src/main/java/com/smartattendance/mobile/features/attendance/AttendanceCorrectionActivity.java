package com.smartattendance.mobile.features.attendance;

import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityAttendanceCorrectionBinding;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.util.List;

/** Màn hình 15 / Violation Explanation (Appeal) — Giải trình vi phạm kèm ảnh minh chứng. */
public class AttendanceCorrectionActivity extends AppCompatActivity {
    private ActivityAttendanceCorrectionBinding binding;
    private AttendanceCorrectionRepository repository;
    private SecureSessionManager sessionManager;
    private List<com.smartattendance.mobile.core.local.WorkShiftEntity> shifts =
            java.util.Collections.emptyList();
    private static final String[] KINDS = {"EXPIRED_OFFLINE_SYNC", "LOST_PREVIOUS_DEVICE", "OTHER"};
    private final java.time.format.DateTimeFormatter localTime =
            java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    private String formatSaved(String timestamp) {
        return timestamp == null
                ? ""
                : localTime.format(
                        java.time.Instant.parse(timestamp)
                                .atZone(java.time.ZoneId.systemDefault()));
    }

    private String instant(android.widget.EditText field) {
        String value = field.getText().toString().trim();
        return value.isEmpty()
                ? null
                : java.time.LocalDateTime.parse(value, localTime)
                        .atZone(java.time.ZoneId.systemDefault())
                        .toInstant()
                        .toString();
    }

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

        var roster =
                new AttendanceRepository(
                        this,
                        ApiClient.createSlice2Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL),
                        sessionManager);
        roster.syncUpcomingShifts(
                rows ->
                        runOnUiThread(
                                () -> {
                                    shifts = rows;
                                    java.util.List<String> labels = new java.util.ArrayList<>();
                                    for (var row : rows)
                                        labels.add(row.title + " • " + row.scheduledStartAt);
                                    binding.shift.setAdapter(
                                            new android.widget.ArrayAdapter<>(
                                                    this,
                                                    android.R.layout.simple_spinner_dropdown_item,
                                                    labels));
                                }));
        binding.shift.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {}

                    public void onItemSelected(
                            android.widget.AdapterView<?> parent,
                            android.view.View view,
                            int position,
                            long id) {
                        if (position >= shifts.size()) return;
                        String shiftId = shifts.get(position).shiftId;
                        try {
                            String scope = sessionManager.pendingKey() + ".shift." + shiftId;
                            binding.checkIn.setText(
                                    formatSaved(sessionManager.pending(scope + ".in")));
                            binding.checkOut.setText(
                                    formatSaved(sessionManager.pending(scope + ".out")));
                        } catch (Exception e) {
                            binding.checkIn.setText("");
                            binding.checkOut.setText("");
                        }
                    }
                });
        binding.kind.setAdapter(
                new android.widget.ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        new String[] {"Quá hạn đồng bộ", "Mất điện thoại cũ", "Lý do khác"}));

        binding.btnSubmitCorrection.setOnClickListener(
                v -> {
                    String reason =
                            binding.edtReason.getText() != null
                                    ? binding.edtReason.getText().toString().trim()
                                    : "";
                    if (reason.isEmpty()) {
                        Toast.makeText(this, "Vui lòng nhập lý do giải trình.", Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    int index = binding.shift.getSelectedItemPosition();
                    if (index < 0 || index >= shifts.size()) {
                        Toast.makeText(this, "Cần chọn ca đã xếp.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String in, out, evidence = binding.evidenceId.getText().toString().trim();
                    String shiftId = shifts.get(index).shiftId;
                    String kind = KINDS[binding.kind.getSelectedItemPosition()];
                    try {
                        in = instant(binding.checkIn);
                        out = instant(binding.checkOut);
                        if (!evidence.isEmpty()) java.util.UUID.fromString(evidence);
                    } catch (IllegalArgumentException | java.time.DateTimeException e) {
                        Toast.makeText(
                                        this,
                                        "Kiểm tra định dạng giờ và mã minh chứng.",
                                        Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    if (kind.equals("OTHER") && evidence.isEmpty()) {
                        Toast.makeText(this, "Lý do này cần minh chứng.", Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    String key =
                            java.util
                                    .UUID
                                    .nameUUIDFromBytes(
                                            new com.google.gson.Gson()
                                                    .toJson(
                                                            java.util.Arrays.asList(
                                                                    shiftId, kind, in, out, reason,
                                                                    evidence))
                                                    .getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8))
                                    .toString();
                    repository.submitCorrection(
                            key,
                            shiftId,
                            kind,
                            evidence.isEmpty() ? null : evidence,
                            in,
                            out,
                            reason,
                            new AttendanceCorrectionRepository.CorrectionCallback() {
                                @Override
                                public void onSubmitted(Slice3Api.HrRequestDto created) {
                                    runOnUiThread(
                                            () -> {
                                                Toast.makeText(
                                                                AttendanceCorrectionActivity.this,
                                                                "Đã gửi đơn giải trình thành công.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                                finish();
                                            });
                                }

                                @Override
                                public void onError(String message) {
                                    runOnUiThread(
                                            () ->
                                                    Toast.makeText(
                                                                    AttendanceCorrectionActivity
                                                                            .this,
                                                                    message,
                                                                    Toast.LENGTH_LONG)
                                                            .show());
                                }
                            });
                });
    }

    private void loadViolationHeader() {
        MobileExtendedApi extApi =
                ApiClient.createExtendedApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        extApi.getViolations()
                .enqueue(
                        new Callback<ApiEnvelope<List<MobileExtendedApi.ViolationDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull
                                            Call<ApiEnvelope<List<MobileExtendedApi.ViolationDto>>>
                                                    call,
                                    @NonNull
                                            Response<
                                                            ApiEnvelope<
                                                                    List<
                                                                            MobileExtendedApi
                                                                                    .ViolationDto>>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().data != null
                                        && !response.body().data.isEmpty()) {
                                    MobileExtendedApi.ViolationDto v = response.body().data.get(0);
                                    runOnUiThread(
                                            () -> {
                                                binding.tvViolationTitle.setText(v.title);
                                                binding.tvViolationCode.setText(v.code);
                                                binding.tvAppealDeadlinePill.setText(
                                                        "• Còn "
                                                                + v.remainingHoursToAppeal
                                                                + "h nộp");
                                                binding.tvViolationDetail.setText(
                                                        v.shiftDateLabel
                                                                + " • Rời khu vực làm việc từ "
                                                                + v.awayWindow
                                                                + " ("
                                                                + v.awayMinutes
                                                                + " phút) khi chưa báo ra ngoài"
                                                                + " tạm.");
                                            });
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull
                                            Call<ApiEnvelope<List<MobileExtendedApi.ViolationDto>>>
                                                    call,
                                    @NonNull Throwable t) {}
                        });
    }
}
