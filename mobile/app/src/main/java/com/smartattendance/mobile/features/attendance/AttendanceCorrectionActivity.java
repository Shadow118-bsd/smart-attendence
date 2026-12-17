package com.smartattendance.mobile.features.attendance;

import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.smartattendance.mobile.core.local.WorkShiftEntity;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.MobileExtendedApi;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityAttendanceCorrectionBinding;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Màn hình 15 / Violation Explanation (Appeal) — Giải trình vi phạm kèm đăng ký ảnh minh chứng
 * thật (POST /api/v1/evidence), lý do nộp muộn 48h, xem chi tiết và bổ sung giờ (M3 bản 11).
 * Implements: FR-005.
 */
public class AttendanceCorrectionActivity extends AppCompatActivity {
    public static final String EXTRA_CORRECTION_ID = "correction_id";

    private ActivityAttendanceCorrectionBinding binding;
    private AttendanceCorrectionRepository repository;
    private SecureSessionManager sessionManager;
    private List<WorkShiftEntity> shifts = Collections.emptyList();
    private final List<MobileExtendedApi.ViolationDto> violations = new ArrayList<>();
    private MobileExtendedApi.ViolationDto activeViolation;

    private String primaryEvidenceId;
    private String primaryEvidenceName;
    private final List<String> additionalEvidenceIds = new ArrayList<>();
    private final List<String> additionalEvidenceNames = new ArrayList<>();
    private boolean pickingAdditional = false;

    private String existingCorrectionId;
    private Slice3Api.CorrectionReviewDto existingReview;

    private static final String[] KINDS = {"EXPIRED_OFFLINE_SYNC", "LOST_PREVIOUS_DEVICE", "OTHER"};
    private final DateTimeFormatter localTime =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")
                    .withResolverStyle(ResolverStyle.STRICT);

    private final ActivityResultLauncher<String> evidencePicker =
            registerForActivityResult(
                    new ActivityResultContracts.GetContent(),
                    uri -> {
                        if (uri != null) {
                            registerPickedEvidence(uri, pickingAdditional);
                        }
                    });

    private String formatSaved(String timestamp) {
        if (timestamp == null || timestamp.trim().isEmpty()) return "";
        try {
            return localTime.format(Instant.parse(timestamp).atZone(ZoneId.systemDefault()));
        } catch (Exception ignored) {
            return "";
        }
    }

    private String instant(EditText field) {
        String value = field.getText() != null ? field.getText().toString().trim() : "";
        return value.isEmpty()
                ? null
                : LocalDateTime.parse(value, localTime)
                        .atZone(ZoneId.systemDefault())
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

        existingCorrectionId = getIntent().getStringExtra(EXTRA_CORRECTION_ID);
        if (existingCorrectionId != null && !existingCorrectionId.trim().isEmpty()) {
            loadExistingCorrectionForSupplement(existingCorrectionId.trim());
            return;
        }

        setupCreateMode();
    }

    private void setupCreateMode() {
        loadViolationHeader();

        AttendanceRepository roster =
                new AttendanceRepository(
                        this,
                        ApiClient.createSlice2Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL),
                        sessionManager);
        roster.syncUpcomingShifts(
                rows ->
                        runOnUiThread(
                                () -> {
                                    shifts = rows != null ? rows : Collections.emptyList();
                                    List<String> labels = new ArrayList<>();
                                    for (WorkShiftEntity row : shifts) {
                                        labels.add(row.title + " • " + formatSaved(row.scheduledStartAt));
                                    }
                                    binding.shift.setAdapter(
                                            new ArrayAdapter<>(
                                                    this,
                                                    android.R.layout.simple_spinner_dropdown_item,
                                                    labels));
                                    selectShiftMatchingViolation();
                                }));
        binding.shift.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    public void onNothingSelected(AdapterView<?> parent) {}

                    public void onItemSelected(
                            AdapterView<?> parent, View view, int position, long id) {
                        if (position < 0 || position >= shifts.size()) return;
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
                new ArrayAdapter<>(
                        this,
                        android.R.layout.simple_spinner_dropdown_item,
                        new String[] {"Quá hạn đồng bộ", "Mất điện thoại cũ", "Lý do khác"}));

        binding.btnPickPrimaryEvidence.setOnClickListener(
                v -> {
                    pickingAdditional = false;
                    evidencePicker.launch("image/*");
                });
        binding.btnPickExtraEvidence.setOnClickListener(
                v -> {
                    pickingAdditional = true;
                    evidencePicker.launch("*/*");
                });

        binding.btnSubmitCorrection.setOnClickListener(v -> submitNewCorrection());
    }

    private void registerPickedEvidence(Uri uri, boolean isAdditional) {
        String mime = getContentResolver().getType(uri);
        if (mime == null || mime.trim().isEmpty()) {
            mime = isAdditional ? "application/octet-stream" : "image/jpeg";
        }
        String fileName = resolveFileName(uri);
        Toast.makeText(this, "Đang đăng ký tệp " + fileName + "...", Toast.LENGTH_SHORT).show();
        repository.registerEvidence(
                mime,
                fileName,
                new AttendanceCorrectionRepository.EvidenceCallback() {
                    @Override
                    public void onRegistered(Slice3Api.EvidenceAttachmentDto attachment) {
                        runOnUiThread(
                                () -> {
                                    if (!isAdditional) {
                                        primaryEvidenceId = attachment.id;
                                        primaryEvidenceName = attachment.fileName;
                                    } else if (!additionalEvidenceIds.contains(attachment.id)) {
                                        additionalEvidenceIds.add(attachment.id);
                                        additionalEvidenceNames.add(attachment.fileName);
                                    }
                                    renderEvidenceSummary();
                                    Toast.makeText(
                                                    AttendanceCorrectionActivity.this,
                                                    "Đã đính kèm: " + attachment.fileName,
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                });
                    }

                    @Override
                    public void onError(String message) {
                        runOnUiThread(
                                () ->
                                        Toast.makeText(
                                                        AttendanceCorrectionActivity.this,
                                                        message,
                                                        Toast.LENGTH_LONG)
                                                .show());
                    }
                });
    }

    private String resolveFileName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (nameIndex >= 0) {
                    String name = cursor.getString(nameIndex);
                    if (name != null && !name.trim().isEmpty()) return name.trim();
                }
            }
        } catch (Exception ignored) {
        }
        return "minh_chung_" + System.currentTimeMillis() + ".jpg";
    }

    private void renderEvidenceSummary() {
        StringBuilder sb = new StringBuilder();
        if (primaryEvidenceName != null) {
            sb.append("Ảnh chính: ").append(primaryEvidenceName);
        }
        if (!additionalEvidenceNames.isEmpty()) {
            if (sb.length() > 0) sb.append("\n");
            sb.append("Tệp bổ trợ (")
                    .append(additionalEvidenceNames.size())
                    .append("): ")
                    .append(String.join(", ", additionalEvidenceNames));
        }
        binding.tvEvidenceSummary.setText(
                sb.length() == 0 ? "Chưa đính kèm tệp minh chứng nào." : sb.toString());
    }

    private void submitNewCorrection() {
        String reason =
                binding.edtReason.getText() != null
                        ? binding.edtReason.getText().toString().trim()
                        : "";
        if (reason.isEmpty()) {
            Toast.makeText(this, "Vui lòng nhập lý do giải trình.", Toast.LENGTH_SHORT).show();
            return;
        }
        int index = binding.shift.getSelectedItemPosition();
        if (index < 0 || index >= shifts.size()) {
            Toast.makeText(this, "Cần chọn ca đã xếp.", Toast.LENGTH_SHORT).show();
            return;
        }
        String in;
        String out;
        String shiftId = shifts.get(index).shiftId;
        String kind = KINDS[binding.kind.getSelectedItemPosition()];
        try {
            in = instant(binding.checkIn);
            out = instant(binding.checkOut);
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            Toast.makeText(
                            this,
                            "Kiểm tra định dạng giờ (yyyy-MM-dd HH:mm).",
                            Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        if ("OTHER".equals(kind) && (primaryEvidenceId == null || primaryEvidenceId.isEmpty())) {
            Toast.makeText(this, "Lý do này cần đính kèm ảnh minh chứng chính.", Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        String lateReason =
                binding.edtLateSubmissionReason.getText() != null
                        ? binding.edtLateSubmissionReason.getText().toString().trim()
                        : "";
        Integer remainingHours =
                activeViolation != null ? activeViolation.remainingHoursToAppeal : null;
        String lateValidation =
                AttendanceCorrectionRepository.validateLateSubmission(remainingHours, lateReason);
        if (lateValidation != null) {
            binding.boxLateSubmission.setVisibility(View.VISIBLE);
            Toast.makeText(this, lateValidation, Toast.LENGTH_LONG).show();
            return;
        }

        List<String> extras =
                additionalEvidenceIds.isEmpty() ? null : new ArrayList<>(additionalEvidenceIds);
        String key =
                UUID.nameUUIDFromBytes(
                                new com.google.gson.Gson()
                                        .toJson(
                                                Arrays.asList(
                                                        shiftId,
                                                        kind,
                                                        in,
                                                        out,
                                                        reason,
                                                        primaryEvidenceId,
                                                        extras,
                                                        lateReason))
                                        .getBytes(StandardCharsets.UTF_8))
                        .toString();
        repository.submitCorrection(
                key,
                shiftId,
                kind,
                primaryEvidenceId,
                extras,
                in,
                out,
                reason,
                lateReason,
                new AttendanceCorrectionRepository.CorrectionCallback() {
                    @Override
                    public void onSubmitted(Slice3Api.CorrectionSubmissionDto created) {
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
                                                        AttendanceCorrectionActivity.this,
                                                        message,
                                                        Toast.LENGTH_LONG)
                                                .show());
                    }
                });
    }

    private void loadExistingCorrectionForSupplement(String correctionId) {
        binding.tvCorrectionHeaderTitle.setText("Bổ sung đơn giải trình");
        binding.shift.setEnabled(false);
        binding.kind.setEnabled(false);
        binding.edtReason.setEnabled(false);
        binding.boxEvidenceSection.setVisibility(View.GONE);
        binding.btnSubmitCorrection.setText("Gửi bổ sung giờ giải trình");

        repository.getCorrectionDetail(
                correctionId,
                new AttendanceCorrectionRepository.DetailCallback() {
                    @Override
                    public void onLoaded(Slice3Api.CorrectionReviewDto detail) {
                        existingReview = detail;
                        runOnUiThread(() -> renderExistingCorrection(detail));
                    }

                    @Override
                    public void onError(String message) {
                        runOnUiThread(
                                () -> {
                                    Toast.makeText(
                                                    AttendanceCorrectionActivity.this,
                                                    message,
                                                    Toast.LENGTH_LONG)
                                            .show();
                                    finish();
                                });
                    }
                });

        binding.btnSubmitCorrection.setOnClickListener(v -> submitSupplement());
    }

    private void renderExistingCorrection(Slice3Api.CorrectionReviewDto d) {
        binding.cardReviewBanner.setVisibility(View.VISIBLE);
        binding.tvReviewStatus.setText(
                d.supplementRequested
                        ? "Quản lý yêu cầu bổ sung mốc giờ còn thiếu"
                        : "Trạng thái đơn: " + d.status);
        String recorded =
                "Giờ ghi nhận: "
                        + (d.recordedCheckIn != null ? formatSaved(d.recordedCheckIn) : "--")
                        + " → "
                        + (d.recordedCheckOut != null ? formatSaved(d.recordedCheckOut) : "--");
        String proposed =
                "Giờ đề nghị: "
                        + (d.proposedCheckIn != null ? formatSaved(d.proposedCheckIn) : "--")
                        + " → "
                        + (d.proposedCheckOut != null ? formatSaved(d.proposedCheckOut) : "--");
        binding.tvReviewDetails.setText(recorded + "\n" + proposed);
        binding.edtReason.setText(d.reason != null ? d.reason : "");
        if (d.proposedCheckIn != null) {
            binding.checkIn.setText(formatSaved(d.proposedCheckIn));
            binding.checkIn.setEnabled(false);
        }
        if (d.proposedCheckOut != null) {
            binding.checkOut.setText(formatSaved(d.proposedCheckOut));
            binding.checkOut.setEnabled(false);
        }
        binding.btnSubmitCorrection.setEnabled(d.supplementRequested);
    }

    private void submitSupplement() {
        if (existingReview == null) return;
        String newIn;
        String newOut;
        try {
            newIn = binding.checkIn.isEnabled() ? instant(binding.checkIn) : null;
            newOut = binding.checkOut.isEnabled() ? instant(binding.checkOut) : null;
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            Toast.makeText(this, "Kiểm tra định dạng giờ (yyyy-MM-dd HH:mm).", Toast.LENGTH_SHORT)
                    .show();
            return;
        }
        String err =
                AttendanceCorrectionRepository.validateSupplementInput(
                        newIn,
                        newOut,
                        existingReview.proposedCheckIn,
                        existingReview.proposedCheckOut);
        if (err != null) {
            Toast.makeText(this, err, Toast.LENGTH_LONG).show();
            return;
        }
        repository.supplementCorrection(
                existingReview.id,
                existingReview.version,
                newIn,
                newOut,
                new AttendanceCorrectionRepository.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        runOnUiThread(
                                () -> {
                                    Toast.makeText(
                                                    AttendanceCorrectionActivity.this,
                                                    "Đã gửi bổ sung thông tin thành công.",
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
                                                        AttendanceCorrectionActivity.this,
                                                        message,
                                                        Toast.LENGTH_LONG)
                                                .show());
                    }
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
                                    violations.clear();
                                    violations.addAll(response.body().data);
                                    runOnUiThread(() -> bindViolations());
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

    private void bindViolations() {
        if (violations.isEmpty()) {
            binding.cardViolationSummary.setVisibility(View.GONE);
            binding.tvAppealDeadlinePill.setVisibility(View.GONE);
            return;
        }
        binding.cardViolationSummary.setVisibility(View.VISIBLE);
        if (violations.size() > 1) {
            List<String> items = new ArrayList<>();
            for (MobileExtendedApi.ViolationDto v : violations) {
                items.add(
                        (v.title != null ? v.title : "Vi phạm")
                                + " • "
                                + (v.shiftDateLabel != null ? v.shiftDateLabel : ""));
            }
            binding.spViolation.setVisibility(View.VISIBLE);
            binding.spViolation.setAdapter(
                    new ArrayAdapter<>(
                            this, android.R.layout.simple_spinner_dropdown_item, items));
            binding.spViolation.setOnItemSelectedListener(
                    new AdapterView.OnItemSelectedListener() {
                        @Override
                        public void onItemSelected(
                                AdapterView<?> parent, View view, int position, long id) {
                            if (position >= 0 && position < violations.size()) {
                                selectViolation(violations.get(position));
                            }
                        }

                        @Override
                        public void onNothingSelected(AdapterView<?> parent) {}
                    });
        } else {
            binding.spViolation.setVisibility(View.GONE);
        }
        selectViolation(violations.get(0));
    }

    private void selectViolation(MobileExtendedApi.ViolationDto v) {
        activeViolation = v;
        binding.tvViolationTitle.setText(v.title != null ? v.title : "Cảnh báo chấm công");
        binding.tvViolationCode.setText(v.code != null ? v.code : "");
        if (v.remainingHoursToAppeal != null) {
            binding.tvAppealDeadlinePill.setVisibility(View.VISIBLE);
            if (v.remainingHoursToAppeal > 0) {
                binding.tvAppealDeadlinePill.setText("• Còn " + v.remainingHoursToAppeal + "h nộp");
                binding.boxLateSubmission.setVisibility(View.GONE);
            } else {
                binding.tvAppealDeadlinePill.setText("• Quá hạn 48h");
                binding.boxLateSubmission.setVisibility(View.VISIBLE);
            }
        } else {
            binding.tvAppealDeadlinePill.setVisibility(View.GONE);
            binding.boxLateSubmission.setVisibility(View.GONE);
        }
        binding.tvViolationDetail.setText(formatViolationDetail(v));
        selectShiftMatchingViolation();
    }

    public static String formatViolationDetail(MobileExtendedApi.ViolationDto v) {
        if (v == null) return "";
        String datePart = v.shiftDateLabel != null ? v.shiftDateLabel : "";
        if (v.awayWindow != null && !v.awayWindow.trim().isEmpty()) {
            String mins = v.awayMinutes != null ? " (" + v.awayMinutes + " phút)" : "";
            return datePart + " • Rời khu vực làm việc: " + v.awayWindow + mins;
        }
        return datePart.isEmpty()
                ? "Cần bổ sung giờ chấm công hoặc giải trình cho ca này."
                : datePart + " • Cần bổ sung giờ chấm công hoặc giải trình.";
    }

    private void selectShiftMatchingViolation() {
        if (activeViolation == null || activeViolation.workShiftId == null || shifts.isEmpty()) {
            return;
        }
        for (int i = 0; i < shifts.size(); i++) {
            if (activeViolation.workShiftId.equals(shifts.get(i).shiftId)) {
                binding.shift.setSelection(i);
                return;
            }
        }
    }
}
