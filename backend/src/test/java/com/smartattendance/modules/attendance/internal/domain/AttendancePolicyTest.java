package com.smartattendance.modules.attendance.internal.domain;

import com.smartattendance.modules.attendance.contracts.AttendanceContextPort.Branch;
import com.smartattendance.modules.attendance.internal.domain.AttendanceChecks.Gps;
import com.smartattendance.modules.attendance.internal.domain.AttendanceChecks.Wifi;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.Event;
import com.smartattendance.modules.attendance.internal.domain.AttendanceSession.Status;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class AttendancePolicyTest {
    private final Instant start = Instant.parse("2026-12-11T15:00:00Z");
    private final Instant end = Instant.parse("2026-12-11T23:00:00Z");

    @Test
    void br005AcceptsExactlyOneDayAfterScheduledEndAcrossLocalMidnight() {
        Instant deadline = end.plusSeconds(86_400);
        assertThatCode(() -> AttendanceChecks.timely(deadline, start, end)).doesNotThrowAnyException();
        assertThatThrownBy(() -> AttendanceChecks.timely(deadline.plusMillis(1), start, end))
                .hasMessage("OFFLINE_SYNC_EXPIRED");
    }

    @Test
    void rejectsImplausiblyFutureCapture() {
        assertThatThrownBy(() -> AttendanceChecks.timely(start, start.plusSeconds(121), end))
                .hasMessage("CLOCK_SKEW_EXCEEDED");
    }

    @Test
    void br001ChecksLocationAndWifiAgainstTheSelectedBranch() {
        Branch branch = new Branch(10.8, 106.7, 200, Set.of("AA:11:22:33:44:55"));
        Wifi allowed = new Wifi("aa:11:22:33:44:55");
        assertThatCode(() -> AttendanceChecks.branch(branch, new Gps(10.8, 106.7, false), allowed))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> AttendanceChecks.branch(branch, new Gps(10.81, 106.7, false), allowed))
                .hasMessage("OUTSIDE_GEOFENCE");
        assertThatThrownBy(() -> AttendanceChecks.branch(branch, new Gps(10.8, 106.7, true), allowed))
                .hasMessage("MOCK_LOCATION_REJECTED");
        assertThatThrownBy(() -> AttendanceChecks.branch(branch, new Gps(10.8, 106.7, false), new Wifi("aa:01:02:03:04:05")))
                .hasMessage("UNAPPROVED_WIFI_BSSID");
    }

    @Test
    void lateCheckoutUsesTheVerifiedCaptureTime() {
        AttendanceSession session = session().autoClose(end);
        Instant checkout = end.minusSeconds(60);
        AttendanceSession closed = session.transition(Event.CHECK_OUT, checkout, true, 10);
        assertThat(closed.status()).isEqualTo(Status.CHECKED_OUT);
        assertThat(closed.checkOut()).isEqualTo(checkout);
        assertThat(closed.earlyLeaveMinutes()).isEqualTo(1);
        assertThat(closed.workedMinutes()).isEqualTo(469);
    }

    @Test
    void br004HeartbeatDoesNotFlagABreakOrAuthorizedTempOut() {
        AttendanceSession session = session();
        Instant later = start.plusSeconds(60);
        var breakState = session.transition(Event.BREAK_START, later, true, 0)
                .transition(Event.HEARTBEAT, later.plusSeconds(1), false, 0);
        var outState = session.transition(Event.TEMP_OUT, later, true, 0)
                .transition(Event.HEARTBEAT, later.plusSeconds(1), false, 0);
        assertThat(breakState.status()).isEqualTo(Status.ON_BREAK);
        assertThat(outState.status()).isEqualTo(Status.TEMPORARILY_AWAY);
    }

    @Test
    void fixedBreakAndDisabledHeartbeatDoNotMarkViolations() {
        Instant breakStart = start.plusSeconds(60);
        Instant breakEnd = breakStart.plusSeconds(1_800);
        var fixed = AttendanceSession.open(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                start, end, "FIXED_WINDOW", new AttendanceSession.FixedBreak(breakStart, breakEnd), true, start);
        assertThat(fixed.transition(Event.HEARTBEAT, breakStart, false, 0).status()).isEqualTo(Status.ON_BREAK);
        assertThat(fixed.statusAt(breakEnd)).isEqualTo(Status.PRESENT);
        var disabled = AttendanceSession.open(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                start, end, "NONE", null, false, start);
        assertThat(disabled.transition(Event.HEARTBEAT, breakStart, false, 0).status()).isEqualTo(Status.PRESENT);
    }

    private AttendanceSession session() {
        return AttendanceSession.open(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                start, end, "FLEXIBLE_DURATION", null, true, start);
    }
}
