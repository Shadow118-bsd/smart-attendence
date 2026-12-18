package com.smartattendance.mobile.core.sync;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import com.smartattendance.mobile.core.monitoring.ShiftReminder;
import com.smartattendance.mobile.core.monitoring.ShiftClock;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.gson.Gson;
import com.smartattendance.mobile.core.evidence.WifiBssidService;
import com.smartattendance.mobile.core.local.PendingEventEntity;
import com.smartattendance.mobile.core.local.SmartAttendanceDao;
import com.smartattendance.mobile.core.local.SmartAttendanceDb;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice2Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;

import retrofit2.Response;

import java.util.List;

/**
 * WorkManager đồng bộ hàng đợi Offline FIFO (v2): - Sử dụng OfflineSyncPolicy (lọc 4xx/5xx,
 * MAX_RETRIES = 5, FIFO ordering barrier sau CHECK_IN) - Cập nhật server sessionId khi CHECK_IN
 * offline sync thành công - Phát thông báo nếu có sự kiện rơi vào Dead-Letter (FAILED) để nhân viên
 * gửi Giải trình công
 */
public class SyncWorker extends Worker {
    private static final String TAG = "SyncWorkerV2";
    private static final String WORK_NAME = "sa_v2_offline_sync";
    private static final String DEAD_LETTER_CHANNEL = "sa_v2_dead_letter";

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    public static void enqueueNow(Context context) {
        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(SyncWorker.class).build();
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, req);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        WifiBssidService wifi = new WifiBssidService(context);
        if (!wifi.isInternetReachable()) {
            return Result.retry();
        }

        SmartAttendanceDao dao = SmartAttendanceDb.getInstance(context).dao();
        List<PendingEventEntity> pending = dao.getPendingEventsFifo();
        if (pending == null || pending.isEmpty()) {
            return Result.success();
        }

        SecureSessionManager sessionManager = new SecureSessionManager(context);
        Slice2Api api =
                ApiClient.createSlice2Api(context, sessionManager, ApiClient.DEFAULT_BASE_URL);
        Gson gson = new Gson();
        boolean hasRetryableFailure = false;

        for (PendingEventEntity event : pending) {
            String owner = sessionManager.queueOwner();
            if (owner == null) return Result.retry();
            String stored = event.payloadJson;
            int boundary = stored.indexOf('|');
            if (boundary == 36) {
                if (!stored.substring(0, boundary).equals(owner)) continue;
                stored = stored.substring(boundary + 1);
            }
            event.status = "SYNCING";
            dao.updatePendingEvent(event);

            try {
                boolean ok = false;
                int code = 0;
                Response<?> result = null;
                String requestedSession = null;

                if (dao.failedCheckIn(event.clientSessionId) > 0) {
                    event.status = "FAILED";
                    event.payloadJson = "";
                    dao.updatePendingEvent(event);
                    continue;
                }
                String payload =
                        com.smartattendance.mobile.core.security.QueueCipher.open(
                                context, event.eventId, stored);
                boolean needsFace =
                        java.util.Arrays.asList("CHECK_IN", "CHECK_OUT", "TEMP_IN", "TEMP_OUT")
                                .contains(event.eventType);
                String rejection = "Máy chủ chưa xác nhận chấm công.";
                if (needsFace
                        && !com.google.gson.JsonParser.parseString(payload)
                                .getAsJsonObject()
                                .has("face")) {
                    code = 422;
                    rejection = "Sự kiện cũ thiếu bằng chứng khuôn mặt.";
                } else
                    switch (event.eventType) {
                        case "CHECK_IN":
                            {
                                Slice2Api.CheckInRequest req =
                                        gson.fromJson(payload, Slice2Api.CheckInRequest.class);
                                Response<ApiEnvelope<Slice2Api.CheckInData>> res =
                                        api.checkIn(req).execute();
                                result = res;
                                code = res.code();
                                ok = res.isSuccessful();
                                if (ok
                                        && res.body() != null
                                        && res.body().meta != null
                                        && "live".equals(res.body().meta.get("mode"))
                                        && res.body().data != null
                                        && res.body().data.sessionId != null) {
                                    if (event.clientSessionId.equals(
                                            sessionManager.getActiveClientSessionId()))
                                        sessionManager.updateServerSessionId(
                                                res.body().data.sessionId);
                                }
                                break;
                            }
                        case "CHECK_OUT":
                            {
                                Slice2Api.SessionActionRequest req =
                                        gson.fromJson(
                                                payload, Slice2Api.SessionActionRequest.class);
                                requestedSession = req.sessionId;
                                Response<ApiEnvelope<Slice2Api.SessionStatusData>> res =
                                        api.checkOut(req).execute();
                                result = res;
                                code = res.code();
                                ok = res.isSuccessful();
                                break;
                            }
                        case "BREAK_START":
                            {
                                Slice2Api.SessionActionRequest req =
                                        gson.fromJson(
                                                payload, Slice2Api.SessionActionRequest.class);
                                Response<ApiEnvelope<Slice2Api.SessionStatusData>> res =
                                        api.startBreak(req).execute();
                                result = res;
                                code = res.code();
                                ok = res.isSuccessful();
                                break;
                            }
                        case "BREAK_END":
                            {
                                Slice2Api.SessionActionRequest req =
                                        gson.fromJson(
                                                payload, Slice2Api.SessionActionRequest.class);
                                Response<ApiEnvelope<Slice2Api.SessionStatusData>> res =
                                        api.endBreak(req).execute();
                                result = res;
                                code = res.code();
                                ok = res.isSuccessful();
                                break;
                            }
                        case "TEMP_OUT":
                        case "TEMP_IN":
                            {
                                Slice2Api.SessionActionRequest req =
                                        gson.fromJson(payload, Slice2Api.SessionActionRequest.class);
                                requestedSession = req.sessionId;
                                Response<ApiEnvelope<Slice2Api.SessionStatusData>> res =
                                        ("TEMP_OUT".equals(event.eventType) ? api.tempOut(req) : api.tempIn(req))
                                                .execute();
                                result = res;
                                code = res.code();
                                ok = res.isSuccessful();
                                break;
                            }
                        case "HEARTBEAT":
                            {
                                Slice2Api.HeartbeatRequest req =
                                        gson.fromJson(payload, Slice2Api.HeartbeatRequest.class);
                                Response<ApiEnvelope<Slice2Api.SessionStatusData>> res =
                                        api.heartbeat(req).execute();
                                result = res;
                                code = res.code();
                                ok = res.isSuccessful();
                                break;
                            }
                        default:
                            code = 400;
                            ok = false;
                            break;
                    }

                if (result != null && result.isSuccessful() && needsFace) {
                    var body = (ApiEnvelope<?>) result.body();
                    ok =
                            body != null
                                    && body.success
                                    && body.data != null
                                    && body.meta != null
                                    && "live".equals(body.meta.get("mode"));
                    if (!ok) rejection = "Cần kết nối backend sinh trắc thật.";
                }
                String errorCode = null;
                if (result != null && result.errorBody() != null) {
                    try (var body = result.errorBody()) {
                        var error = gson.fromJson(body.charStream(), ApiEnvelope.class);
                        if (error != null && error.error != null) {
                            errorCode = error.error.code;
                            rejection = OfflineSyncPolicy.rejectionReason(code, error.error.code,
                                    error.error.message, rejection);
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
                Slice2Api.SessionStatusData checkout = null;
                if (ok && "CHECK_OUT".equals(event.eventType)) {
                    checkout = (Slice2Api.SessionStatusData) ((ApiEnvelope<?>) result.body()).data;
                    ok = CheckoutPolicy.accepts(checkout.outcome, requestedSession, checkout.sessionId);
                    if (!ok) rejection = "Máy chủ chưa xác nhận đúng phiên ra ca.";
                }
                if (ok && ("TEMP_OUT".equals(event.eventType) || "TEMP_IN".equals(event.eventType))) {
                    var receipt = (Slice2Api.SessionStatusData) ((ApiEnvelope<?>) result.body()).data;
                    ok = CheckoutPolicy.acceptsTemporary(event.eventType, requestedSession,
                            event.clientSessionId, receipt.sessionId, receipt.clientSessionId,
                            receipt.outcome, receipt.status);
                    if (!ok) rejection = "Máy chủ chưa xác nhận đúng lượt ra ngoài hoặc quay lại.";
                }
                if (ok && owner.equals(sessionManager.queueOwner()) && result != null && result.body() != null) {
                    Object bodyData = ((ApiEnvelope<?>) result.body()).data;
                    String syncedStatus = null;
                    if (bodyData instanceof Slice2Api.CheckInData) {
                        var data = (Slice2Api.CheckInData) bodyData;
                        if (CheckoutPolicy.same(data.sessionId, event.clientSessionId,
                                sessionManager.getActiveSessionId(), sessionManager.getActiveClientSessionId()))
                            syncedStatus = data.status;
                    } else if (bodyData instanceof Slice2Api.SessionStatusData) {
                        var data = (Slice2Api.SessionStatusData) bodyData;
                        if (CheckoutPolicy.same(data.sessionId, event.clientSessionId,
                                sessionManager.getActiveSessionId(), sessionManager.getActiveClientSessionId()))
                            syncedStatus = data.status;
                    }
                    if (syncedStatus != null && !syncedStatus.isEmpty() && !"CHECK_OUT".equals(event.eventType)) {
                        sessionManager.updateActiveSessionStatus(syncedStatus);
                        if ("BREAK_START".equals(event.eventType) && sessionManager.getBreakStartedAtMs() <= 0L) {
                            sessionManager.setBreakStartedAtMs(System.currentTimeMillis());
                        } else if ("BREAK_END".equals(event.eventType)) {
                            sessionManager.setBreakStartedAtMs(0L);
                        }
                    }
                }
                int nextRetry = ok ? event.retryCount : event.retryCount + 1;
                String nextStatus = OfflineSyncPolicy.resolveNextStatus(ok, code, nextRetry, errorCode);
                if (ok && checkout != null && "PENDING_REVIEW".equals(checkout.outcome)) {
                    nextStatus = "PENDING_REVIEW";
                }
                event.status = nextStatus;
                event.retryCount = nextRetry;
                if (!"PENDING".equals(nextStatus)) event.payloadJson = ok ? "" : rejection;
                boolean rejectedCheckIn =
                        ("FAILED".equals(nextStatus) || "REJECTED".equals(nextStatus))
                                && "CHECK_IN".equals(event.eventType);
                // PENDING_REVIEW applies only to an already auto-closed session (TC-010).
                if (owner.equals(sessionManager.queueOwner())
                        && (rejectedCheckIn || (ok && checkout != null))
                        && CheckoutPolicy.same(checkout == null ? null : checkout.sessionId,
                                event.clientSessionId, sessionManager.getActiveSessionId(),
                                sessionManager.getActiveClientSessionId())) {
                    sessionManager.clearActiveShiftSession();
                    com.smartattendance.mobile.core.monitoring.AttendanceMonitoringService
                            .stopService(context);
                }
                dao.updatePendingEvent(event);
                if (ok && checkout == null && !"HEARTBEAT".equals(event.eventType)
                        && owner.equals(sessionManager.queueOwner()) && event.clientSessionId != null
                        && event.clientSessionId.equals(sessionManager.getActiveClientSessionId())) {
                    refreshDetails(context, sessionManager, api, owner, event);
                }

                if ("PENDING".equals(nextStatus)) {
                    hasRetryableFailure = true;
                    break;
                }
            } catch (Exception e) {
                Log.w(TAG, "Attendance synchronization interrupted");
                int nextRetry = event.retryCount + 1;
                String nextStatus =
                        nextRetry < OfflineSyncPolicy.MAX_RETRIES ? "PENDING" : "FAILED";
                event.status = nextStatus;
                event.retryCount = nextRetry;
                if ("FAILED".equals(nextStatus)) {
                    event.payloadJson = "";
                    if ("CHECK_IN".equals(event.eventType)
                            && event.clientSessionId != null
                            && event.clientSessionId.equals(
                                    sessionManager.getActiveClientSessionId())) {
                        sessionManager.clearActiveShiftSession();
                        com.smartattendance.mobile.core.monitoring.AttendanceMonitoringService
                                .stopService(context);
                    }
                }
                dao.updatePendingEvent(event);
                if ("PENDING".equals(nextStatus)) {
                    hasRetryableFailure = true;
                    break;
                }
            }
        }

        dao.deleteSyncedEvents();
        int deadLetterCount = dao.countFailedDeadLetterEvents();
        if (deadLetterCount > 0) {
            notifyDeadLetter(context, deadLetterCount);
        }
        return hasRetryableFailure ? Result.retry() : Result.success();
    }

    private void notifyDeadLetter(Context context, int count) {
        notifyFailure(
                context,
                "Có " + count + " lượt chưa đồng bộ. Vui lòng mở ứng dụng để gửi giải trình.");
    }

    private void notifyFailure(Context context, String message) {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                    new NotificationChannel(
                            DEAD_LETTER_CHANNEL,
                            "Cảnh báo đồng bộ công",
                            NotificationManager.IMPORTANCE_HIGH));
        }
        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(context, DEAD_LETTER_CHANNEL)
                        .setSmallIcon(android.R.drawable.stat_notify_error)
                        .setContentTitle("Đồng bộ chấm công")
                        .setContentText(message)
                        .setAutoCancel(true);
        nm.notify(message.hashCode(), builder.build());
    }

    // Refresh only after the receipt is persisted. A failed read must not replay the action.
    private void refreshDetails(Context context, SecureSessionManager session, Slice2Api api,
                                String owner, PendingEventEntity event) {
        try {
            var response = api.activeSession().execute();
            if (!response.isSuccessful() || response.body() == null || !response.body().success) return;
            var active = response.body().data;
            if (active == null || active.timing == null || !owner.equals(session.queueOwner())
                    || !event.clientSessionId.equals(active.clientSessionId)
                    || !event.clientSessionId.equals(session.getActiveClientSessionId())
                    || !active.sessionId.equals(session.getActiveSessionId())) return;
            ShiftReminder.accept(context, session, active);
            String message = null;
            if ("TEMP_OUT".equals(event.eventType) && "TEMPORARILY_AWAY".equals(active.status)) {
                long due = active.timing.deadline(active.breakPolicy, active.status);
                message = due == 0 ? "Đã ghi nhận ra ngoài." : "Hãy quay lại trước " + ShiftClock.time(due) + ".";
                if (active.maxTempOutCount != null && !active.timing.canLeave(active.maxTempOutCount))
                    message += " Bạn đã hết lượt ra ngoài trong ca.";
            } else if ("BREAK_START".equals(event.eventType) && "ON_BREAK".equals(active.status)) {
                long due = active.timing.deadline(active.breakPolicy, active.status);
                message = due == 0 ? "Đã bắt đầu nghỉ." : "Bạn được nghỉ đến " + ShiftClock.time(due) + ".";
            }
            if (message != null) ShiftReminder.post(context, session, event.eventId, message);
        } catch (java.io.IOException | RuntimeException failure) {
            android.util.Log.w("SyncWorker", "Cannot refresh shift timing after sync", failure);
        }
    }
}
