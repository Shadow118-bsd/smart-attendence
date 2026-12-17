package com.smartattendance.mobile.features.attendance;

// Implements: FR-004 / BR-001. These names also identify the signed operation.
enum AttendanceScanMode {
    CHECK_IN, CHECK_OUT, TEMP_OUT, TEMP_IN;

    boolean needsLocation() {
        return this != TEMP_OUT;
    }

    boolean temporary() {
        return this == TEMP_OUT || this == TEMP_IN;
    }

    boolean validReason(String reason) {
        return this != TEMP_OUT || (reason != null && reason.length() <= 500
                && reason.indexOf(0) < 0 && reason.codePoints().anyMatch(c -> !Character.isWhitespace(c)));
    }

    // A queued departure permits its matching return, without claiming server confirmation.
    boolean allows(String status, String pending) {
        if (pending != null) return this == TEMP_IN && "TEMP_OUT".equals(pending)
                && ("PRESENT".equals(status) || "TEMPORARILY_AWAY".equals(status));
        return switch (this) {
            case TEMP_OUT -> "PRESENT".equals(status);
            case TEMP_IN -> "TEMPORARILY_AWAY".equals(status);
            default -> false;
        };
    }
}
