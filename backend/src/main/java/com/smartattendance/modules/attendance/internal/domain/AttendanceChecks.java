package com.smartattendance.modules.attendance.internal.domain;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort.Branch;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

import static com.smartattendance.modules.attendance.internal.domain.AttendanceFailure.Code.*;

public final class AttendanceChecks {
    private static final Duration SYNC_WINDOW = Duration.ofHours(24);
    private static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(2);
    private static final double EARTH_RADIUS_METERS = 6_371_000;

    private AttendanceChecks() {}

    public static void timely(Instant now, Instant recordedAt, Instant plannedEnd) {
        if (now.isAfter(plannedEnd.plus(SYNC_WINDOW))) {
            throw new AttendanceFailure(OFFLINE_SYNC_EXPIRED);
        }
        if (recordedAt.isAfter(now.plus(FUTURE_TOLERANCE))) {
            throw new AttendanceFailure(CLOCK_SKEW_EXCEEDED);
        }
    }

    public static void branch(Branch branch, Gps location, Wifi wifi) {
        if (location == null || wifi == null || location.isMock() == null
                || !coordinate(location.latitude(), 90) || !coordinate(location.longitude(), 180)
                || wifi.bssid() == null || !wifi.bssid().matches("(?i)([a-f0-9]{2}:){5}[a-f0-9]{2}")) {
            throw new AttendanceFailure(INVALID_REQUEST);
        }
        if (location.isMock()) {
            throw new AttendanceFailure(MOCK_LOCATION_REJECTED);
        }
        if (branch.activeBssids().stream().noneMatch(bssid -> bssid.toLowerCase(Locale.ROOT)
                .equals(wifi.bssid().toLowerCase(Locale.ROOT)))) {
            throw new AttendanceFailure(UNAPPROVED_WIFI_BSSID);
        }
        if (meters(branch, location) > branch.radiusMeters()) {
            throw new AttendanceFailure(OUTSIDE_GEOFENCE);
        }
    }

    private static boolean coordinate(Double value, int limit) {
        return value != null && Double.isFinite(value) && Math.abs(value) <= limit;
    }

    private static double meters(Branch branch, Gps location) {
        double north = Math.toRadians(location.latitude() - branch.latitude());
        double east = Math.toRadians(location.longitude() - branch.longitude());
        double h = square(Math.sin(north / 2)) + Math.cos(Math.toRadians(branch.latitude()))
                * Math.cos(Math.toRadians(location.latitude())) * square(Math.sin(east / 2));
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    private static double square(double value) {
        return value * value;
    }

    public record Gps(Double latitude, Double longitude, Boolean isMock) {}
    public record Wifi(String bssid) {}
}
