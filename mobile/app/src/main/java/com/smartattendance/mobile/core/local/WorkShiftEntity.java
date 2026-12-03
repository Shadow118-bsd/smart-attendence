package com.smartattendance.mobile.core.local;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "work_shifts")
public class WorkShiftEntity {
    @PrimaryKey
    @NonNull
    public String shiftId;
    public String branchId;
    public String title;
    public String scheduledStartAt;
    public String scheduledEndAt;
    public boolean crossesMidnight;
    public String breakPolicy;
    public boolean heartbeatEnabled;
    public String status;

    public WorkShiftEntity(@NonNull String shiftId, String branchId, String title,
                           String scheduledStartAt, String scheduledEndAt, boolean crossesMidnight,
                           String breakPolicy, boolean heartbeatEnabled, String status) {
        this.shiftId = shiftId;
        this.branchId = branchId;
        this.title = title;
        this.scheduledStartAt = scheduledStartAt;
        this.scheduledEndAt = scheduledEndAt;
        this.crossesMidnight = crossesMidnight;
        this.breakPolicy = breakPolicy;
        this.heartbeatEnabled = heartbeatEnabled;
        this.status = status;
    }
}
