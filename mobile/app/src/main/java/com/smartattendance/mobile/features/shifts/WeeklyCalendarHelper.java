package com.smartattendance.mobile.features.shifts;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/**
 * Tính lịch 7 ngày Thứ 2 -> Chủ nhật động theo tuần hiện tại (Implements: FR-003).
 */
public final class WeeklyCalendarHelper {

    public static final String[] DAY_LABELS = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};
    private static final DateTimeFormatter DAY_NUM_FMT = DateTimeFormatter.ofPattern("dd", Locale.US);
    private static final DateTimeFormatter DAY_MONTH_FMT = DateTimeFormatter.ofPattern("dd/MM", Locale.US);

    private WeeklyCalendarHelper() {}

    public static LocalDate startOfWeek(LocalDate referenceDate) {
        LocalDate base = referenceDate != null ? referenceDate : LocalDate.now();
        return base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public static int dayIndexOfWeek(LocalDate date) {
        LocalDate base = date != null ? date : LocalDate.now();
        return base.getDayOfWeek().getValue() - 1; // Monday=0 .. Sunday=6
    }

    public static String[] weekDateNumbers(LocalDate referenceDate) {
        LocalDate monday = startOfWeek(referenceDate);
        String[] result = new String[7];
        for (int i = 0; i < 7; i++) {
            result[i] = DAY_NUM_FMT.format(monday.plusDays(i));
        }
        return result;
    }

    public static String formatDayMonth(LocalDate referenceDate, int dayIndex) {
        int clamped = Math.max(0, Math.min(6, dayIndex));
        return DAY_MONTH_FMT.format(startOfWeek(referenceDate).plusDays(clamped));
    }
}
