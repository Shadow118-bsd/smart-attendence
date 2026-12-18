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
    private long nextBeat;
    private volatile long lastContact;
    private int intervalMinutes;
    private String monitoredClient;
    private volatile boolean lost;

    private ScheduledExecutorService scheduler;
    private LocationAntiSpoofService locationService;
    private SecureSessionManager sessionManager;
    private Slice2Api slice2Api;
    private PowerManager.WakeLock wakeLock;
    private final Gson gson = new Gson();

    public static void startIfEnabled(Context context, boolean heartbeatEnabled) {
        if (!heartbeatEnabled) {
            stopService(context);
            return;
        }
        if (context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            new SecureSessionManager(context).reportPresence("Hãy cấp quyền vị trí chính xác để tiếp tục giám sát.");
            return;
        }
        Intent intent = new Intent(context, AttendanceMonitoringService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                context.startForegroundService(intent);
            } catch (SecurityException | IllegalStateException restricted) {
                Log.w(TAG, "Unable to resume monitoring", restricted);
                new SecureSessionManager(context).reportPresence("Hãy mở lại Trang chủ để tiếp tục theo dõi vị trí.");
            }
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
        scheduler.scheduleWithFixedDelay(this::tick, 0, 5, TimeUnit.SECONDS);
    }

    private void tick() {
        String client = sessionManager.getActiveClientSessionId();
        if (!sessionManager.isHeartbeatEnabled() || client == null && sessionManager.getActiveSessionId() == null) {
            stopSelf();
            return;
        }
        long now = Instant.now().getEpochSecond();
        var active = sessionManager.shiftDetails();
        ShiftClock clock = active == null ? null : active.timing;
        int interval = clock == null || clock.heartbeatIntervalMinutes <= 0 ? 3 : clock.heartbeatIntervalMinutes;
        if (interval != intervalMinutes && lastContact > 0) nextBeat = lastContact + interval * 60L;
        intervalMinutes = interval;
        if (lastContact == 0 || !java.util.Objects.equals(client, monitoredClient)) {
            monitoredClient = client;
            lost = false;
            lastContact = clock != null && clock.lastHeartbeatAt != null ? ShiftClock.at(clock.lastHeartbeatAt) : now;
            nextBeat = ShiftClock.nextBeat(now, clock == null ? null : clock.lastHeartbeatAt, intervalMinutes);
        }
        String status = sessionManager.getActiveSessionStatus();
        if ("TEMPORARILY_AWAY".equals(status) || "ON_BREAK".equals(status) || clock != null && clock.fixedAt(now)) {
            lastContact = now;
        } else if (now - lastContact >= intervalMinutes * 120L) {
            signalLost();
        }
        if (now >= nextBeat) {
            nextBeat = now + intervalMinutes * 60L;
            sendHeartbeat();
        }
    }

    private void signalLost() {
        if (lost) return;
        lost = true;
        String message = "Mất tín hiệu giám sát. Kiểm tra vị trí và kết nối mạng.";
        sessionManager.reportPresence(message);
        showWarningNotification("Giám sát hiện diện", message);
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
            if (branch == null || loc.isMock || loc.latitude == 0.0 && loc.longitude == 0.0) {
                // Missing or untrusted coordinates cannot prove an outside signal.
                releaseWakeLock();
                return;
            }
            double distance = MultiBranchAttendanceVerifier.calculateHaversineMeters(
                    loc.latitude, loc.longitude, branch.latitude, branch.longitude);
            boolean insideBranch = distance <= branch.geofenceRadiusMeters;
            String previous = sessionManager.getActiveSessionStatus();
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
                        if (st == null || !previous.equals(sessionManager.getActiveSessionStatus())) return;
                        lastContact = Instant.now().getEpochSecond();
                        var active = sessionManager.shiftDetails();
                        if (active != null && active.timing != null) {
                            active.timing.lastHeartbeatAt = ts;
                            active.status = st;
                            sessionManager.saveShiftDetails(active);
                        }
                        sessionManager.updateActiveSessionStatus(st);
                        if ("OUT_OF_BOUNDS".equals(st)) {
                            String message = "Bạn đang ngoài phạm vi làm việc. Khoảng cách " + Math.round(distance)
                                    + " m · Bán kính " + branch.geofenceRadiusMeters + " m. Vui lòng quay lại chi nhánh.";
                            sessionManager.reportPresence(message);
                            if (!st.equals(previous) || lost) showWarningNotification("Cảnh báo rời vùng làm việc", message);
                        } else {
                            sessionManager.reportPresence(null);
                            if ("PRESENT".equals(st) && "OUT_OF_BOUNDS".equals(previous))
                                showWarningNotification("Đã trở về", "Bạn đã quay lại phạm vi làm việc.");
                            else if (lost) showWarningNotification("Giám sát hiện diện", "Đã khôi phục tín hiệu.");
                        }
                        lost = false;
                    } else if (response.code() == 404 || response.code() == 409) {
                        // A conflict can also be a stale heartbeat. Only a confirmed closure ends monitoring.
                        verifyClosure(sessionId, clientSessionId);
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

    private void verifyClosure(String session, String client) {
        slice2Api.activeSession().enqueue(new Callback<ApiEnvelope<Slice2Api.ActiveSession>>() {
            @Override public void onResponse(Call<ApiEnvelope<Slice2Api.ActiveSession>> call,
                    Response<ApiEnvelope<Slice2Api.ActiveSession>> response) {
                if (stillMonitoring(session, client) && response.isSuccessful() && response.body() != null
                        && response.body().success && response.body().data == null && session != null) {
                    sessionManager.clearActiveShiftSession();
                    stopSelf();
                }
            }
            @Override public void onFailure(Call<ApiEnvelope<Slice2Api.ActiveSession>> call, Throwable failure) {
                Log.w(TAG, "Could not confirm session closure", failure);
            }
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
        if (nm == null || !nm.areNotificationsEnabled()) return;
        NotificationChannel channel = nm.getNotificationChannel(CHANNEL_WARNING);
        if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return;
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
