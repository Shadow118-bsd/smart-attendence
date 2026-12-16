package com.smartattendance.mobile.features.attendance;

import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.*;

public class CheckInWindowTest {
    @Test public void opensAt0715For0730ShiftIncludingAcrossMidnight() {
        assertEquals(Instant.parse("2026-12-17T00:15:00Z"),
                CheckInWindow.opensAt("2026-12-17T07:30:00+07:00"));
        assertEquals(Instant.parse("2026-12-16T16:50:00Z"),
                CheckInWindow.opensAt("2026-12-17T00:05:00+07:00"));
    }
}
