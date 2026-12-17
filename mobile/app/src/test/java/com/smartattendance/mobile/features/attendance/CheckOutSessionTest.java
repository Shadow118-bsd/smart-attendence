package com.smartattendance.mobile.features.attendance;

import static org.junit.Assert.*;
import org.junit.Test;

public class CheckOutSessionTest {
    @Test public void offlineSessionMaySyncDuringScan() {
        var offline = new CheckOutSession(null, "local", "branch");
        assertTrue(offline.matches(offline));
        assertTrue(offline.matches(new CheckOutSession("server", "local", "branch")));
        var restored = new CheckOutSession("server", null, "branch");
        assertTrue(restored.matches(restored));
    }

    @Test public void missingOrReplacedSessionCannotReceiveScan() {
        var original = new CheckOutSession("server", "local", "branch");
        assertFalse(original.matches(new CheckOutSession("server", "local", "other")));
        assertFalse(original.matches(new CheckOutSession("other", "local", "branch")));
        assertFalse(original.matches(new CheckOutSession("server", "other", "branch")));
        assertFalse(original.matches(new CheckOutSession(null, null, null)));
        for (var invalid : new CheckOutSession[]{
                new CheckOutSession("", null, "branch"),
                new CheckOutSession(null, "local", null),
                new CheckOutSession("server", "local", "")}) {
            assertFalse(invalid.matches(invalid));
        }
    }
}
