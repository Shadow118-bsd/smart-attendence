package com.smartattendance.mobile.core.sync;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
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

import java.util.List;

import retrofit2.Response;

/**
 * WorkManager đồng bộ hàng đợi Offline FIFO (v2):
 * - Sử dụng OfflineSyncPolicy (lọc 4xx/5xx, MAX_RETRIES = 5, FIFO ordering barrier sau CHECK_IN)
 * - Cập nhật server sessionId khi CHECK_IN offline sync thành công
 * - Phát thông báo nếu có sự kiện rơi vào Dead-Letter (FAILED) để nhân viên gửi Giải trình công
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
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, req);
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
        Slice2Api api = ApiClient.createSlice2Api(context, sessionManager, ApiClient.DEFAULT_BASE_URL);
        Gson gson = new Gson();
        boolean hasRetryableFailure = false;

        for (PendingEventEntity event : pending) {
            event.status = "SYNCING";
            dao.updatePendingEvent(event);

            try {
                boolean ok = false;
                int code = 0;

                switch (event.eventType) {
                    case "CHECK_IN": {
                        Slice2Api.CheckInRequest req = gson.fromJson(event.payloadJson, Slice2Api.CheckInRequest.class);
                        Response<ApiEnvelope<Slice2Api.CheckInData>> res = api.checkIn(req).execute();
                        code = res.code();
                        ok = res.isSuccessful();
                        if (ok && res.body() != null && res.body().data != null && res.body().data.sessionId != null) {
                            sessionManager.updateServerSessionId(res.body().data.sessionId);
                        }
                        break;
                    }
                    case "CHECK_OUT": {
                        Slice2Api.SessionActionRequest req = gson.fromJson(event.payloadJson, Slice2Api.SessionActionRequest.class);
                        Response<ApiEnvelope<Slice2Api.SessionStatusData>> res = api.checkOut(req).execute();
                        code = res.code();
                        ok = res.isSuccessful();
                        break;
                    }
                    case "BREAK_START": {
                        Slice2Api.SessionActionRequest req = gson.fromJson(event.payloadJson, Slice2Api.SessionActionRequest.class);
                        Response<ApiEnvelope<Slice2Api.SessionStatusData>> res = api.startBreak(req).execute();
                        code = res.code();
                        ok = res.isSuccessful();
                        break;
                    }
                    case "BREAK_END": {
                        Slice2Api.SessionActionRequest req = gson.fromJson(event.payloadJson, Slice2Api.SessionActionRequest.class);
                        Response<ApiEnvelope<Slice2Api.SessionStatusData>> res = api.endBreak(req).execute();
                        code = res.code();
                        ok = res.isSuccessful();
                        break;
                    }
                    case "TEMP_OUT": {
                        Slice2Api.SessionActionRequest req = gson.fromJson(event.payloadJson, Slice2Api.SessionActionRequest.class);
                        Response<ApiEnvelope<Slice2Api.SessionStatusData>> res = api.tempOut(req).execute();
                        code = res.code();
                        ok = res.isSuccessful();
                        break;
                    }
                    case "TEMP_IN": {
                        Slice2Api.SessionActionRequest req = gson.fromJson(event.payloadJson, Slice2Api.SessionActionRequest.class);
                        Response<ApiEnvelope<Slice2Api.SessionStatusData>> res = api.tempIn(req).execute();
                        code = res.code();
                        ok = res.isSuccessful();
                        break;
                    }
                    case "HEARTBEAT": {
                        Slice2Api.HeartbeatRequest req = gson.fromJson(event.payloadJson, Slice2Api.HeartbeatRequest.class);
                        Response<ApiEnvelope<Slice2Api.SessionStatusData>> res = api.heartbeat(req).execute();
                        code = res.code();
                        ok = res.isSuccessful();
                        break;
                    }
                    default:
                        code = 400;
                        ok = false;
                        break;
                }

                int nextRetry = ok ? event.retryCount : event.retryCount + 1;
                String nextStatus = OfflineSyncPolicy.resolveNextStatus(ok, code, nextRetry);
                event.status = nextStatus;
                event.retryCount = nextRetry;
                dao.updatePendingEvent(event);

                if ("PENDING".equals(nextStatus)) {
                    hasRetryableFailure = true;
                    if (OfflineSyncPolicy.shouldStopBatchAfterFailure(event.eventType, nextStatus)) {
                        break;
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Sync exception for " + event.eventId + ": " + e.getMessage());
                int nextRetry = event.retryCount + 1;
                String nextStatus = nextRetry < OfflineSyncPolicy.MAX_RETRIES ? "PENDING" : "FAILED";
                event.status = nextStatus;
                event.retryCount = nextRetry;
                dao.updatePendingEvent(event);
                if ("PENDING".equals(nextStatus)) {
                    hasRetryableFailure = true;
                    if (OfflineSyncPolicy.shouldStopBatchAfterFailure(event.eventType, nextStatus)) {
                        break;
                    }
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
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(new NotificationChannel(DEAD_LETTER_CHANNEL, "Cảnh báo đồng bộ công", NotificationManager.IMPORTANCE_HIGH));
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, DEAD_LETTER_CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("Có " + count + " lượt chấm công chưa đồng bộ được")
                .setContentText("Vui lòng mở ứng dụng để gửi Giải trình bổ sung công.")
                .setAutoCancel(true);
        nm.notify(3003, builder.build());
    }
}
