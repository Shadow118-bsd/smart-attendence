package com.smartattendance.modules.attendance.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static com.smartattendance.modules.attendance.internal.domain.AttendanceFailure.Code.*;

public record AttendanceSession(UUID id, UUID clientSession, UUID shift, UUID branch,
                                Instant plannedStart, Instant plannedEnd, String breakPolicy, FixedBreak fixedBreak,
                                boolean heartbeatEnabled, Status status,
                                Instant checkIn, Instant checkOut, Instant lastEventAt, Instant autoClosedAt,
                                Status statusBeforeAutoClose, int workedMinutes, int earlyLeaveMinutes, int lateMinutes, long version) {
    public enum Status {
        PRESENT, ON_BREAK, TEMPORARILY_AWAY, OUT_OF_BOUNDS, PENDING_CORRECTION, CHECKED_OUT;

        public boolean isOpen() {
            return this != PENDING_CORRECTION && this != CHECKED_OUT;
        }
    }

    public enum Event {
        CHECK_IN, CHECK_OUT, TEMP_OUT, TEMP_IN, BREAK_START, BREAK_END, HEARTBEAT;

        public boolean requiresFace() {
            return this == CHECK_IN || this == CHECK_OUT || this == TEMP_OUT || this == TEMP_IN;
        }

        public boolean requiresLocation() {
            return this == CHECK_IN || this == CHECK_OUT || this == TEMP_IN;
        }
    }

    public record FixedBreak(Instant start, Instant end) {
        public FixedBreak {
            if (start == null || end == null || !end.isAfter(start)) {
                throw new IllegalArgumentException("Invalid fixed break schedule");
            }
        }

        boolean contains(Instant time) {
            return !time.isBefore(start) && time.isBefore(end);
        }
    }

    public static AttendanceSession open(UUID id, UUID clientSession, UUID shift, UUID branch, Instant start, Instant end,
                                         String breakPolicy, FixedBreak fixedBreak, boolean heartbeatEnabled, Instant capturedAt) {
        // FR-004: compare the recorded capture, including when an offline event arrives later.
        if (capturedAt.isBefore(start.minus(Duration.ofMinutes(15)))) {
            throw new AttendanceFailure(CHECK_IN_TOO_EARLY);
        }
        if (capturedAt.isAfter(end)) {
            throw new AttendanceFailure(EVENT_OUT_OF_ORDER);
        }
        Status initial = fixedBreak != null && fixedBreak.contains(capturedAt) ? Status.ON_BREAK : Status.PRESENT;
        return new AttendanceSession(id, clientSession, shift, branch, start, end, breakPolicy, fixedBreak,
                heartbeatEnabled, initial, capturedAt, null, capturedAt, null, null, 0, 0, minutesBetween(start, capturedAt), 0);
    }

    public AttendanceSession autoClose(Instant now) {
        return autoClosed(now, version + 1);
    }

    public AttendanceSession withSchedule(Instant start, Instant end, String policy, FixedBreak window, boolean heartbeat) {
        return new AttendanceSession(id, clientSession, shift, branch, start, end, policy, window, heartbeat, status,
                checkIn, checkOut, lastEventAt, autoClosedAt, statusBeforeAutoClose, workedMinutes, earlyLeaveMinutes,
                lateMinutes, version);
    }

    private AttendanceSession autoClosed(Instant now, long nextVersion) {
        return new AttendanceSession(id, clientSession, shift, branch, plannedStart, plannedEnd, breakPolicy, fixedBreak,
                heartbeatEnabled, Status.PENDING_CORRECTION, checkIn, null, lastEventAt, now, status, workedMinutes,
                earlyLeaveMinutes, lateMinutes, nextVersion);
    }

    public AttendanceSession transition(Event event, Instant captured, boolean inside, int nonWorkMinutes) {
        if (captured.isBefore(lastEventAt)) {
            throw new AttendanceFailure(EVENT_OUT_OF_ORDER);
        }
        if (event == Event.CHECK_OUT && (status.isOpen() || status == Status.PENDING_CORRECTION && autoClosedAt != null)) {
            int worked = Math.max(0, minutesBetween(regularStart(checkIn), captured) - nonWorkMinutes);
            return new AttendanceSession(id, clientSession, shift, branch, plannedStart, plannedEnd, breakPolicy, fixedBreak,
                    heartbeatEnabled, Status.CHECKED_OUT, checkIn, captured, captured, autoClosedAt, statusBeforeAutoClose,
                    worked, minutesBetween(captured, plannedEnd), lateMinutes, version + 1);
        }
        if (!status.isOpen()) {
            if (status != Status.PENDING_CORRECTION || statusBeforeAutoClose == null || captured.isAfter(autoClosedAt)) {
                throw new AttendanceFailure(SESSION_ALREADY_CLOSED);
            }
            // An offline event that precedes auto-close can fill the shift's timeline without reopening the session.
            AttendanceSession historical = new AttendanceSession(id, clientSession, shift, branch, plannedStart,
                    plannedEnd, breakPolicy, fixedBreak, heartbeatEnabled, statusBeforeAutoClose, checkIn, checkOut,
                    lastEventAt, null, null, workedMinutes, earlyLeaveMinutes, lateMinutes, version);
            AttendanceSession next = historical.transition(event, captured, inside, nonWorkMinutes);
            return next.autoClosed(autoClosedAt, next.version());
        }
        Status current = statusAt(captured);
        Status next = switch (event) {
            case TEMP_OUT -> require(current, Status.PRESENT, Status.TEMPORARILY_AWAY);
            case TEMP_IN -> {
                if (current != Status.OUT_OF_BOUNDS && current != Status.TEMPORARILY_AWAY) {
                    throw new AttendanceFailure(INVALID_SESSION_TRANSITION);
                }
                yield fixedBreak != null && fixedBreak.contains(captured) ? Status.ON_BREAK : Status.PRESENT;
            }
            case BREAK_START -> requireFlexible(current, Status.PRESENT, Status.ON_BREAK);
            case BREAK_END -> requireFlexible(current, Status.ON_BREAK, Status.PRESENT);
            case HEARTBEAT -> heartbeat(current, inside);
            default -> throw new AttendanceFailure(INVALID_SESSION_TRANSITION);
        };
        return new AttendanceSession(id, clientSession, shift, branch, plannedStart, plannedEnd, breakPolicy, fixedBreak,
                heartbeatEnabled, next, checkIn, checkOut, captured, autoClosedAt, statusBeforeAutoClose, workedMinutes, earlyLeaveMinutes,
                lateMinutes, version + 1);
    }

    public Status statusAt(Instant time) {
        if (fixedBreak == null || !status.isOpen() || status == Status.TEMPORARILY_AWAY) {
            return status;
        }
        if (fixedBreak.contains(time)) {
            return Status.ON_BREAK;
        }
        return status == Status.ON_BREAK ? Status.PRESENT : status;
    }

    private static Status require(Status current, Status from, Status target) {
        if (current != from) {
            throw new AttendanceFailure(INVALID_SESSION_TRANSITION);
        }
        return target;
    }

    private Status requireFlexible(Status current, Status from, Status target) {
        if (!"FLEXIBLE_DURATION".equals(breakPolicy)) {
            throw new AttendanceFailure(INVALID_SESSION_TRANSITION);
        }
        return require(current, from, target);
    }

    // BR-004. Do not register an absence during a flexible break or authorized TEMP_OUT.
    private Status heartbeat(Status current, boolean inside) {
        if (!heartbeatEnabled || current == Status.ON_BREAK || current == Status.TEMPORARILY_AWAY) {
            return current;
        }
        return inside ? Status.PRESENT : Status.OUT_OF_BOUNDS;
    }

    public Instant regularStart(Instant actualStart) {
        return actualStart.isBefore(plannedStart) ? plannedStart : actualStart;
    }

    static int minutesBetween(Instant from, Instant to) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, Duration.between(from, to).toMinutes()));
    }
}
