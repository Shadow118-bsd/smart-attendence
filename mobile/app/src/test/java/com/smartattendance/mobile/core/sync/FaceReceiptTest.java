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
}
