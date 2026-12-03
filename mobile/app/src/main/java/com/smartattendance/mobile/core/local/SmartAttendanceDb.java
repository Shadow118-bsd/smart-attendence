package com.smartattendance.mobile.core.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(
        entities = {WorkShiftEntity.class, AttendanceRecordEntity.class, PendingEventEntity.class},
        version = 1,
        exportSchema = false
)
public abstract class SmartAttendanceDb extends RoomDatabase {
    private static volatile SmartAttendanceDb INSTANCE;

    public abstract SmartAttendanceDao dao();

    public static SmartAttendanceDb getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (SmartAttendanceDb.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            SmartAttendanceDb.class,
                            "smart_attendance_v2.db"
                    ).build();
                }
            }
        }
        return INSTANCE;
    }
}
