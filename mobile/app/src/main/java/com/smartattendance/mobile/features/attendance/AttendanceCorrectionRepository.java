package com.smartattendance.mobile.features.attendance;

import androidx.annotation.NonNull;

import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.features.admin.AdminApiErrorParser;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.util.List;

/**
 * Luồng Giải trình / Bổ sung công (Implements: FR-005):
 * - Đăng ký tệp minh chứng qua POST /api/v1/evidence
 * - Gửi đơn giải trình (kèm additionalEvidenceIds và lateSubmissionReason khi quá 48h)
 * - Xem chi tiết đơn (GET /attendance/corrections/{id}) và bổ sung giờ (POST .../supplement)
 */
public class AttendanceCorrectionRepository {

    public interface CorrectionCallback {
        void onSubmitted(Slice3Api.CorrectionSubmissionDto created);

        void onError(String message);
    }

    public interface EvidenceCallback {
        void onRegistered(Slice3Api.EvidenceAttachmentDto attachment);

        void onError(String message);
    }

    public interface DetailCallback {
        void onLoaded(Slice3Api.CorrectionReviewDto detail);

        void onError(String message);
    }

    public interface ActionCallback {
        void onSuccess();

        void onError(String message);
    }

    private final Slice3Api api;

    public AttendanceCorrectionRepository(Slice3Api api) {
        this.api = api;
    }

    public static String validateCorrectionInput(
            String reason, String requestedCheckIn, String requestedCheckOut) {
        if (reason == null || reason.trim().isEmpty()) {
            return "Vui lòng nhập lý do giải trình công.";
        }
        if ((requestedCheckIn == null || requestedCheckIn.trim().isEmpty())
                && (requestedCheckOut == null || requestedCheckOut.trim().isEmpty())) {
            return "Vui lòng chọn ít nhất giờ Check-in hoặc Check-out cần bổ sung.";
        }
        return null;
    }

    public static String validateLateSubmission(
            Integer remainingHoursToAppeal, String lateSubmissionReason) {
        if (remainingHoursToAppeal != null
                && remainingHoursToAppeal <= 0
                && (lateSubmissionReason == null || lateSubmissionReason.trim().isEmpty())) {
            return "Đã quá hạn 48 giờ giải trình. Vui lòng nhập lý do nộp muộn.";
        }
        return null;
    }

    public static String validateSupplementInput(
            String checkIn,
            String checkOut,
            String existingProposedIn,
            String existingProposedOut) {
        boolean hasIn = checkIn != null && !checkIn.trim().isEmpty();
        boolean hasOut = checkOut != null && !checkOut.trim().isEmpty();
        if (!hasIn && !hasOut) {
            return "Vui lòng nhập ít nhất một mốc giờ bổ sung (vào ca hoặc ra ca).";
        }
        if (hasIn && existingProposedIn != null && !existingProposedIn.trim().isEmpty()) {
            return "Đơn đã có giờ vào ca đề nghị, chỉ bổ sung mốc giờ còn thiếu.";
        }
        if (hasOut && existingProposedOut != null && !existingProposedOut.trim().isEmpty()) {
            return "Đơn đã có giờ ra ca đề nghị, chỉ bổ sung mốc giờ còn thiếu.";
        }
        return null;
    }

    public void registerEvidence(
            String mediaType, String fileName, EvidenceCallback callback) {
        if (mediaType == null || mediaType.trim().isEmpty()
                || fileName == null || fileName.trim().isEmpty()) {
            callback.onError("Tệp ảnh minh chứng không hợp lệ.");
            return;
        }
        api.registerEvidence(new Slice3Api.RegisterEvidenceRequest(mediaType.trim(), fileName.trim()))
                .enqueue(
                        new Callback<ApiEnvelope<Slice3Api.EvidenceAttachmentDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<Slice3Api.EvidenceAttachmentDto>> call,
                                    @NonNull
                                            Response<ApiEnvelope<Slice3Api.EvidenceAttachmentDto>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().success
                                        && response.body().data != null) {
                                    callback.onRegistered(response.body().data);
                                } else {
                                    callback.onError(
                                            AdminApiErrorParser.extractMessage(
                                                    response,
                                                    "Không thể đăng ký tệp minh chứng lúc này."));
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<Slice3Api.EvidenceAttachmentDto>> call,
                                    @NonNull Throwable t) {
                                callback.onError("Lỗi kết nối khi tải tệp minh chứng.");
                            }
                        });
    }

    public void submitCorrection(
            String key,
            String shiftId,
            String kind,
            String evidenceId,
            String requestedCheckIn,
            String requestedCheckOut,
            String reason,
            CorrectionCallback callback) {
        submitCorrection(
                key,
                shiftId,
                kind,
                evidenceId,
                null,
                requestedCheckIn,
                requestedCheckOut,
                reason,
                null,
                callback);
    }

    public void submitCorrection(
            String key,
            String shiftId,
            String kind,
            String evidenceId,
            List<String> additionalEvidenceIds,
            String requestedCheckIn,
            String requestedCheckOut,
            String reason,
            String lateSubmissionReason,
            CorrectionCallback callback) {
        String validationError =
                validateCorrectionInput(reason, requestedCheckIn, requestedCheckOut);
        if (validationError != null) {
            callback.onError(validationError);
            return;
        }

        String normalizedLate =
                lateSubmissionReason == null || lateSubmissionReason.trim().isEmpty()
                        ? null
                        : lateSubmissionReason.trim();

        Slice3Api.CorrectionRequest req =
                new Slice3Api.CorrectionRequest(
                        null,
                        shiftId,
                        kind,
                        evidenceId,
                        requestedCheckIn,
                        requestedCheckOut,
                        reason.trim(),
                        additionalEvidenceIds,
                        normalizedLate);
        api.submitCorrection(key, req)
                .enqueue(
                        new Callback<ApiEnvelope<Slice3Api.CorrectionSubmissionDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull
                                            Call<ApiEnvelope<Slice3Api.CorrectionSubmissionDto>>
                                                    call,
                                    @NonNull
                                            Response<ApiEnvelope<Slice3Api.CorrectionSubmissionDto>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().success
                                        && response.body().data != null) {
                                    callback.onSubmitted(response.body().data);
                                } else {
                                    callback.onError(
                                            AdminApiErrorParser.extractMessage(
                                                    response,
                                                    "Không thể gửi giải trình công lúc này. Vui lòng thử lại."));
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull
                                            Call<ApiEnvelope<Slice3Api.CorrectionSubmissionDto>>
                                                    call,
                                    @NonNull Throwable t) {
                                callback.onError(
                                        "Lỗi kết nối khi gửi giải trình công. Vui lòng kiểm tra mạng.");
                            }
                        });
    }

    public void getCorrectionDetail(String correctionId, DetailCallback callback) {
        api.getCorrectionDetail(correctionId)
                .enqueue(
                        new Callback<ApiEnvelope<Slice3Api.CorrectionReviewDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<Slice3Api.CorrectionReviewDto>> call,
                                    @NonNull
                                            Response<ApiEnvelope<Slice3Api.CorrectionReviewDto>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().success
                                        && response.body().data != null) {
                                    callback.onLoaded(response.body().data);
                                } else {
                                    callback.onError(
                                            AdminApiErrorParser.extractMessage(
                                                    response,
                                                    "Không thể tải chi tiết đơn giải trình."));
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<Slice3Api.CorrectionReviewDto>> call,
                                    @NonNull Throwable t) {
                                callback.onError("Lỗi kết nối khi tải chi tiết đơn giải trình.");
                            }
                        });
    }

    public void supplementCorrection(
            String correctionId,
            long expectedVersion,
            String checkIn,
            String checkOut,
            ActionCallback callback) {
        api.supplementCorrection(
                        correctionId,
                        new Slice3Api.CorrectionSupplementRequest(
                                expectedVersion, checkIn, checkOut))
                .enqueue(
                        new Callback<ApiEnvelope<Void>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<Void>> call,
                                    @NonNull Response<ApiEnvelope<Void>> response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().success) {
                                    callback.onSuccess();
                                } else {
                                    callback.onError(
                                            AdminApiErrorParser.extractMessage(
                                                    response,
                                                    "Không thể bổ sung thông tin giải trình lúc này."));
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<Void>> call, @NonNull Throwable t) {
                                callback.onError("Lỗi kết nối khi gửi bổ sung giải trình.");
                            }
                        });
    }
}
