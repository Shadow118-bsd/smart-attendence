package com.smartattendance.modules.attendance.internal.domain;

public final class AttendanceFailure extends RuntimeException {
    public enum Code {
        SHIFT_NOT_ASSIGNED, BRANCH_MISMATCH, OUTSIDE_GEOFENCE, UNAPPROVED_WIFI_BSSID,
        MOCK_LOCATION_REJECTED, SESSION_NOT_FOUND, SESSION_ALREADY_CLOSED, SESSION_ALREADY_OPEN,
        OFFLINE_SYNC_EXPIRED, CLOCK_SKEW_EXCEEDED, INVALID_SESSION_TRANSITION, EVENT_OUT_OF_ORDER,
        INVALID_REQUEST, IDEMPOTENCY_CONFLICT, CORRECTION_EVIDENCE_REQUIRED, CORRECTION_NOT_FOUND,
        CORRECTION_VERSION_CONFLICT, CHECK_IN_TOO_EARLY, TEMP_OUT_LIMIT_EXCEEDED
    }

    private final Code code;

    public AttendanceFailure(Code code) {
        super(code.name());
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
