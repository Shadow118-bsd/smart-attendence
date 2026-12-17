package com.smartattendance.mobile.core.sync;

import static org.junit.Assert.*;
import org.junit.Test;

public class FaceReceiptTest {
    @Test public void onlyDefinitiveServerMismatchAllowsRescanning() {
        String mismatch = OfflineSyncPolicy.FACE_MISMATCH;
        assertEquals(mismatch, OfflineSyncPolicy.rejectionReason(422, mismatch, null, "fallback"));
        assertEquals("FAILED", OfflineSyncPolicy.resolveNextStatus(false, 422, 1));
        assertEquals("PENDING", OfflineSyncPolicy.resolveNextStatus(false, 503, 1));
        for (int status : new int[]{401, 403, 409, 429, 500, 503}) {
            assertEquals("fallback", OfflineSyncPolicy.rejectionReason(status, mismatch, mismatch, "fallback"));
        }
        assertEquals("fallback", OfflineSyncPolicy.rejectionReason(422, "OTHER", mismatch, "fallback"));
        assertEquals("other", OfflineSyncPolicy.rejectionReason(422, null, "other", "fallback"));
    }

    @Test public void immediateClientRejectionsDoNotEnterDeadLetterQueue() {
        assertEquals("REJECTED", OfflineSyncPolicy.resolveNextStatus(false, 400, 1, "INVALID_REQUEST"));
        assertEquals("REJECTED", OfflineSyncPolicy.resolveNextStatus(false, 409, 1, "INVALID_SESSION_TRANSITION"));
        assertEquals("REJECTED", OfflineSyncPolicy.resolveNextStatus(false, 422, 1, OfflineSyncPolicy.FACE_MISMATCH));
        assertEquals("FAILED", OfflineSyncPolicy.resolveNextStatus(false, 422, 1, "OFFLINE_SYNC_EXPIRED"));
        assertEquals("FAILED", OfflineSyncPolicy.resolveNextStatus(false, 503, OfflineSyncPolicy.MAX_RETRIES, null));
        assertEquals("PENDING", OfflineSyncPolicy.resolveNextStatus(false, 503, 1, null));
        assertEquals("SYNCED", OfflineSyncPolicy.resolveNextStatus(true, 200, 0, null));
    }
}
