package com.smartattendance.mobile.core.sync;

import org.junit.Test;
import static org.junit.Assert.*;

public class CheckoutPolicyTest {
    @Test public void onlyFinalReceiptsForTheRequestedSessionAreAccepted() {
        for (String value : new String[]{"CHECKED_OUT", "PENDING_REVIEW"}) {
            assertTrue(CheckoutPolicy.accepts(value, "s", "s"));
            assertTrue(CheckoutPolicy.accepts(value, null, "s"));
            assertFalse(CheckoutPolicy.accepts(value, "s", "other"));
            assertFalse(CheckoutPolicy.accepts(value, null, null));
        }
        assertFalse(CheckoutPolicy.accepts("ACCEPTED", "s", "s"));
        assertFalse(CheckoutPolicy.accepts(null, "s", "s"));
    }

    @Test public void matchesOfflineRestoredAndUpgradedSessionsWithoutClearingAnother() {
        assertTrue(CheckoutPolicy.same("s", null, "s", null));
        assertTrue(CheckoutPolicy.same(null, "c", "s", "c"));
        assertTrue(CheckoutPolicy.same(null, "c", null, "c"));
        assertTrue(CheckoutPolicy.same("s", "c", "s", null));
        assertFalse(CheckoutPolicy.same("s", "c", "s", "other"));
        assertFalse(CheckoutPolicy.same("s", "c", "other", "c"));
        assertFalse(CheckoutPolicy.same(null, null, null, null));
        assertFalse(CheckoutPolicy.same("", "", "", ""));
        assertFalse(CheckoutPolicy.same(null, "c", "s", null));
    }
}
