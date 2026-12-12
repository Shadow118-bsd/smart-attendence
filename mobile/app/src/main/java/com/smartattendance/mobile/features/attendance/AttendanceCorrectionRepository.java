package com.smartattendance.mobile.features.attendance;

import androidx.annotation.NonNull;

import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice3Api;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Luồng Giải trình / Bổ sung công (FR-005): Phục vụ khi nhân viên quên Check-out (Auto-Close), hết
 * pin hoặc quán mất điện/đổi router.
 */
public class AttendanceCorrectionRepository {

    public interface CorrectionCallback {
        void onSubmitted(Slice3Api.HrRequestDto created);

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

    public void submitCorrection(
            String key,
            String shiftId,
            String kind,
            String evidenceId,
            String requestedCheckIn,
            String requestedCheckOut,
            String reason,
            CorrectionCallback callback) {
        String validationError =
                validateCorrectionInput(reason, requestedCheckIn, requestedCheckOut);
        if (validationError != null) {
            callback.onError(validationError);
            return;
        }

        Slice3Api.CorrectionRequest req =
                new Slice3Api.CorrectionRequest(
                        null,
                        shiftId,
                        kind,
                        evidenceId,
                        requestedCheckIn,
                        requestedCheckOut,
                        reason.trim());
        api.submitCorrection(key, req)
                .enqueue(
                        new Callback<ApiEnvelope<Slice3Api.HrRequestDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<Slice3Api.HrRequestDto>> call,
                                    @NonNull
                                            Response<ApiEnvelope<Slice3Api.HrRequestDto>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().success
                                        && response.body().data != null) {
                                    callback.onSubmitted(response.body().data);
                                } else {
                                    callback.onError(
                                            "Không thể gửi giải trình công lúc này. Vui lòng thử"
                                                    + " lại.");
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<Slice3Api.HrRequestDto>> call,
                                    @NonNull Throwable t) {
                                callback.onError(
                                        "Lỗi kết nối khi gửi giải trình công: " + t.getMessage());
                            }
                        });
    }
}
