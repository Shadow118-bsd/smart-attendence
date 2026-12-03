package com.smartattendance.mobile.features.attendance;

import android.content.Context;

import androidx.annotation.NonNull;

import com.google.gson.Gson;
import com.smartattendance.mobile.core.evidence.FaceBiometricService;
import com.smartattendance.mobile.core.evidence.LocationAntiSpoofService;
import com.smartattendance.mobile.core.evidence.MultiBranchAttendanceVerifier;
import com.smartattendance.mobile.core.evidence.WifiBssidService;
import com.smartattendance.mobile.core.local.AttendanceRecordEntity;
import com.smartattendance.mobile.core.local.PendingEventEntity;
import com.smartattendance.mobile.core.local.SmartAttendanceDao;
import com.smartattendance.mobile.core.local.SmartAttendanceDb;
import com.smartattendance.mobile.core.local.WorkShiftEntity;
import com.smartattendance.mobile.core.monitoring.AttendanceMonitoringService;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.network.Slice2Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.core.sync.OfflineSyncPolicy;
import com.smartattendance.mobile.core.sync.SyncWorker;

import java.text.SimpleDateFormat;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * AttendanceRepository v2:
 * - Sync lịch ca (WorkShift) về Room DB để dùng cả khi offline
 * - Check-in 3 yếu tố đa chi nhánh + Zero-Trash (fail -> xóa ảnh tạm, không ghi rác)
 * - Sinh clientSessionId để Heartbeat/Break/Check-out offline hoạt động liên tục (EC-01)
 * - Hỗ trợ Break (FLEXIBLE_DURATION), TEMP_OUT/TEMP_IN, Check-out (mở khóa ca gãy kế tiếp)
 */
public class AttendanceRepository {

    public interface ActionCallback {
        void onSuccess(String message);
        void onSavedOffline(String message);
        void onError(String message);
    }

    public interface ShiftsCallback {
        void onLoaded(List<WorkShiftEntity> shifts);
    }

    private final Context appContext;
    private final Slice2Api api;
    private final SecureSessionManager sessionManager;
    private final WifiBssidService wifiService;
    private final SmartAttendanceDao dao;
    private final Gson gson = new Gson();

    public AttendanceRepository(Context context, Slice2Api api, SecureSessionManager sessionManager) {
        this.appContext = context.getApplicationContext();
        this.api = api;
        this.sessionManager = sessionManager;
        this.wifiService = new WifiBssidService(this.appContext);
        this.dao = SmartAttendanceDb.getInstance(this.appContext).dao();
    }

    public void syncUpcomingShifts(ShiftsCallback callback) {
        api.getMyUpcomingShifts().enqueue(new Callback<ApiEnvelope<List<Slice2Api.WorkShiftDto>>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<List<Slice2Api.WorkShiftDto>>> call,
                                   @NonNull Response<ApiEnvelope<List<Slice2Api.WorkShiftDto>>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    List<WorkShiftEntity> entities = new ArrayList<>();
                    for (Slice2Api.WorkShiftDto dto : response.body().data) {
                        entities.add(new WorkShiftEntity(
                                dto.id, dto.branchId, dto.title, dto.scheduledStartAt, dto.scheduledEndAt,
                                dto.crossesMidnight, dto.breakPolicy, dto.heartbeatEnabled, dto.status
                        ));
                    }
                    new Thread(() -> {
                        dao.upsertShifts(entities);
                        callback.onLoaded(entities);
                    }).start();
                } else {
                    loadCachedShifts(callback);
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<List<Slice2Api.WorkShiftDto>>> call, @NonNull Throwable t) {
                loadCachedShifts(callback);
            }
        });
    }

    public void loadCachedShifts(ShiftsCallback callback) {
        new Thread(() -> callback.onLoaded(dao.getCachedShifts())).start();
    }

    public void checkIn(WorkShiftEntity shift, LocationAntiSpoofService.LocationSnapshot loc,
                        FaceBiometricService.FaceAnalysisResult face, String tempPhotoPath, ActionCallback callback) {
        String branchId = shift != null ? shift.branchId : null;
        Slice1Api.BranchDto branch = sessionManager.resolveBranch(branchId);
        WifiBssidService.WifiSnapshot wifi = wifiService.collectWifiSnapshot();

        MultiBranchAttendanceVerifier.VerificationResult verify = MultiBranchAttendanceVerifier.verifyForBranch(
                branch,
                false,
                wifi.connected,
                wifi.bssid,
                loc != null ? loc.latitude : null,
                loc != null ? loc.longitude : null,
                loc != null && loc.isMock,
                face != null && face.status == FaceBiometricService.Status.FACE_VERIFIED,
                face != null && face.livenessPassed
        );

        if (!verify.isFullyValid()) {
            FaceBiometricService.deleteTempPhoto(tempPhotoPath);
            callback.onError(humanVerifyError(verify.errorType));
            return;
        }

        String eventId = UUID.randomUUID().toString();
        String clientSessionId = UUID.randomUUID().toString();
        String ts = OffsetDateTime.now().toString();
        String shiftId = shift != null ? shift.shiftId : "free-shift";
        boolean heartbeatEnabled = shift == null || shift.heartbeatEnabled;

        saveLocalRecord(eventId, clientSessionId, shiftId, "CHECK_IN", ts, verify);
        sessionManager.saveActiveShiftSession(null, clientSessionId, branch.id, heartbeatEnabled);

        Slice2Api.CheckInRequest req = new Slice2Api.CheckInRequest(
                eventId, clientSessionId, shiftId, branch.id, ts, false, true, 0.92
        );

        if (!wifiService.isInternetReachable()) {
            enqueueOffline(eventId, clientSessionId, "CHECK_IN", gson.toJson(req), ts);
            AttendanceMonitoringService.startIfEnabled(appContext, heartbeatEnabled);
            callback.onSavedOffline("Đã Check-in Offline (sẽ tự động đồng bộ khi có mạng).");
            return;
        }

        api.checkIn(req).enqueue(new Callback<ApiEnvelope<Slice2Api.CheckInData>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<Slice2Api.CheckInData>> call,
                                   @NonNull Response<ApiEnvelope<Slice2Api.CheckInData>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    sessionManager.updateServerSessionId(response.body().data.sessionId);
                    AttendanceMonitoringService.startIfEnabled(appContext, heartbeatEnabled);
                    callback.onSuccess("Đã điểm danh vào ca thành công.");
                } else if (OfflineSyncPolicy.isRetryableHttpCode(response.code())) {
                    enqueueOffline(eventId, clientSessionId, "CHECK_IN", gson.toJson(req), ts);
                    AttendanceMonitoringService.startIfEnabled(appContext, heartbeatEnabled);
                    callback.onSavedOffline("Đã lưu tạm trên máy và sẽ tự động gửi khi có mạng.");
                } else {
                    sessionManager.clearActiveShiftSession();
                    FaceBiometricService.deleteTempPhoto(tempPhotoPath);
                    callback.onError("Không thể xác thực vào ca. Vui lòng kiểm tra lại vị trí, Wi-Fi và khuôn mặt.");
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<Slice2Api.CheckInData>> call, @NonNull Throwable t) {
                enqueueOffline(eventId, clientSessionId, "CHECK_IN", gson.toJson(req), ts);
                AttendanceMonitoringService.startIfEnabled(appContext, heartbeatEnabled);
                callback.onSavedOffline("Mất kết nối, đã lưu Check-in vào hàng đợi Offline.");
            }
        });
    }

    public void performSessionAction(String actionType, String reason, ActionCallback callback) {
        String eventId = UUID.randomUUID().toString();
        String sessionId = sessionManager.getActiveSessionId();
        String clientSessionId = sessionManager.getActiveClientSessionId();
        String ts = OffsetDateTime.now().toString();

        saveLocalRecord(eventId, clientSessionId, "active", actionType, ts, null);
        if ("CHECK_OUT".equals(actionType)) {
            AttendanceMonitoringService.stopService(appContext);
            sessionManager.clearActiveShiftSession();
        }

        Slice2Api.SessionActionRequest req = new Slice2Api.SessionActionRequest(eventId, sessionId, clientSessionId, ts, reason);
        if (!wifiService.isInternetReachable()) {
            enqueueOffline(eventId, clientSessionId, actionType, gson.toJson(req), ts);
            callback.onSavedOffline("Đã ghi nhận " + InOutHistoryActivity.humanActionLabel(actionType).toLowerCase(Locale.ROOT) + " trên máy.");
            return;
        }

        Call<ApiEnvelope<Slice2Api.SessionStatusData>> call;
        switch (actionType) {
            case "BREAK_START": call = api.startBreak(req); break;
            case "BREAK_END": call = api.endBreak(req); break;
            case "TEMP_OUT": call = api.tempOut(req); break;
            case "TEMP_IN": call = api.tempIn(req); break;
            default: call = api.checkOut(req); break;
        }

        call.enqueue(new Callback<ApiEnvelope<Slice2Api.SessionStatusData>>() {
            @Override
            public void onResponse(@NonNull Call<ApiEnvelope<Slice2Api.SessionStatusData>> c,
                                   @NonNull Response<ApiEnvelope<Slice2Api.SessionStatusData>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    callback.onSuccess(response.body().data.message != null ? response.body().data.message : "Thành công!");
                } else if (OfflineSyncPolicy.isRetryableHttpCode(response.code())) {
                    enqueueOffline(eventId, clientSessionId, actionType, gson.toJson(req), ts);
                    callback.onSavedOffline("Đã lưu tạm để tự động đồng bộ khi có mạng.");
                } else {
                    callback.onError("Không thể thực hiện thao tác lúc này. Vui lòng thử lại.");
                }
            }

            @Override
            public void onFailure(@NonNull Call<ApiEnvelope<Slice2Api.SessionStatusData>> c, @NonNull Throwable t) {
                enqueueOffline(eventId, clientSessionId, actionType, gson.toJson(req), ts);
                callback.onSavedOffline("Mất kết nối, đã lưu tạm trên máy.");
            }
        });
    }

    private String humanVerifyError(MultiBranchAttendanceVerifier.ErrorType type) {
        if (type == null) return "Chưa đạt điều kiện xác thực điểm danh.";
        switch (type) {
            case WIFI_FAILED:
                return "Bạn chưa kết nối đúng mạng Wi-Fi của công ty hoặc quán.";
            case GPS_MOCK_DETECTED:
                return "Phát hiện ứng dụng giả lập vị trí. Vui lòng tắt định vị ảo.";
            case GPS_FAILED:
                return "Vị trí hiện tại đang nằm ngoài phạm vi chi nhánh cho phép.";
            case LIVENESS_FAILED:
                return "Vui lòng nhìn thẳng vào camera và mở mắt khi xác thực.";
            case FACE_FAILED:
                return "Khuôn mặt chưa đạt chuẩn nhận diện. Vui lòng chụp lại.";
            case BRANCH_CONFIG_MISSING:
                return "Chưa có thông tin chi nhánh làm việc. Vui lòng đăng nhập lại.";
            default:
                return "Chưa đạt điều kiện xác thực điểm danh.";
        }
    }

    private void saveLocalRecord(String eventId, String clientSessionId, String shiftId, String type,
                                 String ts, MultiBranchAttendanceVerifier.VerificationResult verify) {
        String dateStr = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date());
        String timeStr = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        new Thread(() -> dao.insertRecord(new AttendanceRecordEntity(
                eventId, clientSessionId, shiftId, type, ts, dateStr, timeStr,
                verify == null || verify.facePassed,
                verify == null || verify.gpsPassed,
                verify == null || verify.wifiPassed
        ))).start();
    }

    private void enqueueOffline(String eventId, String clientSessionId, String type, String json, String ts) {
        new Thread(() -> {
            dao.enqueueEvent(new PendingEventEntity(eventId, clientSessionId, type, json, ts, "PENDING", 0));
            SyncWorker.enqueueNow(appContext);
        }).start();
    }
}
