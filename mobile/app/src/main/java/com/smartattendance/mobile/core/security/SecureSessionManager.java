package com.smartattendance.mobile.core.security;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import com.google.gson.Gson;
import com.smartattendance.mobile.core.network.Slice2Api;
import com.google.gson.reflect.TypeToken;
import com.smartattendance.mobile.core.network.Slice1Api;

import java.lang.reflect.Type;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Lưu trữ an toàn JWT, Refresh Token, Device ID, Role & cấu hình đa Chi nhánh bằng
 * EncryptedSharedPreferences (AES-256-GCM Keystore) theo BR-002.
 */
public class SecureSessionManager {
    private static final String PREF_FILE = "sa_v2_secure_prefs";
    private static final String KEY_ACCESS_TOKEN = "access_token";
    private static final String KEY_REFRESH_TOKEN = "refresh_token";
    private static final String KEY_DEVICE_ID = "device_id";
    private static final String KEY_USER_ROLE = "user_role";
    private static final String KEY_EMPLOYMENT_TYPE = "employment_type";
    private static final String KEY_USER_NAME = "user_name";
    private static final String KEY_USER_CODE = "user_code";
    private static final String KEY_USER_EMAIL = "user_email";
    private static final String KEY_ORG_TYPE = "org_type";
    private static final String KEY_FACE_ENROLLED = "face_enrolled";
    private static final String KEY_ASSIGNED_BRANCHES = "assigned_branches_json";
    private static final String KEY_ACTIVE_SESSION_ID = "active_session_id";
    private static final String KEY_ACTIVE_CLIENT_SESSION_ID = "active_client_session_id";
    private static final String KEY_ACTIVE_BRANCH_ID = "active_branch_id";
    private static final String KEY_ACTIVE_CHECK_IN = "active_check_in_at";
    private static final String KEY_HEARTBEAT_ENABLED = "active_heartbeat_enabled";
    private static final String KEY_ACTIVE_SESSION_STATUS = "active_session_status";
    private static final String KEY_BREAK_STARTED_AT_MS = "active_break_started_at_ms";

    private final SharedPreferences prefs;
    private final Gson gson = new Gson();

    public SecureSessionManager(Context context) {
        this.prefs = createEncryptedPrefs(context.getApplicationContext());
    }

    private SharedPreferences createEncryptedPrefs(Context appContext) {
        try {
            MasterKey masterKey =
                    new MasterKey.Builder(appContext)
                            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                            .build();
            return EncryptedSharedPreferences.create(
                    appContext,
                    PREF_FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
        } catch (Exception e) {
            throw new IllegalStateException("Không thể khởi tạo EncryptedSharedPreferences", e);
        }
    }

    public String getOrCreateDeviceId() {
        String id = prefs.getString(KEY_DEVICE_ID, null);
        if (id == null || id.isEmpty()) {
            id = UUID.randomUUID().toString();
            prefs.edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }

    public void saveTokens(String accessToken, String refreshToken) {
        prefs.edit()
                .putString(KEY_ACCESS_TOKEN, accessToken)
                .putString(KEY_REFRESH_TOKEN, refreshToken)
                .apply();
    }

    public String getAccessToken() {
        return prefs.getString(KEY_ACCESS_TOKEN, null);
    }

    private org.json.JSONObject claims() throws Exception {
        String[] parts = getAccessToken().split("\\.");
        return new org.json.JSONObject(
                new String(
                        android.util.Base64.decode(parts[1], android.util.Base64.URL_SAFE),
                        java.nio.charset.StandardCharsets.UTF_8));
    }

    public String tenantId() throws Exception {
        org.json.JSONObject c = claims();
        return UUID.fromString(
                        c.has("tenant_id") ? c.getString("tenant_id") : c.getString("tenantId"))
                .toString();
    }

    public String subjectId() throws Exception {
        return UUID.fromString(claims().getString("sub")).toString();
    }

    public String queueOwner() {
        try {
            return java.util
                    .UUID
                    .nameUUIDFromBytes(
                            pendingKey().getBytes(java.nio.charset.StandardCharsets.UTF_8))
                    .toString();
        } catch (Exception unavailable) {
            return null;
        }
    }

    public String pendingKey() throws Exception {
        return "enroll." + tenantId() + "." + subjectId() + "." + getOrCreateDeviceId();
    }

    public String pending(String key) {
        return prefs.getString(key, null);
    }

    public void savePending(String key, String value) {
        if (!prefs.edit().putString(key, value).commit())
            throw new IllegalStateException("Không thể lưu mẫu chờ gửi");
    }

    public String getRefreshToken() {
        return prefs.getString(KEY_REFRESH_TOKEN, null);
    }

    public void saveUserProfile(
            String role, String employmentType, List<Slice1Api.BranchDto> branches) {
        saveUserProfile(role, employmentType, null, branches);
    }

    public void saveUserProfile(
            String role,
            String employmentType,
            String fullName,
            List<Slice1Api.BranchDto> branches) {
        String normalizedRole =
                (role == null || role.trim().isEmpty())
                        ? "EMPLOYEE"
                        : role.trim().toUpperCase(Locale.ROOT);
        String normalizedType =
                (employmentType == null || employmentType.trim().isEmpty())
                        ? "MONTHLY_FIXED"
                        : employmentType.trim().toUpperCase(Locale.ROOT);
        prefs.edit()
                .putString(KEY_USER_ROLE, normalizedRole)
                .putString(KEY_EMPLOYMENT_TYPE, normalizedType)
                .putString(KEY_USER_NAME, fullName != null ? fullName : "")
                .putString(
                        KEY_ASSIGNED_BRANCHES,
                        gson.toJson(branches != null ? branches : Collections.emptyList()))
                .apply();
    }

    public String getUserRole() {
        return prefs.getString(KEY_USER_ROLE, "EMPLOYEE");
    }

    public String getEmploymentType() {
        return prefs.getString(KEY_EMPLOYMENT_TYPE, "MONTHLY_FIXED");
    }

    public String getUserName() {
        return prefs.getString(KEY_USER_NAME, "Nhân viên");
    }

    public void saveUserIdentityMeta(String employeeCode, String email) {
        prefs.edit()
                .putString(KEY_USER_CODE, employeeCode != null ? employeeCode : "")
                .putString(KEY_USER_EMAIL, email != null ? email : "")
                .apply();
    }

    public String getUserCode() {
        return prefs.getString(KEY_USER_CODE, "--");
    }

    public String getUserEmail() {
        return prefs.getString(KEY_USER_EMAIL, "");
    }

    public void saveOrgType(String orgType) {
        String normalized =
                (orgType == null || orgType.trim().isEmpty())
                        ? "HYBRID"
                        : orgType.trim().toUpperCase(Locale.ROOT);
        prefs.edit().putString(KEY_ORG_TYPE, normalized).apply();
    }

    public String getOrgType() {
        return prefs.getString(KEY_ORG_TYPE, "HYBRID");
    }

    public void setFaceEnrolled(boolean enrolled) {
        prefs.edit().putBoolean(KEY_FACE_ENROLLED, enrolled).apply();
    }

    public boolean isFaceEnrolled() {
        return prefs.getBoolean(KEY_FACE_ENROLLED, false);
    }

    public void saveActiveShiftSession(
            String sessionId, String clientSessionId, String branchId, boolean heartbeatEnabled,
            String checkInAt) {
        prefs.edit()
                .putString(KEY_ACTIVE_CHECK_IN, checkInAt)
                .putString(KEY_ACTIVE_SESSION_ID, sessionId)
                .putString(KEY_ACTIVE_CLIENT_SESSION_ID, clientSessionId)
                .putString(KEY_ACTIVE_BRANCH_ID, branchId)
                .putBoolean(KEY_HEARTBEAT_ENABLED, heartbeatEnabled)
                .putString(KEY_ACTIVE_SESSION_STATUS, "PRESENT")
                .remove(KEY_BREAK_STARTED_AT_MS)
                .apply();
    }

    public void updateServerSessionId(String sessionId) {
        prefs.edit().putString(KEY_ACTIVE_SESSION_ID, sessionId).apply();
    }

    public void updateActiveSessionStatus(String status) {
        if (status == null || status.trim().isEmpty()) return;
        SharedPreferences.Editor ed = prefs.edit().putString(KEY_ACTIVE_SESSION_STATUS, status);
        if (!"ON_BREAK".equals(status)) {
            ed.remove(KEY_BREAK_STARTED_AT_MS);
        }
        ed.apply();
    }

    public String getActiveSessionStatus() {
        return prefs.getString(KEY_ACTIVE_SESSION_STATUS, "PRESENT");
    }

    public void setBreakStartedAtMs(long startedAtMs) {
        if (startedAtMs <= 0L) {
            prefs.edit().remove(KEY_BREAK_STARTED_AT_MS).apply();
        } else {
            prefs.edit().putLong(KEY_BREAK_STARTED_AT_MS, startedAtMs).apply();
        }
    }

    public long getBreakStartedAtMs() {
        return prefs.getLong(KEY_BREAK_STARTED_AT_MS, 0L);
    }

    public void saveShiftDetails(Slice2Api.ActiveSession active) {
        if (active.sessionId == null || !active.sessionId.equals(getActiveSessionId())
                || !java.util.Objects.equals(active.clientSessionId, getActiveClientSessionId())
                || !java.util.Objects.equals(active.branchId, getActiveBranchId())) return;
        prefs.edit().putString("shift_details", gson.toJson(active))
                .putBoolean(KEY_HEARTBEAT_ENABLED, active.heartbeatEnabled).apply();
    }

    public Slice2Api.ActiveSession shiftDetails() {
        Slice2Api.ActiveSession data = gson.fromJson(prefs.getString("shift_details", null),
                Slice2Api.ActiveSession.class);
        return data != null && data.sessionId != null && data.sessionId.equals(getActiveSessionId())
                && java.util.Objects.equals(data.clientSessionId, getActiveClientSessionId())
                && java.util.Objects.equals(data.branchId, getActiveBranchId()) ? data : null;
    }

    public void reportPresence(String message) {
        prefs.edit().putString("presence_notice", message)
                .putString("notice_session", getActiveClientSessionId()).apply();
    }

    public String presenceNotice() {
        String client = getActiveClientSessionId();
        return client != null && client.equals(prefs.getString("notice_session", null))
                ? prefs.getString("presence_notice", null) : null;
    }

    public void clearActiveShiftSession() {
        prefs.edit()
                .remove("shift_details").remove("presence_notice").remove("notice_session")
                .remove(KEY_ACTIVE_CHECK_IN)
                .remove(KEY_ACTIVE_SESSION_ID)
                .remove(KEY_ACTIVE_CLIENT_SESSION_ID)
                .remove(KEY_ACTIVE_BRANCH_ID)
                .remove(KEY_HEARTBEAT_ENABLED)
                .remove(KEY_ACTIVE_SESSION_STATUS)
                .remove(KEY_BREAK_STARTED_AT_MS)
                .apply();
    }

    public String getActiveSessionId() {
        return prefs.getString(KEY_ACTIVE_SESSION_ID, null);
    }

    public String getActiveCheckInAt() {
        return prefs.getString(KEY_ACTIVE_CHECK_IN, null);
    }

    public String getActiveClientSessionId() {
        return prefs.getString(KEY_ACTIVE_CLIENT_SESSION_ID, null);
    }

    public String getActiveBranchId() {
        return prefs.getString(KEY_ACTIVE_BRANCH_ID, null);
    }

    public boolean isHeartbeatEnabled() {
        return prefs.getBoolean(KEY_HEARTBEAT_ENABLED, true);
    }

    public Slice1Api.BranchDto resolveBranch(String branchId) {
        List<Slice1Api.BranchDto> list = getAssignedBranches();
        if (list.isEmpty()) return null;
        if (branchId != null) {
            for (Slice1Api.BranchDto b : list) {
                if (branchId.equals(b.id)) return b;
            }
        }
        return list.get(0);
    }

    public List<Slice1Api.BranchDto> getAssignedBranches() {
        String json = prefs.getString(KEY_ASSIGNED_BRANCHES, "[]");
        Type listType = new TypeToken<List<Slice1Api.BranchDto>>() {}.getType();
        List<Slice1Api.BranchDto> list = gson.fromJson(json, listType);
        return list != null ? list : Collections.emptyList();
    }

    public void saveAssignedBranches(List<Slice1Api.BranchDto> branches) {
        prefs.edit()
                .putString(
                        KEY_ASSIGNED_BRANCHES,
                        gson.toJson(branches != null ? branches : Collections.emptyList()))
                .apply();
    }

    public boolean isManagerOrOwner() {
        return canApproveRequests(getUserRole());
    }

    public boolean canAccessAdminHub() {
        return canAccessAdminHub(getUserRole());
    }

    public static boolean canAccessAdminHub(String role) {
        if (role == null) return false;
        String r = role.trim().toUpperCase(Locale.ROOT);
        return "OWNER".equals(r)
                || "ADMIN".equals(r)
                || "HR".equals(r)
                || "ACCOUNTANT".equals(r)
                || "MANAGER".equals(r);
    }

    public static boolean canApproveRequests(String role) {
        if (role == null) return false;
        String r = role.trim().toUpperCase(Locale.ROOT);
        return "OWNER".equals(r) || "ADMIN".equals(r) || "MANAGER".equals(r);
    }

    public static boolean isHourlyShiftWorker(String employmentType) {
        return employmentType != null && "HOURLY_SHIFT".equalsIgnoreCase(employmentType.trim());
    }

    public void clearSession() {
        String deviceId = getOrCreateDeviceId();
        prefs.edit().clear().putString(KEY_DEVICE_ID, deviceId).apply();
    }
}
