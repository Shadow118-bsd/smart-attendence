package com.smartattendance.mobile.core.monitoring;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

// Implements: FR-004, BR-004. Absolute server times survive pauses and process restarts.
public final class ShiftClock {
    public String fixedBreakStartAt, fixedBreakEndAt, breakStartedAt, tempOutStartedAt, lastHeartbeatAt;
    public Integer maxBreakMinutes, maxTempOutMinutes;
    public long completedBreakSeconds;
    public int tempOutCount, heartbeatIntervalMinutes;

    public static long at(String value) {
        return value == null ? 0 : Instant.parse(value).getEpochSecond();
    }

    public static long nextBeat(long now, String last, int minutes) {
        if (last == null) return now;
        long interval = minutes * 60L;
        return Math.max(now, Math.min(now, at(last)) + interval);
    }

    public static String time(long seconds) {
        return DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
                .format(Instant.ofEpochSecond(seconds));
    }

    public static String duration(long seconds) {
        long n = Math.abs(seconds);
        return String.format(Locale.ROOT,"%02d:%02d:%02d", n / 3600, n / 60 % 60, n % 60);
    }

    public boolean fixedAt(long now) {
        return fixedBreakStartAt != null && now >= at(fixedBreakStartAt) && now < at(fixedBreakEndAt);
    }

    public long used(long now) {
        return completedBreakSeconds + (breakStartedAt == null ? 0 : Math.max(0, now - at(breakStartedAt)));
    }

    public long breakLeft(long now) {
        return maxBreakMinutes == null ? Long.MAX_VALUE : maxBreakMinutes * 60L - used(now);
    }

    public boolean canRest(String policy, String status, long now) {
        return "FLEXIBLE_DURATION".equals(policy) && "PRESENT".equals(status) && breakLeft(now) > 0;
    }

    public boolean canLeave(Integer count) {
        return count == null || count > tempOutCount;
    }

    public String trips(Integer count) {
        if (count != null && count == 0) return "Chi nhánh không cho ra ngoài.";
        String limit = count == null ? " lượt · Không giới hạn lượt" :
                "/" + count + " lượt · " + (canLeave(count) ? "Còn " + (count - tempOutCount) + " lượt" : "Hết lượt");
        return "Đã dùng " + tempOutCount + limit + "\n" +
                (maxTempOutMinutes == null ? "Ca này không giới hạn thời gian mỗi lượt"
                        : "Tối đa " + maxTempOutMinutes + " phút/lượt");
    }

    public long deadline(String policy, String status) {
        if ("TEMPORARILY_AWAY".equals(status)) {
            return tempOutStartedAt == null || maxTempOutMinutes == null ? 0
                    : at(tempOutStartedAt) + maxTempOutMinutes * 60L;
        }
        if ("FIXED_WINDOW".equals(policy)) return at(fixedBreakEndAt);
        if ("ON_BREAK".equals(status) && breakStartedAt != null && maxBreakMinutes != null)
            return at(breakStartedAt) + maxBreakMinutes * 60L - completedBreakSeconds;
        return 0;
    }

    public String reminder(String policy, String status, long now) {
        boolean away = "TEMPORARILY_AWAY".equals(status);
        boolean fixed = !away && "FIXED_WINDOW".equals(policy);
        long due = deadline(policy, status);
        if (due == 0 || (fixed && (now < at(fixedBreakStartAt) || now >= due + 60))) return null;
        long seconds = due - now;
        if (seconds > (away ? 120 : 300)) return null;
        if (seconds > 0) return "Còn " + ((seconds + 59) / 60) + " phút " +
                (away ? "để quay lại chi nhánh." : "nghỉ giữa ca.");
        if (fixed || seconds > -60) return away ? "Đã đến hạn quay lại. Chưa ghi nhận trở về."
                : "Hết giờ nghỉ. Vui lòng quay lại làm việc.";
        return (away ? "Ra ngoài quá hạn " : "Nghỉ quá giờ ") + (-seconds / 60)
                + " phút. Vui lòng quay lại làm việc.";
    }
}
