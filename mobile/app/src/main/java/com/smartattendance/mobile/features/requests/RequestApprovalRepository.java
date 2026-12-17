package com.smartattendance.mobile.features.requests;

import androidx.annotation.NonNull;

import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice3Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Điều phối Đơn từ (LEAVE, OVERTIME, SHIFT_SWAP) và Phê duyệt (RBAC + Optimistic Locking).
 * Đã hợp nhất gọn, không còn LeaveActivity trùng lặp như v1.
 */
public class RequestApprovalRepository {

    public interface CallbackResult<T> {
        void onSuccess(T data);
        void onError(String code, String message);
    }

    private final Slice3Api api;
    private final SecureSessionManager sessionManager;

    public RequestApprovalRepository(Slice3Api api, SecureSessionManager sessionManager) {
        this.api = api;
        this.sessionManager = sessionManager;
    }

    public void submitRequest(String requestType, String summary, String startAt, String endAt, String reason,
                              CallbackResult<Slice3Api.HrRequestDto> callback) {
        if (reason == null || reason.trim().isEmpty()) {
            callback.onError("INVALID_INPUT", "Vui lòng nhập lý do đơn.");
            return;
        }
        api.submitRequest(new Slice3Api.SubmitRequest(requestType, summary, startAt, endAt, reason.trim()))
                .enqueue(wrapSingle(callback));
    }

    public void getMyRequests(CallbackResult<List<Slice3Api.HrRequestDto>> callback) {
        api.getMyRequests().enqueue(wrapList(callback));
    }

    public void getPendingApprovals(CallbackResult<List<Slice3Api.HrRequestDto>> callback) {
        if (!sessionManager.isManagerOrOwner()) {
            callback.onError("FORBIDDEN", "Tài khoản nhân viên không có quyền xem hàng chờ phê duyệt.");
            return;
        }
        api.getPendingApprovals().enqueue(wrapList(callback));
    }

    public void decideApproval(String requestId, String decision, long expectedVersion, String comment,
                               CallbackResult<Slice3Api.HrRequestDto> callback) {
        if (!sessionManager.isManagerOrOwner()) {
            callback.onError("FORBIDDEN", "Chỉ MANAGER/OWNER mới có quyền duyệt hoặc từ chối đơn.");
            return;
        }
        api.decideApproval(requestId, new Slice3Api.ApprovalDecisionRequest(decision, expectedVersion, comment))
                .enqueue(new Callback<ApiEnvelope<Slice3Api.HrRequestDto>>() {
                    @Override
                    public void onResponse(@NonNull Call<ApiEnvelope<Slice3Api.HrRequestDto>> call,
                                           @NonNull Response<ApiEnvelope<Slice3Api.HrRequestDto>> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().success && response.body().data != null) {
                            callback.onSuccess(response.body().data);
                        } else if (response.code() == 409) {
                            callback.onError("OPTIMISTIC_LOCK_CONFLICT", "Đơn vừa được người khác xử lý. Vui lòng tải lại danh sách.");
                        } else {
                            com.smartattendance.mobile.features.admin.AdminApiErrorParser.ParsedError err =
                                    com.smartattendance.mobile.features.admin.AdminApiErrorParser.parse(
                                            response, "REQUEST_FAILED", "Không thể xử lý yêu cầu lúc này. Vui lòng thử lại.");
                            callback.onError(err.code, err.message);
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<ApiEnvelope<Slice3Api.HrRequestDto>> call, @NonNull Throwable t) {
                        callback.onError("NETWORK_ERROR", "Lỗi mạng: " + t.getMessage());
                    }
                });
    }

    private Callback<ApiEnvelope<Slice3Api.HrRequestDto>> wrapSingle(CallbackResult<Slice3Api.HrRequestDto> callback) {
        return new Callback<ApiEnvelope<Slice3Api.HrRequestDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<Slice3Api.HrRequestDto>> call,
                                   @NonNull Response<ApiEnvelope<Slice3Api.HrRequestDto>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().success && response.body().data != null) {
                    callback.onSuccess(response.body().data);
                } else {
                    com.smartattendance.mobile.features.admin.AdminApiErrorParser.ParsedError err =
                            com.smartattendance.mobile.features.admin.AdminApiErrorParser.parse(
                                    response, "REQUEST_FAILED", "Gửi đơn thất bại. Vui lòng thử lại.");
                    callback.onError(err.code, err.message);
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<Slice3Api.HrRequestDto>> call, @NonNull Throwable t) {
                callback.onError("NETWORK_ERROR", "Lỗi mạng: " + t.getMessage());
            }
        };
    }

    private Callback<ApiEnvelope<List<Slice3Api.HrRequestDto>>> wrapList(CallbackResult<List<Slice3Api.HrRequestDto>> callback) {
        return new Callback<ApiEnvelope<List<Slice3Api.HrRequestDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<Slice3Api.HrRequestDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<Slice3Api.HrRequestDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().success && response.body().data != null) {
                    callback.onSuccess(response.body().data);
                } else {
                    com.smartattendance.mobile.features.admin.AdminApiErrorParser.ParsedError err =
                            com.smartattendance.mobile.features.admin.AdminApiErrorParser.parse(
                                    response, "LOAD_FAILED", "Không tải được danh sách lúc này. Vui lòng thử lại.");
                    callback.onError(err.code, err.message);
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<Slice3Api.HrRequestDto>>> call, @NonNull Throwable t) {
                callback.onError("NETWORK_ERROR", "Lỗi mạng: " + t.getMessage());
            }
        };
    }
}
