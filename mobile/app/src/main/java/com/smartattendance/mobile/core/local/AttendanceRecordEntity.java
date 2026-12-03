package com.smartattendance.mobile.core.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "attendance_records")
public class AttendanceRecordEntity {
    @PrimaryKey
    @NonNull
    public String eventId;
    public String clientSessionId;
    public String shiftId;
    public String eventType;
    public String timestamp;
    public String dateStr;
    public String timeStr;
    public boolean facePassed;
    public boolean gpsPassed;
    public boolean wifiPassed;

    public AttendanceRecordEntity(@NonNull String eventId, String clientSessionId, String shiftId,
                                  String eventType, String timestamp, String dateStr, String timeStr,
                                  boolean facePassed, boolean gpsPassed, boolean wifiPassed) {
        this.eventId = eventId;
        this.clientSessionId = clientSessionId;
        this.shiftId = shiftId;
        this.eventType = eventType;
        this.timestamp = timestamp;
        this.dateStr = dateStr;
        this.timeStr = timeStr;
        this.facePassed = facePassed;
        this.gpsPassed = gpsPassed;
        this.wifiPassed = wifiPassed;
    }
}
