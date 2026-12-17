package com.smartattendance.mobile.core.sync;

import static org.junit.Assert.*;
import org.junit.Test;

public class TemporaryReceiptTest {
    @Test public void requiresMatchingSessionOutcomeAndTransition() {
        assertTrue(CheckoutPolicy.acceptsTemporary("TEMP_OUT", null, "local",
                "server", "local", "ACCEPTED", "TEMPORARILY_AWAY"));
        for (String status : new String[]{"PRESENT", "ON_BREAK"}) {
            assertTrue(CheckoutPolicy.acceptsTemporary("TEMP_IN", "server", null,
                    "server", null, "ACCEPTED", status));
            assertFalse(CheckoutPolicy.acceptsTemporary("TEMP_OUT", "server", null,
                    "server", null, "ACCEPTED", status));
            assertFalse(CheckoutPolicy.acceptsTemporary("TEMP_IN", "server", "local",
                    "other", "local", "ACCEPTED", status));
            assertFalse(CheckoutPolicy.acceptsTemporary("TEMP_IN", null, "local",
                    "server", "other", "ACCEPTED", status));
            assertFalse(CheckoutPolicy.acceptsTemporary("TEMP_IN", "server", "local",
                    "server", "local", "PENDING_REVIEW", status));
        }
    }
}
