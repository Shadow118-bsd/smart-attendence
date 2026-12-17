package com.smartattendance.mobile.features.attendance;

import android.content.Context;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.local.WorkShiftEntity;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

public final class CheckInWindow {
    private CheckInWindow() {}

    private static final Duration EARLY = Duration.ofMinutes(15);

    public static Instant parse(String value) {
        if (value == null) return null;
        try {
            return java.time.OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException unavailable) {
            return null;
        }
    }

    public static Instant opensAt(String scheduledStart) {
        return openingTime(parse(scheduledStart));
    }

    private static Instant openingTime(Instant start) {
        return start == null ? null : start.minus(EARLY);
    }

    // Implements: FR-004. Use the capture instant for the final check, even offline.
    public static String rejection(Context context, WorkShiftEntity shift, Instant at) {
        if (shift == null) return context.getString(R.string.ci_no_shift);
        Instant start = parse(shift.scheduledStartAt);
        Instant end = parse(shift.scheduledEndAt);
        if (start == null || end == null || !end.isAfter(start) || at == null)
            return context.getString(R.string.ci_invalid_schedule);
        Instant open = openingTime(start);
        if (at.isBefore(open)) {
            String time = DateTimeFormatter.ofPattern("HH:mm, dd/MM")
                    .withZone(ZoneId.systemDefault()).format(open);
            return context.getString(R.string.ci_opens_at, time);
        }
        return at.isAfter(end) ? context.getString(R.string.ci_shift_ended) : null;
    }
}
