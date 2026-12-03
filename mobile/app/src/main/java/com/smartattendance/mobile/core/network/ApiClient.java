package com.smartattendance.mobile.core.network;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.core.security.TokenRefreshAuthenticator;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Retrofit Client chuẩn bảo mật (BR-002 / EC-05):
 * - Tắt hoàn toàn log BODY ở bản Release (Level.NONE)
 * - Gắn Authorization Bearer + X-Device-Id tự động
 * - Tự động refresh JWT khi gặp HTTP 401 qua TokenRefreshAuthenticator
 */
public class ApiClient {
    public static final String DEFAULT_BASE_URL = "http://10.0.2.2:8080/api/v1/";

    private static Retrofit buildRetrofit(Context context, SecureSessionManager sessionManager, String baseUrl) {
        String resolvedUrl = baseUrl != null ? baseUrl : DEFAULT_BASE_URL;
        boolean isDebuggable = context != null
                && (context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;

        HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
        logging.setLevel(isDebuggable ? HttpLoggingInterceptor.Level.BODY : HttpLoggingInterceptor.Level.NONE);

        OkHttpClient refreshClient = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build();

        Slice1Api refreshApi = new Retrofit.Builder()
                .baseUrl(resolvedUrl)
                .client(refreshClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(Slice1Api.class);

        OkHttpClient mainClient = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(chain -> {
                    Request.Builder req = chain.request().newBuilder()
                            .header("X-Device-Id", sessionManager.getOrCreateDeviceId());
                    String token = sessionManager.getAccessToken();
                    if (token != null && !token.isEmpty()) {
                        req.header("Authorization", "Bearer " + token);
                    }
                    return chain.proceed(req.build());
                })
                .authenticator(new TokenRefreshAuthenticator(sessionManager, refreshApi))
                .addInterceptor(logging)
                .build();

        return new Retrofit.Builder()
                .baseUrl(resolvedUrl)
                .client(mainClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build();
    }

    public static Slice1Api createSlice1Api(Context context, SecureSessionManager sessionManager, String baseUrl) {
        return buildRetrofit(context, sessionManager, baseUrl).create(Slice1Api.class);
    }

    public static Slice2Api createSlice2Api(Context context, SecureSessionManager sessionManager, String baseUrl) {
        return buildRetrofit(context, sessionManager, baseUrl).create(Slice2Api.class);
    }

    public static Slice3Api createSlice3Api(Context context, SecureSessionManager sessionManager, String baseUrl) {
        return buildRetrofit(context, sessionManager, baseUrl).create(Slice3Api.class);
    }

    public static MobileExtendedApi createExtendedApi(Context context, SecureSessionManager sessionManager, String baseUrl) {
        return buildRetrofit(context, sessionManager, baseUrl).create(MobileExtendedApi.class);
    }
}
