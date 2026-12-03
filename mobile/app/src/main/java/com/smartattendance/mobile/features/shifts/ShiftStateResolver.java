package com.smartattendance.mobile.features.shifts;

import com.smartattendance.mobile.core.local.AttendanceRecordEntity;

import java.util.List;

/**
 * ShiftStateResolver v2 — Hỗ trợ đồng thời:
 * - Ca gãy nhiều ca/ngày (Check-out ca 1 xong mở lại READY_FOR_CHECK_IN cho ca 2)
 * - Ca đêm qua 00:00 (neo theo sự kiện mới nhất + activeSessionId, không cắt theo dd/MM/yyyy)
 * - Nghỉ giữa ca (ON_BREAK) & Ra ngoài tạm thời (TEMP_OUT)
 * - Cảnh báo Dead-Letter (failedOfflineCount > 0) để nhân viên biết khi có sự kiện offline bị từ chối
 */
public class ShiftStateResolver {

    public enum ShiftPhase {
        READY_FOR_CHECK_IN,
        IN_SHIFT,
        ON_BREAK,
        TEMP_OUT
    }

    public static class ShiftSnapshot {
        public final ShiftPhase phase;
        public final String lastCheckInTime;
        public final String lastCheckOutTime;
        public final int completedShiftsToday;
        public final int failedOfflineCount;

        public ShiftSnapshot(ShiftPhase phase, String lastCheckInTime, String lastCheckOutTime,
                             int completedShiftsToday, int failedOfflineCount) {
            this.phase = phase;
            this.lastCheckInTime = lastCheckInTime;
            this.lastCheckOutTime = lastCheckOutTime;
            this.completedShiftsToday = completedShiftsToday;
            this.failedOfflineCount = failedOfflineCount;
        }

        public boolean hasDeadLetterAlert() {
            return failedOfflineCount > 0;
        }
    }

    public static ShiftSnapshot resolve(List<AttendanceRecordEntity> records, String todayDateStr,
                                        String activeSessionId, int failedOfflineCount) {
        String lastIn = "--:--";
        String lastOut = "--:--";
        String lastInTs = null;
        String lastOutTs = null;
        int completedToday = 0;
        AttendanceRecordEntity latest = null;

        if (records != null) {
            for (AttendanceRecordEntity rec : records) {
                if (rec == null) continue;
                if (latest == null || compareTs(rec.timestamp, latest.timestamp) > 0) {
                    latest = rec;
                }
                if ("CHECK_OUT".equals(rec.eventType) && todayDateStr != null && todayDateStr.equals(rec.dateStr)) {
                    completedToday++;
                }
                if ("CHECK_IN".equals(rec.eventType) && (lastInTs == null || compareTs(rec.timestamp, lastInTs) > 0)) {
                    lastInTs = rec.timestamp;
                    lastIn = rec.timeStr != null ? rec.timeStr : "--:--";
                }
                if ("CHECK_OUT".equals(rec.eventType) && (lastOutTs == null || compareTs(rec.timestamp, lastOutTs) > 0)) {
                    lastOutTs = rec.timestamp;
                    lastOut = rec.timeStr != null ? rec.timeStr : "--:--";
                }
            }
        }

        ShiftPhase phase = ShiftPhase.READY_FOR_CHECK_IN;
        if (latest != null) {
            switch (latest.eventType) {
                case "BREAK_START":
                    phase = ShiftPhase.ON_BREAK;
                    break;
                case "TEMP_OUT":
                    phase = ShiftPhase.TEMP_OUT;
                    break;
                case "CHECK_IN":
                case "BREAK_END":
                case "TEMP_IN":
                    phase = ShiftPhase.IN_SHIFT;
                    break;
                case "CHECK_OUT":
                default:
                    phase = ShiftPhase.READY_FOR_CHECK_IN;
                    break;
            }
        } else if (activeSessionId != null && !activeSessionId.trim().isEmpty()) {
            phase = ShiftPhase.IN_SHIFT;
        }

        return new ShiftSnapshot(phase, lastIn, lastOut, completedToday, Math.max(0, failedOfflineCount));
    }

    private static int compareTs(String a, String b) {
        if (a == null && b == null) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        return a.compareTo(b);
    }
}
