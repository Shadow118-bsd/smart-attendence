package com.smartattendance.mobile.core.monitoring;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.smartattendance.mobile.core.network.Slice2Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.features.shifts.HomeActivity;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

// Implements: FR-004. Timers work even when branch location monitoring is disabled.
public final class ShiftReminder extends Worker {
    private static final String CHANNEL = "sa_v2_warning_channel";
    private static final int ID = 2003;

    public ShiftReminder(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    public static void accept(Context context, SecureSessionManager session, Slice2Api.ActiveSession data) {
        session.saveShiftDetails(data);
        if (data.timing == null || data.sessionId == null || !data.sessionId.equals(session.getActiveSessionId())) return;
        ShiftClock clock = data.timing;
        long now = Instant.now().getEpochSecond();
        boolean away = "TEMPORARILY_AWAY".equals(data.status);
        boolean fixed = !away && "FIXED_WINDOW".equals(data.breakPolicy);
        long due = clock.deadline(data.breakPolicy, data.status);
        if (due == 0 || fixed && now >= due + 60) {
            context.getSystemService(NotificationManager.class).cancel(ID);
            return;
        }
        int warning = away ? 120 : 300;
        long first = fixed ? Math.max(due - warning, ShiftClock.at(clock.fixedBreakStartAt)) : due - warning;
        for (long when : new long[]{first, due, due + 60}) {
            if (when == due + 60 && fixed || when < due && now >= due || when == due && now >= due + 60) continue;
            Data input = new Data.Builder().putString("session", data.sessionId)
                    .putLong("due", due).putLong("when", when).build();
            OneTimeWorkRequest task = new OneTimeWorkRequest.Builder(ShiftReminder.class)
                    .setInputData(input).setInitialDelay(Math.max(0, when - now), TimeUnit.SECONDS).build();
            WorkManager.getInstance(context).enqueueUniqueWork("attendance-" + data.sessionId + "-" + when,
                    ExistingWorkPolicy.KEEP, task);
        }
    }

    @NonNull @Override public Result doWork() {
        SecureSessionManager session = new SecureSessionManager(getApplicationContext());
        Slice2Api.ActiveSession data = session.shiftDetails();
        if (data == null || data.timing == null || !data.sessionId.equals(getInputData().getString("session")))
            return Result.success();
        String state = session.getActiveSessionStatus();
        long due = data.timing.deadline(data.breakPolicy, state);
        long now = Instant.now().getEpochSecond();
        long when = getInputData().getLong("when", 0);
        if (due == 0 || due != getInputData().getLong("due", 0)
                || when < due && now >= due || when == due && now >= due + 60) return Result.success();
        String message = data.timing.reminder(data.breakPolicy, state, now);
        if (message != null) post(getApplicationContext(), session, data.sessionId + "/" + when, message);
        return Result.success();
    }

    public static synchronized void post(Context context, SecureSessionManager session, String key, String message) {
        if (key.equals(session.pending("shift-last-notice"))) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Cảnh báo hiện diện",
                NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(context, 0, new Intent(context, HomeActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify(ID, new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle("Nhắc nhở trong ca")
                .setContentText(message).setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(open).setAutoCancel(true).build());
        session.savePending("shift-last-notice", key);
    }
}
