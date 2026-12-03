package com.smartattendance.mobile;

import com.smartattendance.mobile.core.evidence.MultiBranchAttendanceVerifier;
import com.smartattendance.mobile.core.local.AttendanceRecordEntity;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.sync.OfflineSyncPolicy;
import com.smartattendance.mobile.features.shifts.ShiftStateResolver;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Slice2MobileTest {

    private Slice1Api.BranchDto cafeBranch() {
        Slice1Api.BranchDto b = new Slice1Api.BranchDto();
        b.id = "br-cafe-q1";
        b.name = "Quán Cafe Q1";
        b.latitude = 10.7769;
        b.longitude = 106.7009;
        b.geofenceRadiusMeters = 150;
        b.approvedBssids = Collections.singletonList("00:1A:2B:3C:4D:5E");
        return b;
    }

    @Test
    public void multiBranchVerifier_valid3Factors_passes() {
        MultiBranchAttendanceVerifier.VerificationResult res = MultiBranchAttendanceVerifier.verifyForBranch(
                cafeBranch(), false, true, "00:1A:2B:3C:4D:5E",
                10.7770, 106.7010, false, true, true
        );
        assertTrue(res.isFullyValid());
        assertEquals(MultiBranchAttendanceVerifier.ErrorType.NONE, res.errorType);
    }

    @Test
    public void multiBranchVerifier_emergencyGpsOnlyMode_allowsCheckInWhenRouterReplaced() {
        MultiBranchAttendanceVerifier.VerificationResult res = MultiBranchAttendanceVerifier.verifyForBranch(
                cafeBranch(), true, false, "NEW:ROUTER:MAC",
                10.7770, 106.7010, false, true, true
        );
        assertTrue(res.isFullyValid());
        assertTrue(res.wifiPassed);
    }

    @Test
    public void multiBranchVerifier_blocksMockGpsAndOutsideRadius() {
        MultiBranchAttendanceVerifier.VerificationResult mockRes = MultiBranchAttendanceVerifier.verifyForBranch(
                cafeBranch(), false, true, "00:1A:2B:3C:4D:5E",
                10.7769, 106.7009, true, true, true
        );
        assertFalse(mockRes.isFullyValid());
        assertEquals(MultiBranchAttendanceVerifier.ErrorType.GPS_MOCK_DETECTED, mockRes.errorType);

        MultiBranchAttendanceVerifier.VerificationResult farRes = MultiBranchAttendanceVerifier.verifyForBranch(
                cafeBranch(), false, true, "00:1A:2B:3C:4D:5E",
                10.7900, 106.7009, false, true, true
        );
        assertFalse(farRes.isFullyValid());
        assertEquals(MultiBranchAttendanceVerifier.ErrorType.GPS_FAILED, farRes.errorType);
    }

    @Test
    public void offlineSyncPolicy_enforcesFifoBarrierAndDeadLetterCap() {
        assertTrue(OfflineSyncPolicy.isRetryableHttpCode(503));
        assertFalse(OfflineSyncPolicy.isRetryableHttpCode(422));
        assertEquals("PENDING", OfflineSyncPolicy.resolveNextStatus(false, 503, 1));
        assertEquals("FAILED", OfflineSyncPolicy.resolveNextStatus(false, 503, OfflineSyncPolicy.MAX_RETRIES));
        assertEquals("FAILED", OfflineSyncPolicy.resolveNextStatus(false, 422, 1));
        assertTrue(OfflineSyncPolicy.shouldStopBatchAfterFailure("CHECK_IN", "PENDING"));
        assertFalse(OfflineSyncPolicy.shouldStopBatchAfterFailure("HEARTBEAT", "PENDING"));
    }

    @Test
    public void shiftStateResolver_handlesSplitShiftsNightShiftBreakAndDeadLetterAlert() {
        AttendanceRecordEntity in1 = new AttendanceRecordEntity("e1", "cs1", "sh1", "CHECK_IN", "2026-12-03T07:00:00+07:00", "03/12/2026", "07:00:00", true, true, true);
        AttendanceRecordEntity brk = new AttendanceRecordEntity("e2", "cs1", "sh1", "BREAK_START", "2026-12-03T09:00:00+07:00", "03/12/2026", "09:00:00", true, true, true);
        ShiftStateResolver.ShiftSnapshot onBreak = ShiftStateResolver.resolve(Arrays.asList(brk, in1), "03/12/2026", "cs1", 1);
        assertEquals(ShiftStateResolver.ShiftPhase.ON_BREAK, onBreak.phase);
        assertTrue(onBreak.hasDeadLetterAlert());

        AttendanceRecordEntity out1 = new AttendanceRecordEntity("e3", "cs1", "sh1", "CHECK_OUT", "2026-12-03T11:00:00+07:00", "03/12/2026", "11:00:00", true, true, true);
        ShiftStateResolver.ShiftSnapshot readyForShift2 = ShiftStateResolver.resolve(Arrays.asList(out1, brk, in1), "03/12/2026", null, 0);
        assertEquals(ShiftStateResolver.ShiftPhase.READY_FOR_CHECK_IN, readyForShift2.phase);
        assertEquals(1, readyForShift2.completedShiftsToday);

        // Night shift crossing 00:00 -> still IN_SHIFT next day
        AttendanceRecordEntity nightIn = new AttendanceRecordEntity("e4", "cs2", "sh-night", "CHECK_IN", "2026-12-03T22:00:00+07:00", "03/12/2026", "22:00:00", true, true, true);
        ShiftStateResolver.ShiftSnapshot nextMorning = ShiftStateResolver.resolve(Collections.singletonList(nightIn), "04/12/2026", "cs2", 0);
        assertEquals(ShiftStateResolver.ShiftPhase.IN_SHIFT, nextMorning.phase);
    }
}
