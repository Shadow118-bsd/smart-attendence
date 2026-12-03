package com.smartattendance.mobile.features.payroll;

import androidx.annotation.NonNull;

import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice3Api;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class PayrollRepository {

    public interface ResultCallback<T> {
        void onSuccess(T data);
        void onError(String message);
    }

    private final Slice3Api api;

    public PayrollRepository(Slice3Api api) {
        this.api = api;
    }

    public void getMyTimesheets(ResultCallback<Slice3Api.TimesheetDto> callback) {
        api.getMyTimesheets().enqueue(new Callback<ApiEnvelope<Slice3Api.TimesheetDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<Slice3Api.TimesheetDto>> call,
                                   @NonNull Response<ApiEnvelope<Slice3Api.TimesheetDto>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().success && response.body().data != null) {
                    callback.onSuccess(response.body().data);
                } else {
                    callback.onError("Không thể tải bảng công lúc này. Vui lòng thử lại.");
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<Slice3Api.TimesheetDto>> call, @NonNull Throwable t) {
                callback.onError("Lỗi kết nối: " + t.getMessage());
            }
        });
    }

    public void getMyPayslips(ResultCallback<List<Slice3Api.PayslipDto>> callback) {
        api.getMyPayslips().enqueue(new Callback<ApiEnvelope<List<Slice3Api.PayslipDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<Slice3Api.PayslipDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<Slice3Api.PayslipDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().success && response.body().data != null) {
                    callback.onSuccess(response.body().data);
                } else {
                    callback.onError("Không thể tải phiếu lương lúc này. Vui lòng thử lại.");
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<Slice3Api.PayslipDto>>> call, @NonNull Throwable t) {
                callback.onError("Lỗi kết nối: " + t.getMessage());
            }
        });
    }
}
