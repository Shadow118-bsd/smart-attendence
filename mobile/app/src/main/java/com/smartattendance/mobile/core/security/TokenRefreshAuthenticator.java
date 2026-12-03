package com.smartattendance.mobile.core.security;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;

import java.io.IOException;

import okhttp3.Authenticator;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;

/**
 * OkHttp Authenticator tự động refresh JWT khi gặp 401 (EC-03).
 * Có khóa synchronized chống nhiều request gọi refresh cùng lúc và chặn lặp quá 1 lần.
 */
public class TokenRefreshAuthenticator implements Authenticator {
    public static final int MAX_AUTH_RETRIES = 1;

    private final SecureSessionManager sessionManager;
    private final Slice1Api refreshApi;

    public TokenRefreshAuthenticator(SecureSessionManager sessionManager, Slice1Api refreshApi) {
        this.sessionManager = sessionManager;
        this.refreshApi = refreshApi;
    }

    public static boolean shouldAttemptRefresh(int priorRetryCount, String refreshToken) {
        return priorRetryCount < MAX_AUTH_RETRIES && refreshToken != null && !refreshToken.trim().isEmpty();
    }

    @Nullable
    @Override
    public Request authenticate(@Nullable Route route, @NonNull Response response) throws IOException {
        int priorCount = countPriorResponses(response);
        String currentRefresh = sessionManager.getRefreshToken();
        if (!shouldAttemptRefresh(priorCount, currentRefresh)) {
            return null;
        }

        synchronized (this) {
            String latestAccess = sessionManager.getAccessToken();
            String failedAuth = response.request().header("Authorization");
            if (latestAccess != null && failedAuth != null && !failedAuth.equals("Bearer " + latestAccess)) {
                return response.request().newBuilder()
                        .header("Authorization", "Bearer " + latestAccess)
                        .build();
            }

            retrofit2.Response<ApiEnvelope<Slice1Api.RefreshData>> refreshRes =
                    refreshApi.refresh(new Slice1Api.RefreshRequest(currentRefresh)).execute();

            if (refreshRes.isSuccessful() && refreshRes.body() != null && refreshRes.body().success && refreshRes.body().data != null) {
                Slice1Api.RefreshData data = refreshRes.body().data;
                sessionManager.saveTokens(data.accessToken, data.refreshToken);
                return response.request().newBuilder()
                        .header("Authorization", "Bearer " + data.accessToken)
                        .build();
            }

            sessionManager.clearSession();
            return null;
        }
    }

    private int countPriorResponses(Response response) {
        int count = 0;
        Response prior = response.priorResponse();
        while (prior != null) {
            count++;
            prior = prior.priorResponse();
        }
        return count;
    }
}
