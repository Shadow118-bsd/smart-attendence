package com.smartattendance.mobile.core.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "pending_events")
public class PendingEventEntity {
    @PrimaryKey
    @NonNull
    public String eventId;
    public String clientSessionId;
    public String eventType;
    public String payloadJson;
    public String timestamp;
    public String status; // PENDING, SYNCING, SYNCED, FAILED
    public int retryCount;

    public PendingEventEntity(@NonNull String eventId, String clientSessionId, String eventType,
                              String payloadJson, String timestamp, String status, int retryCount) {
        this.eventId = eventId;
        this.clientSessionId = clientSessionId;
        this.eventType = eventType;
        this.payloadJson = payloadJson;
        this.timestamp = timestamp;
        this.status = status;
        this.retryCount = retryCount;
    }
}
