package com.smartattendance.mobile.features.attendance;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;

public final class CheckInWindow {
    private CheckInWindow() {}

    public static Instant opensAt(String scheduledStart) {
        if (scheduledStart == null) return null;
        try {
            return java.time.OffsetDateTime.parse(scheduledStart).toInstant().minus(Duration.ofMinutes(15));
        } catch (DateTimeParseException unavailable) {
            // The server resolves the assigned shift when the local schedule is incomplete.
            return null;
        }
    }
}
