package com.smartattendance.mobile.features.attendance;

import static org.junit.Assert.*;
import org.junit.Test;

public class AttendanceScanModeTest {
    @Test public void onlyDepartureCanScanWithoutLocation() {
        for (var mode : AttendanceScanMode.values()) {
            var flow = new CheckInFlow(mode);
            int token = flow.begin();
            assertFalse(flow.start(token, false, true, true));
            if (mode == AttendanceScanMode.TEMP_OUT) {
                assertTrue(flow.start(token, true, false, false));
            } else {
                assertFalse(flow.start(token, true, true, false));
                assertFalse(flow.start(token, true, false, true));
                assertTrue(flow.start(token, true, true, true));
            }
            assertTrue(flow.submit(token));
            assertFalse(flow.submit(token));
            assertTrue(flow.reject(token));
            assertFalse(flow.submit(token));
        }
    }

    @Test public void temporaryActionsRespectSessionAndPendingOrder() {
        var out = AttendanceScanMode.TEMP_OUT;
        var in = AttendanceScanMode.TEMP_IN;
        assertTrue(out.allows("PRESENT", null));
        assertFalse(in.allows("PRESENT", null));
        assertFalse(out.allows("PRESENT", "TEMP_OUT"));
        assertTrue(in.allows("PRESENT", "TEMP_OUT"));
        assertFalse(in.allows("TEMPORARILY_AWAY", "TEMP_IN"));
        assertTrue(in.allows("TEMPORARILY_AWAY", null));
        for (String status : new String[]{"ON_BREAK", "OUT_OF_BOUNDS", "CHECKED_OUT", null}) {
            assertFalse(out.allows(status, null));
            assertFalse(in.allows(status, null));
        }
        assertFalse(out.allows("PRESENT", "CHECK_OUT"));
        assertFalse(in.allows("TEMPORARILY_AWAY", "CHECK_OUT"));
        assertFalse(out.validReason("   "));
        assertFalse(out.validReason(null));
        assertFalse(out.validReason("\u2003"));
        assertTrue(out.validReason("a".repeat(500)));
        assertFalse(out.validReason("a".repeat(501)));
        assertTrue(out.validReason("Đi giao hồ sơ"));
        assertTrue(in.validReason(null));
    }
}
