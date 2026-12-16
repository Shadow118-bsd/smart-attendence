package com.smartattendance.mobile.features.attendance;

import static org.junit.Assert.*;
import org.junit.Test;

public class CheckInFlowTest {
    @Test public void onlyOneSubmissionAfterBothChecksAndCamera() {
        var flow = new CheckInFlow();
        int token = flow.begin();
        assertFalse(flow.start(token, false, true, true));
        assertFalse(flow.start(token, true, false, true));
        assertFalse(flow.start(token, true, true, false));
        assertFalse(flow.submit(token));
        assertTrue(flow.start(token, true, true, true));
        assertFalse(flow.start(token, true, true, true));
        assertTrue(flow.submit(token));
        assertFalse(flow.submit(token));
        assertFalse(flow.canRestart());
    }

    @Test public void cancelledOrStaleCallbacksCannotStartOrSend() {
        var flow = new CheckInFlow();
        int token = flow.begin();
        flow.cancel();
        assertFalse(flow.start(token, true, true, true));
        int retry = flow.begin();
        assertTrue(flow.start(retry, true, true, true));
        assertFalse(flow.submit(token));
        flow.cancel();
        assertFalse(flow.submit(retry));
    }
}
