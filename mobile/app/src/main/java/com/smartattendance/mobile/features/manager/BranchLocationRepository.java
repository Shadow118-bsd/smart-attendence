package com.smartattendance.mobile.features.manager;

import androidx.annotation.NonNull;

import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Phục vụ nút Quản lý / Chủ quán đứng tại chi nhánh bấm 1 chạm:
 * "Ghim GPS + Lấy Wi-Fi BSSID hiện tại" -> PUT /api/v1/branches/{branchId}/location-wifi.
 */
public class BranchLocationRepository {

    public interface PinCallback {
        void onPinned(Slice1Api.BranchDto updatedBranch);
        void onError(String message);
    }

    private final Slice1Api api;
    private final SecureSessionManager sessionManager;

    public BranchLocationRepository(Slice1Api api, SecureSessionManager sessionManager) {
        this.api = api;
        this.sessionManager = sessionManager;
    }

    public void pinBranchLocationWifi(String branchId, double lat, double lng, int radiusMeters, List<String> bssids, PinCallback callback) {
        if (!sessionManager.isManagerOrOwner()) {
            callback.onError("Bạn không có quyền quản lý để ghim tọa độ chi nhánh.");
            return;
        }

        Slice1Api.BranchLocationWifiRequest req = new Slice1Api.BranchLocationWifiRequest(lat, lng, radiusMeters, bssids);
        api.updateBranchLocationWifi(branchId, req).enqueue(new Callback<ApiEnvelope<Slice1Api.BranchDto>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<Slice1Api.BranchDto>> call, @NonNull Response<ApiEnvelope<Slice1Api.BranchDto>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().success && response.body().data != null) {
                    Slice1Api.BranchDto updated = response.body().data;
                    java.util.List<Slice1Api.BranchDto> current = new java.util.ArrayList<>(sessionManager.getAssignedBranches());
                    boolean replaced = false;
                    for (int i = 0; i < current.size(); i++) {
                        if (updated.id != null && updated.id.equals(current.get(i).id)) {
                            current.set(i, updated);
                            replaced = true;
                            break;
                        }
                    }
                    if (!replaced) current.add(updated);
                    sessionManager.saveAssignedBranches(current);
                    callback.onPinned(updated);
                } else {
                    callback.onError("Không thể cập nhật vị trí chi nhánh lúc này. Vui lòng thử lại.");
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<Slice1Api.BranchDto>> call, @NonNull Throwable t) {
                callback.onError("Lỗi kết nối khi ghim chi nhánh: " + t.getMessage());
            }
        });
    }
}
