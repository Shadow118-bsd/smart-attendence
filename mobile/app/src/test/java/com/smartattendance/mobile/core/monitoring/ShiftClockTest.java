package com.smartattendance.mobile.core.monitoring;

import static org.junit.Assert.*;
import org.junit.Test;

public class ShiftClockTest {
    @Test public void resumeDoesNotSendAnExtraHeartbeatOrWaitPastDeadline() {
        String previous = "1970-01-01T00:01:00Z";
        assertEquals(240, ShiftClock.nextBeat(91, previous, 3));
        assertEquals(361, ShiftClock.nextBeat(361, previous, 5));
        assertEquals(120, ShiftClock.nextBeat(120, null, 3));
    }

    @Test public void cumulativeBreakAndWarningBoundaries() {
        ShiftClock c = new ShiftClock();
        c.maxBreakMinutes = 30;
        c.completedBreakSeconds = 600;
        c.breakStartedAt = "1970-01-01T00:01:00Z";
        assertEquals(1200, c.breakLeft(60));
        assertNull(c.reminder("FLEXIBLE_DURATION", "ON_BREAK", 959));
        assertTrue(c.reminder("FLEXIBLE_DURATION", "ON_BREAK", 960).contains("5 phút"));
        assertTrue(c.reminder("FLEXIBLE_DURATION", "ON_BREAK", 1260).contains("Hết"));
        assertTrue(c.reminder("FLEXIBLE_DURATION", "ON_BREAK", 1320).contains("quá"));
        assertFalse(c.canRest("NONE", "PRESENT", 60));
        assertFalse(c.canRest("FIXED_WINDOW", "PRESENT", 60));
        assertFalse(c.canRest("FLEXIBLE_DURATION", "PRESENT", 1320));
    }

    @Test public void lateReturnRemainsAvailableAndUnboundedTripsHaveNoDeadline() {
        ShiftClock c = new ShiftClock();
        c.tempOutStartedAt = "1970-01-01T00:01:00Z";
        c.tempOutCount = 2;
        assertFalse(c.canLeave(2));
        assertFalse(c.canLeave(0));
        assertTrue(c.canLeave(null));
        assertNull(c.reminder("NONE", "TEMPORARILY_AWAY", 840));
        c.maxTempOutMinutes = 15;
        assertTrue(c.reminder("NONE", "TEMPORARILY_AWAY", 840).contains("2 phút"));
        assertNull(c.reminder("NONE", "PRESENT", 960));
        assertTrue(c.reminder("NONE", "TEMPORARILY_AWAY", 1020).contains("quá"));
    }

    @Test public void fixedBreakIsHalfOpenAndDoesNotBecomeAnOverrun() {
        ShiftClock c = new ShiftClock();
        c.fixedBreakStartAt = "1970-01-01T00:01:00Z";
        c.fixedBreakEndAt = "1970-01-01T00:31:00Z";
        assertTrue(c.fixedAt(60));
        assertFalse(c.fixedAt(1860));
        assertNull(c.reminder("FIXED_WINDOW","ON_BREAK",1920));
    }
}
