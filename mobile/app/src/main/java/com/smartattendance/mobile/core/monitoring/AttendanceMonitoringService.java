package com.smartattendance.mobile.core.monitoring;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.google.gson.Gson;
import com.smartattendance.mobile.core.evidence.LocationAntiSpoofService;
import com.smartattendance.mobile.core.evidence.MultiBranchAttendanceVerifier;
import com.smartattendance.mobile.core.local.PendingEventEntity;
import com.smartattendance.mobile.core.local.SmartAttendanceDb;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.network.Slice2Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.core.sync.OfflineSyncPolicy;
import com.smartattendance.mobile.features.shifts.HomeActivity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Foreground Service giám sát hiện diện mỗi 3 phút (v2):
 * - Chỉ gửi Heartbeat khi ca hiện tại bật heartbeatEnabled
 * - Hỗ trợ cả sessionId và clientSessionId (EC-01: không rớt heartbeat khi check-in offline)
 * - Lọc HTTP 4xx vs 5xx (EC-04): dừng ngay khi 404/409 SESSION_ALREADY_CLOSED
 * - Không phạt khi Server trả ON_BREAK hoặc TEMPORARILY_AWAY (BR-004)
 */
public class AttendanceMonitoringService extends Service {
    private static final String TAG = "AttendanceMonitorV2";
    private static final String CHANNEL_MONITOR = "sa_v2_monitor_channel";
    private static final String CHANNEL_WARNING = "sa_v2_warning_channel";
    private static final int NOTIFICATION_ID = 1001;
    private static final int WARNING_NOTIFICATION_ID = 2002;
    private static final long HEARTBEAT_INTERVAL_MS = 3 * 60 * 1000L;

    private ScheduledExecutorService scheduler;
    private LocationAntiSpoofService locationService;
    private SecureSessionManager sessionManager;
    private Slice2Api slice2Api;
    private PowerManager.WakeLock wakeLock;
    private final Gson gson = new Gson();

    public static void startIfEnabled(Context context, boolean heartbeatEnabled) {
        if (!heartbeatEnabled) return;
        Intent intent = new Intent(context, AttendanceMonitoringService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stopService(Context context) {
        context.stopService(new Intent(context, AttendanceMonitoringService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sessionManager = new SecureSessionManager(this);
        locationService = new LocationAntiSpoofService(this);
        slice2Api = ApiClient.createSlice2Api(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SmartAttendanceV2:MonitorLock");
        }

        createChannels();
        startForeground(NOTIFICATION_ID, buildMonitorNotification());

        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleAtFixedRate(this::sendHeartbeat, 0, HEARTBEAT_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    private void sendHeartbeat() {
        if (!sessionManager.isHeartbeatEnabled()) {
            stopSelf();
            return;
        }
        String sessionId = sessionManager.getActiveSessionId();
        String clientSessionId = sessionManager.getActiveClientSessionId();
        if ((sessionId == null || sessionId.isEmpty()) && (clientSessionId == null || clientSessionId.isEmpty())) {
            return;
        }

        if (wakeLock != null && !wakeLock.isHeld()) {
            wakeLock.acquire(10_000L);
        }

        locationService.getCurrentLocation(loc -> {
            if (!stillMonitoring(sessionId, clientSessionId)) {
                releaseWakeLock();
                return;
            }
            Slice1Api.BranchDto branch = sessionManager.resolveBranch(sessionManager.getActiveBranchId());
            boolean insideBranch = false;
            if (branch != null && !loc.isMock && (loc.latitude != 0.0 || loc.longitude != 0.0)) {
                double dist = MultiBranchAttendanceVerifier.calculateHaversineMeters(
                        loc.latitude, loc.longitude, branch.latitude, branch.longitude);
                insideBranch = dist <= branch.geofenceRadiusMeters;
            }

            String eventId = UUID.randomUUID().toString();
            String ts = Instant.now().truncatedTo(ChronoUnit.MILLIS).toString();
            Slice2Api.HeartbeatRequest req = new Slice2Api.HeartbeatRequest(
                    eventId, sessionId, clientSessionId, ts, insideBranch
            );

            if (sessionId == null || sessionId.isEmpty()) {
                queueHeartbeatOffline(eventId, clientSessionId, ts, req);
                releaseWakeLock();
                return;
            }
            slice2Api.heartbeat(req).enqueue(new Callback<ApiEnvelope<Slice2Api.SessionStatusData>>() {
                @Override
                public void onResponse(@NonNull Call<ApiEnvelope<Slice2Api.SessionStatusData>> call,
                                       @NonNull Response<ApiEnvelope<Slice2Api.SessionStatusData>> response) {
                    releaseWakeLock();
                    if (!stillMonitoring(sessionId, clientSessionId)) return;
                    if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                        String st = response.body().data.status;
                        if ("OUT_OF_BOUNDS".equals(st)) {
                            showWarningNotification("Cảnh báo rời vùng làm việc!", "Bạn đang ở ngoài phạm vi chi nhánh.");
                        }
                    } else if (response.code() == 404 || response.code() == 409) {
                        sessionManager.clearActiveShiftSession();
                        stopSelf();
                    } else if (OfflineSyncPolicy.isRetryableHttpCode(response.code())) {
                        queueHeartbeatOffline(eventId, clientSessionId, ts, req);
                    }
                }

                @Override
                public void onFailure(@NonNull Call<ApiEnvelope<Slice2Api.SessionStatusData>> call, @NonNull Throwable t) {
                    releaseWakeLock();
                    if (!stillMonitoring(sessionId, clientSessionId)) return;
                    queueHeartbeatOffline(eventId, clientSessionId, ts, req);
                }
            });
        });
    }

    private boolean stillMonitoring(String server, String client) {
        return sessionManager.isHeartbeatEnabled()
                && com.smartattendance.mobile.core.sync.CheckoutPolicy.same(server, client,
                        sessionManager.getActiveSessionId(), sessionManager.getActiveClientSessionId());
    }

    // Implements: BR-002, BR-005 — encrypt offline heartbeat payload and bind queue owner.
    private void queueHeartbeatOffline(String eventId, String clientSessionId, String ts, Slice2Api.HeartbeatRequest req) {
        String owner = sessionManager.queueOwner();
        if (owner == null || owner.trim().isEmpty()) {
            return;
        }
        new Thread(() -> {
            try {
                String sealedPayload =
                        owner
                                + "|"
                                + com.smartattendance.mobile.core.security.QueueCipher.seal(
                                        getApplicationContext(), eventId, gson.toJson(req));
                PendingEventEntity entity = new PendingEventEntity(
                        eventId, clientSessionId, "HEARTBEAT", sealedPayload, ts, "PENDING", 0
                );
                SmartAttendanceDb.getInstance(getApplicationContext()).dao().enqueueEvent(entity);
                com.smartattendance.mobile.core.sync.SyncWorker.enqueueNow(getApplicationContext());
            } catch (Exception e) {
                Log.w(TAG, "Unable to enqueue encrypted offline heartbeat");
            }
        }).start();
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Exception ignored) { }
        }
    }

    private void showWarningNotification(String title, String text) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, HomeActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new NotificationCompat.Builder(this, CHANNEL_WARNING)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build();
        nm.notify(WARNING_NOTIFICATION_ID, n);
    }

    private Notification buildMonitorNotification() {
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, HomeActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL_MONITOR)
                .setContentTitle("SmartAttendance v2")
                .setContentText("Đang ghi nhận hiện diện trong ca làm việc")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentIntent(pi)
                .build();
    }

    private void createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_MONITOR, "Giám sát ca làm việc", NotificationManager.IMPORTANCE_LOW));
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_WARNING, "Cảnh báo hiện diện", NotificationManager.IMPORTANCE_HIGH));
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
        }
        releaseWakeLock();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
