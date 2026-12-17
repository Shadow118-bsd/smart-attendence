package com.smartattendance.mobile.core.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface SmartAttendanceDao {

    // Work Shifts (Offline Roster Cache)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertShifts(List<WorkShiftEntity> shifts);

    @Query("SELECT * FROM work_shifts ORDER BY scheduledStartAt ASC")
    List<WorkShiftEntity> getCachedShifts();

    // Attendance Records
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertRecord(AttendanceRecordEntity record);

    @Query("SELECT * FROM attendance_records ORDER BY timestamp DESC")
    List<AttendanceRecordEntity> getAllRecordsDesc();

    // Pending Offline Queue & Dead-Letter Alert
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void enqueueEvent(PendingEventEntity event);

    @androidx.room.Transaction
    default void saveAttendanceEvent(AttendanceRecordEntity record, PendingEventEntity event) {
        insertRecord(record);
        enqueueEvent(event);
    }

    @Query(
            "SELECT * FROM pending_events WHERE status IN ('PENDING','SYNCING') ORDER BY"
                    + " julianday(timestamp), rowid")
    List<PendingEventEntity> getPendingEventsFifo();

    @Query("SELECT * FROM pending_events WHERE eventType IN ('CHECK_OUT','TEMP_OUT','TEMP_IN')"
            + " AND status IN ('PENDING','SYNCING')"
            + " AND (substr(payloadJson,1,37)=:prefix OR substr(payloadJson,37,1)!='|')"
            + " ORDER BY julianday(timestamp) DESC, rowid DESC")
    List<PendingEventEntity> pendingSessionScans(String prefix);

    @Query(
            "SELECT COUNT(*) FROM pending_events WHERE clientSessionId=:session AND"
                    + " eventType='CHECK_IN' AND status IN ('FAILED','REJECTED')")
    int failedCheckIn(String session);

    @Query("SELECT * FROM pending_events WHERE eventId=:eventId")
    androidx.lifecycle.LiveData<PendingEventEntity> observeEvent(String eventId);

    @Query("SELECT COUNT(*) FROM pending_events WHERE status IN ('PENDING','SYNCING')")
    androidx.lifecycle.LiveData<Integer> observeQueueChanges();

    @Query("SELECT eventId FROM pending_events WHERE status='PENDING_REVIEW'")
    List<String> checkoutsSentForReview();

    @Update
    void updatePendingEvent(PendingEventEntity event);

    @Query("DELETE FROM pending_events WHERE status = 'SYNCED'")
    void deleteSyncedEvents();

    @Query("SELECT COUNT(*) FROM pending_events WHERE status = 'FAILED'")
    int countFailedDeadLetterEvents();

    @Query("SELECT * FROM pending_events WHERE status='FAILED'")
    List<PendingEventEntity> failedEvents();

    @Query("SELECT * FROM pending_events WHERE status='REJECTED'")
    List<PendingEventEntity> rejectedEvents();
}
