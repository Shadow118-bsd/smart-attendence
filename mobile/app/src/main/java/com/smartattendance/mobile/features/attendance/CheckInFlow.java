package com.smartattendance.mobile.features.attendance;

// Implements: FR-004. Main thread only. Invalidate late camera and location callbacks on exit.
final class CheckInFlow {
    private enum Phase { IDLE, CHECKING, SCANNING, SUBMITTED }
    private Phase phase = Phase.IDLE;
    private int generation;
    private final AttendanceScanMode mode;

    CheckInFlow() {
        this(AttendanceScanMode.CHECK_IN);
    }

    CheckInFlow(AttendanceScanMode mode) {
        this.mode = mode;
    }

    boolean canRestart() { return phase == Phase.IDLE; }

    int begin() {
        if (!canRestart()) throw new IllegalStateException("Check-in already started");
        phase = Phase.CHECKING;
        return ++generation;
    }

    boolean checking(int token) { return generation == token && phase == Phase.CHECKING; }
    boolean scanning(int token) { return generation == token && phase == Phase.SCANNING; }
    boolean submitted() { return phase == Phase.SUBMITTED; }

    boolean start(int token, boolean ready, boolean wifi, boolean gps) {
        if (!checking(token) || !ready || (mode.needsLocation() && (!wifi || !gps))) return false;
        phase = Phase.SCANNING;
        return true;
    }

    boolean submit(int token) {
        if (!scanning(token)) return false;
        phase = Phase.SUBMITTED;
        return true;
    }

    boolean reject(int token) {
        if (!submitted() || token != generation) return false;
        phase = Phase.IDLE;
        return true;
    }

    void cancel() {
        if (!submitted()) phase = Phase.IDLE;
    }
}
