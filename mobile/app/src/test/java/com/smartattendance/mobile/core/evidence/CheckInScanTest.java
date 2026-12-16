package com.smartattendance.mobile.core.evidence;

import static org.junit.Assert.*;
import org.junit.Test;

public class CheckInScanTest {
    @Test public void frontPreviewAcceptsOnlyThePromptedSideInEitherOrder() {
        for (int sign : new int[]{1, -1}) {
            var mode = FaceBiometricService.ScanMode.CHECK_IN;
            var scan = new FaceScanStateMachine(mode.continuous, 0, () -> sign > 0);
            frame(scan, 0, 0);
            frame(scan, 500, 0);
            assertEquals(2, scan.step());
            assertTrue(scan.hint().contains(sign > 0 ? "→" : "←"));
            frame(scan, 600, mode.yaw(16 * sign));
            frame(scan, 1100, mode.yaw(12 * -sign));
            assertEquals(2, scan.step());
            frame(scan, 1200, mode.yaw(-16 * sign));
            assertEquals(3, scan.step());
            assertTrue(scan.hint().contains(sign > 0 ? "←" : "→"));
            frame(scan, 1300, mode.yaw(-16 * sign));
            assertEquals(3, scan.step());
            frame(scan, 1400, mode.yaw(16 * sign));
            assertEquals(4, scan.step());
            for (int t = 1500; t < 2200; t += 100) assertFalse(frame(scan, t, 0));
            assertTrue(frame(scan, 2200, 0));
        }
    }

    private boolean frame(FaceScanStateMachine scan, long ms, float yaw) {
        return scan.face(ms, 7, yaw, (int) Math.abs(yaw), EyeHold.State.OPEN, null, ms * 1_000_000);
    }

    @Test public void otherModesRetainTheirExistingPolicies() {
        var other = FaceBiometricService.ScanMode.SESSION_ACTION;
        assertFalse(other.continuous);
        assertEquals(15f, other.yaw(15), 0f);
        var enroll = FaceBiometricService.ScanMode.ENROLL;
        assertTrue(enroll.continuous);
        assertEquals(-15f, enroll.yaw(15), 0f);
        var replace = FaceBiometricService.ScanMode.REPLACE;
        assertFalse(replace.continuous);
        assertEquals(-15f, replace.yaw(15), 0f);
    }
}
