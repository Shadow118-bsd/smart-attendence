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
import com.smartattendance.mobile.core.sync.SyncWorker;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * AttendanceRepository v2: - Sync lịch ca (WorkShift) về Room DB để dùng cả khi offline - Check-in
 * 3 yếu tố đa chi nhánh + Zero-Trash (fail -> xóa ảnh tạm, không ghi rác) - Sinh clientSessionId để
 * Heartbeat/Break/Check-out offline hoạt động liên tục (EC-01) - Hỗ trợ Break (FLEXIBLE_DURATION),
 * TEMP_OUT/TEMP_IN, Check-out (mở khóa ca gãy kế tiếp)
 */
public class AttendanceRepository {

    public interface ActionCallback {
        void onSuccess(String message);

        default void onPendingReview(String message) {
            onSuccess(message);
        }

        void onSavedOffline(String message);

        void onError(String message);

        default void onFaceMismatch() {
            onError("Khuôn mặt chưa khớp. Hãy thử lại ở nơi đủ sáng.");
        }
    }

    public interface ShiftsCallback {
        void onLoaded(List<WorkShiftEntity> shifts);
    }

    public androidx.lifecycle.LiveData<Integer> observeQueueChanges() {
        return dao.observeQueueChanges();
    }

    private final Context appContext;
    private final Slice2Api api;
    private final SecureSessionManager sessionManager;
    private final WifiBssidService wifiService;
    private final SmartAttendanceDao dao;
    private final CheckoutQueue checkouts;
    private final Gson gson = new Gson();

    public AttendanceRepository(
            Context context, Slice2Api api, SecureSessionManager sessionManager) {
        this.appContext = context.getApplicationContext();
        this.api = api;
        this.sessionManager = sessionManager;
        this.wifiService = new WifiBssidService(this.appContext);
        this.dao = SmartAttendanceDb.getInstance(this.appContext).dao();
        this.checkouts = new CheckoutQueue(this.appContext, SmartAttendanceDb.getInstance(this.appContext));
    }

    public enum CheckoutState { READY, WAITING, UNAVAILABLE }

    public void checkCheckout(java.util.function.Consumer<CheckoutState> callback) {
        String owner = sessionManager.queueOwner();
        var selected = CheckOutSession.current(sessionManager);
        var main = new android.os.Handler(android.os.Looper.getMainLooper());
        SmartAttendanceDb.getInstance(appContext).getQueryExecutor().execute(() -> {
            try {
                boolean pending = checkouts.pending(owner, selected.serverId(), selected.clientId());
                main.post(() -> {
                    if (owner == null || !owner.equals(sessionManager.queueOwner())
                            || !selected.matches(CheckOutSession.current(sessionManager))) {
                        callback.accept(CheckoutState.UNAVAILABLE);
                    } else callback.accept(pending ? CheckoutState.WAITING : CheckoutState.READY);
                });
            } catch (Exception unreadable) {
                main.post(() -> callback.accept(CheckoutState.UNAVAILABLE));
            }
        });
    }

    // Implements: FR-004 / BR-005. Read the pending action for this account and session only.
    void checkTemporary(java.util.function.Consumer<String> callback) {
        String owner = sessionManager.queueOwner();
        var selected = CheckOutSession.current(sessionManager);
        var main = new android.os.Handler(android.os.Looper.getMainLooper());
        SmartAttendanceDb.getInstance(appContext).getQueryExecutor().execute(() -> {
            try {
                String pending = checkouts.latest(owner, selected.serverId(), selected.clientId(), false);
                main.post(() -> callback.accept(owner != null && owner.equals(sessionManager.queueOwner())
                        && selected.matches(CheckOutSession.current(sessionManager)) ? pending : "UNAVAILABLE"));
            } catch (Exception unreadable) {
                main.post(() -> callback.accept("UNAVAILABLE"));
            }
        });
    }

    public void syncUpcomingShifts(ShiftsCallback callback) {
        api.getMyUpcomingShifts()
                .enqueue(
                        new Callback<ApiEnvelope<List<Slice2Api.WorkShiftDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<Slice2Api.WorkShiftDto>>> call,
                                    @NonNull
                                            Response<ApiEnvelope<List<Slice2Api.WorkShiftDto>>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().data != null) {
                                    List<WorkShiftEntity> entities = new ArrayList<>();
                                    for (Slice2Api.WorkShiftDto dto : response.body().data) {
                                        entities.add(
                                                new WorkShiftEntity(
                                                        dto.id,
                                                        dto.branchId,
                                                        dto.title,
                                                        dto.scheduledStartAt,
                                                        dto.scheduledEndAt,
                                                        dto.crossesMidnight,
                                                        dto.breakPolicy,
                                                        dto.heartbeatEnabled,
                                                        dto.status));
                                    }
                                    new Thread(
                                                    () -> {
                                                        dao.upsertShifts(entities);
                                                        callback.onLoaded(entities);
                                                    })
                                            .start();
                                } else {
                                    loadCachedShifts(callback);
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<Slice2Api.WorkShiftDto>>> call,
                                    @NonNull Throwable t) {
                                loadCachedShifts(callback);
                            }
                        });
    }

    public void loadCachedShifts(ShiftsCallback callback) {
        new Thread(() -> callback.onLoaded(dao.getCachedShifts())).start();
    }

    public void checkIn(
            WorkShiftEntity shift,
            LocationAntiSpoofService.LocationSnapshot loc,
            FaceBiometricService.FaceAnalysisResult face,
            String tempPhotoPath,
            ActionCallback callback) {
        String rejection = CheckInWindow.rejection(appContext, shift, face == null ? null : face.capturedAt);
        if (rejection != null) {
            FaceBiometricService.deleteTempPhoto(tempPhotoPath);
            callback.onError(rejection);
            return;
        }
        Slice1Api.BranchDto branch = sessionManager.resolveBranch(shift.branchId);
        WifiBssidService.WifiSnapshot wifi = wifiService.collectWifiSnapshot();

        MultiBranchAttendanceVerifier.VerificationResult verify =
                MultiBranchAttendanceVerifier.verifyForBranch(
                        branch,
                        false,
                        wifi.connected,
                        wifi.bssid,
                        loc != null ? loc.latitude : null,
                        loc != null ? loc.longitude : null,
                        loc != null && loc.isMock,
                        face != null && face.status == FaceBiometricService.Status.FACE_VERIFIED,
                        face != null && face.livenessPassed);

        if (!verify.isFullyValid()) {
            FaceBiometricService.deleteTempPhoto(tempPhotoPath);
            callback.onError(humanVerifyError(verify.errorType));
            return;
        }

        String eventId = UUID.randomUUID().toString();
        String clientSessionId = UUID.randomUUID().toString();
        String ts = face.capturedAt.toString();
        String shiftId = shift.shiftId;

        if (branch == null || !branch.id.equals(shift.branchId)) {
            callback.onError("Cần chọn ca đã xếp.");
            return;
        }
        Slice2Api.CheckInRequest req =
                new Slice2Api.CheckInRequest(eventId, clientSessionId, shiftId, branch.id, ts);
        try {
            req.face =
                    com.smartattendance.mobile.core.evidence.SignedFace.sign(
                            sessionManager, "CHECK_IN", eventId, face);
            String scope = sessionManager.pendingKey();
            sessionManager.savePending(scope + ".session." + clientSessionId, shiftId);
            sessionManager.savePending(scope + ".shift." + shiftId + ".in", ts);
        } catch (Exception e) {
            callback.onError("Chưa thể ký bằng chứng cho tài khoản và thiết bị này.");
            return;
        }
        req.wifi = new Slice2Api.Wifi(wifi.bssid);
        req.location = new Slice2Api.Gps(loc.latitude, loc.longitude, loc.isMock);
        var record = localRecord(eventId, clientSessionId, shiftId, "CHECK_IN", ts, verify);
        sessionManager.saveActiveShiftSession(null, clientSessionId, branch.id, shift.heartbeatEnabled, ts);

        submitEvent(record, gson.toJson(req), null, sessionManager.queueOwner(), callback);
    }

    public void performSessionAction(String actionType, String reason, ActionCallback callback) {
        performSessionAction(actionType, reason, null, null, callback);
    }

    public void performSessionAction(
            String actionType,
            String reason,
            FaceBiometricService.FaceAnalysisResult face,
            LocationAntiSpoofService.LocationSnapshot loc,
            ActionCallback callback) {
        performSessionAction(actionType, reason, face, loc, CheckOutSession.current(sessionManager),
                sessionManager.queueOwner(), callback);
    }

    void performSessionAction(String actionType, String reason, FaceBiometricService.FaceAnalysisResult face,
            LocationAntiSpoofService.LocationSnapshot loc, CheckOutSession selected, String owner,
            ActionCallback callback) {
        boolean temporary = "TEMP_OUT".equals(actionType) || "TEMP_IN".equals(actionType);
        if (temporary && (!AttendanceScanMode.valueOf(actionType).validReason(reason)
                || owner == null || !owner.equals(sessionManager.queueOwner())
                || !selected.matches(CheckOutSession.current(sessionManager)))) {
            callback.onError(appContext.getString(com.smartattendance.mobile.R.string.temp_unavailable));
            return;
        }
        String eventId = UUID.randomUUID().toString();
        String sessionId = selected.serverId();
        String clientSessionId = selected.clientId();
        String ts = face == null ? Instant.now().truncatedTo(ChronoUnit.MILLIS).toString() : face.capturedAt.toString();

        Slice2Api.SessionActionRequest req =
                new Slice2Api.SessionActionRequest(eventId, sessionId, clientSessionId, ts, reason);
        if ("CHECK_OUT".equals(actionType)
                || "TEMP_IN".equals(actionType)
                || "TEMP_OUT".equals(actionType)) {
            try {
                req.face =
                        com.smartattendance.mobile.core.evidence.SignedFace.sign(
                                sessionManager, actionType, eventId, face);
            } catch (Exception e) {
                callback.onError("Cần lượt quét mới trên thiết bị đã liên kết.");
                return;
            }
            if (!"TEMP_OUT".equals(actionType)) {
                var wifi = wifiService.collectWifiSnapshot();
                String branchId = sessionManager.getActiveBranchId();
                var branch = sessionManager.resolveBranch(branchId);
                if (branchId == null
                        || branch == null
                        || !branchId.equals(branch.id)
                        || loc == null
                        || !MultiBranchAttendanceVerifier.verifyForBranch(
                                        branch,
                                        false,
                                        wifi.connected,
                                        wifi.bssid,
                                        loc.latitude,
                                        loc.longitude,
                                        loc.isMock,
                                        true,
                                        true)
                                .isFullyValid()) {
                    callback.onError(
                            "Kiểm tra GPS và Wi-Fi tại chi nhánh vào ca hoặc gửi Giải trình / Bổ"
                                    + " sung công.");
                    return;
                }
                req.wifi = new Slice2Api.Wifi(wifi.bssid);
                req.location = new Slice2Api.Gps(loc.latitude, loc.longitude, loc.isMock);
            }
        }
        var record = localRecord(eventId, clientSessionId, "active", actionType, ts, null);
        submitEvent(record, gson.toJson(req), selected, owner, callback);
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

    private AttendanceRecordEntity localRecord(
            String eventId,
            String clientSessionId,
            String shiftId,
            String type,
            String ts,
            MultiBranchAttendanceVerifier.VerificationResult verify) {
        String dateStr = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date());
        String timeStr = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        return new AttendanceRecordEntity(eventId, clientSessionId, shiftId, type, ts,
                dateStr, timeStr, verify == null || verify.facePassed,
                verify == null || verify.gpsPassed, verify == null || verify.wifiPassed);
    }

    private void submitEvent(
            AttendanceRecordEntity record,
            String json,
            CheckOutSession selected,
            String owner,
            ActionCallback callback) {
        String serverId = selected == null ? null : selected.serverId();
        String eventId = record.eventId;
        String clientSessionId = record.clientSessionId;
        String type = record.eventType;
        new Thread(
                        () -> {
                            boolean saved = false;
                            try {
                                String sealed =
                                        com.smartattendance.mobile.core.security.QueueCipher.seal(
                                                appContext, eventId, json);
                                if (owner == null || !owner.equals(sessionManager.queueOwner()))
                                    throw new IllegalStateException();
                                sealed = owner + "|" + sealed;
                                var event = new PendingEventEntity(eventId, clientSessionId,
                                        type, sealed, record.timestamp, "PENDING", 0);
                                if ("CHECK_OUT".equals(type)) {
                                    boolean inserted = checkouts.saveOnce(owner, serverId, record, event,
                                            () -> owner.equals(sessionManager.queueOwner())
                                                    && com.smartattendance.mobile.core.sync.CheckoutPolicy.same(
                                                            serverId, clientSessionId,
                                                            sessionManager.getActiveSessionId(),
                                                            sessionManager.getActiveClientSessionId()));
                                    if (!inserted) {
                                        callback.onError(appContext.getString(
                                                com.smartattendance.mobile.R.string.co_waiting));
                                        return;
                                    }
                                } else if ("TEMP_OUT".equals(type) || "TEMP_IN".equals(type)) {
                                    boolean inserted = checkouts.saveTemporary(owner, serverId, record, event,
                                            () -> owner.equals(sessionManager.queueOwner())
                                                    && selected.matches(CheckOutSession.current(sessionManager))
                                                    ? sessionManager.getActiveSessionStatus() : null);
                                    if (!inserted) {
                                        callback.onError(appContext.getString(
                                                com.smartattendance.mobile.R.string.temp_unavailable));
                                        return;
                                    }
                                } else dao.saveAttendanceEvent(record, event);
                                saved = true;
                                if ("CHECK_OUT".equals(type) && clientSessionId != null
                                        && owner.equals(sessionManager.queueOwner())) {
                                    String scope = sessionManager.pendingKey();
                                    String shift = sessionManager.pending(scope + ".session." + clientSessionId);
                                    if (shift != null) sessionManager.savePending(
                                            scope + ".shift." + shift + ".out", record.timestamp);
                                }
                                if ("CHECK_IN".equals(type)
                                        && clientSessionId.equals(sessionManager.getActiveClientSessionId()))
                                    AttendanceMonitoringService.startIfEnabled(
                                            appContext, sessionManager.isHeartbeatEnabled());
                                SyncWorker.enqueueNow(appContext);
                                if (wifiService.isInternetReachable())
                                    observeReceipt(eventId, callback);
                                else
                                    callback.onSavedOffline(
                                            "Đã lưu trên điện thoại. Chờ máy chủ xác nhận.");
                            } catch (Exception e) {
                                if (saved) {
                                    callback.onSavedOffline("Đã lưu trên điện thoại. Chờ máy chủ xác nhận.");
                                    return;
                                }
                                if ("CHECK_IN".equals(type)
                                        && clientSessionId.equals(sessionManager.getActiveClientSessionId()))
                                    sessionManager.clearActiveShiftSession();
                                callback.onError("Không lưu được sự kiện. Vui lòng thử lại.");
                            }
                        })
                .start();
    }

    private void observeReceipt(String eventId, ActionCallback callback) {
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        main.post(
                () -> {
                    var status = dao.observeEvent(eventId);
                    class ReceiptObserver
                            implements androidx.lifecycle.Observer<PendingEventEntity>, Runnable {
                        public void onChanged(PendingEventEntity row) {
                            if (row != null
                                    && ("SYNCING".equals(row.status)
                                            || "PENDING".equals(row.status))) return;
                            main.removeCallbacks(this);
                            status.removeObserver(this);
                            if (row == null || "SYNCED".equals(row.status))
                                callback.onSuccess("Máy chủ đã xác nhận.");
                            else if ("PENDING_REVIEW".equals(row.status))
                                callback.onPendingReview("Máy chủ đã chuyển lượt ra ca cho quản lý xem xét.");
                            else if (("FAILED".equals(row.status) || "REJECTED".equals(row.status))
                                    && com.smartattendance.mobile.core.sync.OfflineSyncPolicy
                                            .FACE_MISMATCH.equals(row.payloadJson))
                                callback.onFaceMismatch();
                            else if ("REJECTED".equals(row.status))
                                callback.onError(
                                        row.payloadJson.isEmpty()
                                                ? "Thao tác chấm công bị từ chối."
                                                : row.payloadJson);
                            else
                                callback.onError(
                                        (row.payloadJson.isEmpty()
                                                        ? "Máy chủ chưa xác nhận chấm công."
                                                        : row.payloadJson)
                                                + " Vui lòng gửi giải trình cho ca.");
                        }

                        public void run() {
                            status.removeObserver(this);
                            callback.onSavedOffline(
                                    "Đã lưu trên điện thoại. Chờ máy chủ xác nhận.");
                        }
                    }
                    var observer = new ReceiptObserver();
                    main.postDelayed(observer, 12000);
                    status.observeForever(observer);
                });
    }
}
