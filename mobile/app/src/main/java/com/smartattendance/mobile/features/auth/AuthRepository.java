package com.smartattendance.mobile.features.auth;

import androidx.annotation.NonNull;

import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * AuthRepository v2 (Slice 1) — không còn hardcode DEV_OFFLINE_TOKEN trong app. Gọi trực tiếp
 * /api/v1/auth/login (Backend thật identity_tenant).
 */
public class AuthRepository {

    public interface ResultCallback<T> {
        void onSuccess(T data);

        void onError(String errorCode, String message);
    }

    private final Slice1Api api;
    private final SecureSessionManager sessionManager;

    public AuthRepository(Slice1Api api, SecureSessionManager sessionManager) {
        this.api = api;
        this.sessionManager = sessionManager;
    }

    public void login(String email, String password, ResultCallback<Slice1Api.LoginData> callback) {
        Slice1Api.LoginRequest request = new Slice1Api.LoginRequest(email, password);
        try {
            request.devicePublicKey =
                    com.smartattendance.mobile.core.evidence.SignedFace.publicKey(
                            sessionManager.getOrCreateDeviceId());
        } catch (Exception e) {
            callback.onError("DEVICE_KEY_UNAVAILABLE", "Không thể mở khóa thiết bị.");
            return;
        }
        api.login(request)
                .enqueue(
                        new Callback<ApiEnvelope<Slice1Api.LoginData>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<Slice1Api.LoginData>> call,
                                    @NonNull Response<ApiEnvelope<Slice1Api.LoginData>> response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().success
                                        && response.body().data != null) {
                                    Slice1Api.LoginData data = response.body().data;
                                    sessionManager.saveTokens(data.accessToken, data.refreshToken);
                                    sessionManager.saveOrgType(data.orgType);
                                    if (data.user != null) {
                                        sessionManager.saveUserProfile(
                                                data.user.role,
                                                data.user.employmentType,
                                                data.user.fullName,
                                                data.assignedBranches);
                                        sessionManager.saveUserIdentityMeta(
                                                data.user.employeeCode, data.user.email);
                                    }
                                    callback.onSuccess(data);
                                } else if (response.code() == 401) {
                                    com.smartattendance.mobile.features.admin.AdminApiErrorParser
                                                    .ParsedError
                                            parsed =
                                                    com.smartattendance.mobile.features.admin
                                                            .AdminApiErrorParser.parse(
                                                                    response,
                                                                    "AUTH_FAILED",
                                                                    "Email hoặc mật khẩu chưa đúng. Vui lòng kiểm tra lại.");
                                    callback.onError(parsed.code, parsed.message);
                                } else {
                                    com.smartattendance.mobile.features.admin.AdminApiErrorParser
                                                    .ParsedError
                                            parsed =
                                                    com.smartattendance.mobile.features.admin
                                                            .AdminApiErrorParser.parse(
                                                                    response,
                                                                    "SERVER_ERROR",
                                                                    "Hệ thống đang bận. Vui lòng thử lại sau.");
                                    callback.onError(parsed.code, parsed.message);
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<Slice1Api.LoginData>> call,
                                    @NonNull Throwable t) {
                                callback.onError(
                                        "NETWORK_ERROR",
                                        "Không thể kết nối máy chủ: " + t.getMessage());
                            }
                        });
    }
}
