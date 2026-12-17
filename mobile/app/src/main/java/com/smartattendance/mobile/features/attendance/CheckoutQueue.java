package com.smartattendance.mobile.features.attendance;

import android.content.Context;
import com.google.gson.Gson;
import com.smartattendance.mobile.core.local.AttendanceRecordEntity;
import com.smartattendance.mobile.core.local.PendingEventEntity;
import com.smartattendance.mobile.core.local.SmartAttendanceDb;
import com.smartattendance.mobile.core.security.QueueCipher;
import com.smartattendance.mobile.core.sync.CheckoutPolicy;
import java.util.function.BooleanSupplier;

// Implements: FR-004 / TC-005. One local check-out per session, across screens and restarts.
final class CheckoutQueue {
    private final Context context;
    private final SmartAttendanceDb db;
    private final Gson gson = new Gson();

    CheckoutQueue(Context context, SmartAttendanceDb db) {
        this.context = context;
        this.db = db;
    }

    private static final class Reference { String sessionId; }

    boolean pending(String owner, String server, String client) throws Exception {
        return "CHECK_OUT".equals(latest(owner, server, client, true));
    }

    String latest(String owner, String server, String client, boolean checkoutOnly) throws Exception {
        String prefix = owner + "|";
        for (var row : db.dao().pendingSessionScans(prefix)) {
            if (checkoutOnly && !"CHECK_OUT".equals(row.eventType)) continue;
            if (client != null && !client.isEmpty() && row.clientSessionId != null
                    && !row.clientSessionId.isEmpty()) {
                if (client.equals(row.clientSessionId)) return row.eventType;
                continue;
            }
            // Legacy and server-only sessions have no local ID. Read only the session field.
            String sealed = row.payloadJson;
            if (sealed.startsWith(prefix)) sealed = sealed.substring(prefix.length());
            Reference ref = gson.fromJson(QueueCipher.open(context, row.eventId, sealed), Reference.class);
            if (CheckoutPolicy.same(ref.sessionId, row.clientSessionId, server, client)) return row.eventType;
        }
        return null;
    }

    boolean saveTemporary(String owner, String server, AttendanceRecordEntity record,
            PendingEventEntity event, java.util.function.Supplier<String> currentStatus) {
        return db.runInTransaction(() -> {
            String pending = latest(owner, server, event.clientSessionId, false);
            var mode = AttendanceScanMode.valueOf(event.eventType);
            if (!mode.allows(currentStatus.get(), pending)) return false;
            db.dao().saveAttendanceEvent(record, event);
            return true;
        });
    }

    boolean saveOnce(String owner, String server, AttendanceRecordEntity record,
            PendingEventEntity event, BooleanSupplier stillActive) {
        return db.runInTransaction(() -> {
            if (pending(owner, server, event.clientSessionId)) return false;
            if (!stillActive.getAsBoolean()) throw new IllegalStateException("Session changed");
            db.dao().saveAttendanceEvent(record, event);
            return true;
        });
    }
}
