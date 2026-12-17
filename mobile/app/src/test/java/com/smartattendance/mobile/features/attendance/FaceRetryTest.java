package com.smartattendance.mobile.features.attendance;

import static org.junit.Assert.*;
import org.junit.Test;

public class FaceRetryTest {
    @Test public void onlyDefinitiveMismatchUnlocksSubmittedScan() {
        var flow = new CheckInFlow();
        int token = flow.begin();
        assertTrue(flow.start(token, true, true, true));
        assertTrue(flow.submit(token));
        flow.cancel();
        assertFalse(flow.canRestart());
        assertFalse(flow.reject(token - 1));
        assertTrue(flow.reject(token));
        assertFalse(flow.reject(token));
        int next = flow.begin();
        assertTrue(flow.start(next, true, true, true));
        assertFalse(flow.submit(token));
        assertTrue(flow.submit(next));
    }

    @Test public void suggestCorrectionFromThirdRejectionOnThisScreenOnly() {
        var retry = new FaceRetry();
        assertFalse(retry.recordRejection());
        assertFalse(retry.recordRejection());
        assertTrue(retry.recordRejection());
        assertTrue(retry.recordRejection());
        assertFalse(new FaceRetry().recordRejection());
    }
}
