package com.smartattendance.mobile.core.evidence;

import org.junit.Test;
import static org.junit.Assert.*;

public class FaceScanStateMachineTest {
    private final FaceScanStateMachine scan = new FaceScanStateMachine(true, 0, () -> true);

    private static boolean sample(FaceScanStateMachine machine, long ms, Integer id,
            float yaw, int pose, boolean open, String adjustment) {
        return machine.face(ms, id, yaw, pose, open ? EyeHold.State.OPEN : EyeHold.State.CLOSED,
                adjustment, ms * 1_000_000L);
    }

    private static void holdOpen(FaceScanStateMachine machine, long start) {
        for (int i = 0; i < 4; i++) {
            assertFalse(sample(machine, start + i * 175, 7, 0, 0, true, null));
        }
        assertTrue(sample(machine, start + 700, 7, 0, 0, true, null));
    }

    @Test public void eyeScoresMustBeValidAndBothAtThreshold() {
        assertEquals(EyeHold.State.OPEN, EyeHold.classify(.75f, .75f));
        assertEquals(EyeHold.State.UNCERTAIN, EyeHold.classify(.749f, 1f));
        assertEquals(EyeHold.State.CLOSED, EyeHold.classify(.1f, 1f));
        assertEquals(EyeHold.State.CLOSED, EyeHold.classify(1f, .1f));
        assertEquals(EyeHold.State.UNKNOWN, EyeHold.classify(null, 1f));
        assertEquals(EyeHold.State.UNKNOWN, EyeHold.classify(1f, null));
        assertEquals(EyeHold.State.UNKNOWN, EyeHold.classify(Float.NaN, 1f));
    }

    @Test public void fourOpenFramesAndSevenHundredMillisecondsAreBothRequired() {
        var hold = new EyeHold();
        for (long ms : new long[]{0, 350, 700}) {
            assertFalse(hold.observe(EyeHold.State.OPEN, ms * 1_000_000L));
        }
        assertTrue(hold.observe(EyeHold.State.OPEN, 710_000_000L));
        hold.reset();
        for (long ms : new long[]{0, 175, 350, 525, 699}) {
            assertFalse(hold.observe(EyeHold.State.OPEN, ms * 1_000_000L));
        }
        assertTrue(hold.observe(EyeHold.State.OPEN, 700_000_000L));
    }

    @Test public void staleDuplicateOrSeparatedFramesCannotFinish() {
        for (long last : new long[]{500, 600, 1101}) {
            var hold = new EyeHold();
            for (long ms : new long[]{0, 200, 400, 600, last, last + 200}) {
                assertFalse(hold.observe(EyeHold.State.OPEN, ms * 1_000_000L));
            }
        }
    }

    @Test public void cameraGapsAtLimitStillAllowFourSamplesWithinWindow() {
        var hold = new EyeHold();
        for (long ms : new long[]{0, 500, 1000}) {
            assertFalse(hold.observe(EyeHold.State.OPEN, ms * 1_000_000L));
        }
        assertTrue(hold.observe(EyeHold.State.OPEN, 1_500_000_000L));
        assertEquals(100, hold.progress());
        assertFalse(hold.observe(EyeHold.State.OPEN, 2_000_000_001L));
        assertTrue(hold.interrupted());
        assertEquals(0, hold.progress());
    }

    @Test public void oneUncertainFrameCanRecoverOnlyAfterTwoOpenFrames() {
        var hold = new EyeHold();
        for (long ms : new long[]{0, 200, 400}) {
            assertFalse(hold.observe(EyeHold.State.OPEN, ms * 1_000_000L));
        }
        assertFalse(hold.observe(EyeHold.State.UNCERTAIN, 600_000_000L));
        assertFalse(hold.observe(EyeHold.State.OPEN, 800_000_000L));
        assertTrue(hold.observe(EyeHold.State.OPEN, 900_000_000L));
    }

    @Test public void uncertainFramesExpireAndNeverCountAsOpen() {
        var hold = new EyeHold();
        for (long ms : new long[]{0, 250, 500, 750, 1000, 1250, 1500}) {
            var state = ms == 0 || ms == 500 ? EyeHold.State.UNCERTAIN : EyeHold.State.OPEN;
            assertFalse(hold.observe(state, ms * 1_000_000L));
        }
        assertTrue(hold.observe(EyeHold.State.OPEN, 1_501_000_000L));
    }

    @Test public void brokenEyeHoldResetsOnlyTheFinalWindow() {
        for (int reason = 0; reason < 5; reason++) {
            var machine = new FaceScanStateMachine(true, 0, () -> true);
            sample(machine, 0, 7, 0, 0, true, null);
            sample(machine, 500, 7, 0, 0, true, null);
            sample(machine, 510, 7, 15, 15, true, null);
            sample(machine, 520, 7, -15, 15, true, null);
            for (long ms : new long[]{600, 800, 1000, 1200}) {
                assertFalse(sample(machine, ms, 7, 0, 0, true, null));
            }
            var eyes = switch (reason) {
                case 0 -> EyeHold.State.CLOSED;
                case 1 -> EyeHold.State.UNKNOWN;
                case 2 -> EyeHold.State.UNCERTAIN;
                default -> EyeHold.State.OPEN;
            };
            assertFalse(machine.face(1300, 7, reason == 3 ? 9 : 0, 9, eyes,
                    reason == 4 ? "Quá xa" : null, 1_300_000_000L));
            assertEquals(4, machine.step());
            if (reason == 2) {
                assertFalse(sample(machine, 1400, 7, 0, 0, true, null));
                assertTrue(sample(machine, 1500, 7, 0, 0, true, null));
            } else {
                assertEquals(0, machine.eyeProgress());
                holdOpen(machine, 1400);
            }
        }
    }

    @Test public void singleAttemptStillAcceptsOneOpenFinalFrame() {
        var single = new FaceScanStateMachine(false, 0, () -> true);
        sample(single, 1, 7, 0, 0, true, null);
        sample(single, 2, 7, 15, 15, true, null);
        sample(single, 3, 7, -15, 15, true, null);
        assertFalse(sample(single, 4, 7, 0, 0, false, null));
        assertTrue(sample(single, 5, 7, 0, 0, true, null));
    }

    private void startChallenge(long time) {
        frame(time, 0);
        frame(time + 500, 0);
        assertEquals(2, scan.step());
    }

    @Test public void visibleProgressDistinguishesSetupHoldAndAutomaticRestart() {
        assertEquals(0, scan.displayStep());
        frame(10, 0);
        assertEquals(1, scan.displayStep());
        scan.missing(20, false);
        assertEquals(0, scan.displayStep());
        assertFalse(scan.hint().contains("Giữ yên"));
        startChallenge(30);
        assertEquals(2, scan.displayStep());
        scan.missing(540, false);
        assertTrue(scan.restarting());
        assertEquals(0, scan.displayStep());
        assertTrue(scan.hint().contains("mất dấu"));
        frame(1539, 0);
        assertEquals(0, scan.displayStep());
        frame(1540, 0);
        assertFalse(scan.restarting());
        assertEquals(1, scan.displayStep());
    }

    @Test public void poorFinalFrameCanRetryWithoutLosingTurnsOrBypassingOpenEyes() {
        startChallenge(0);
        frame(501, 18);
        frame(502, -15);
        holdOpen(scan, 503);
        scan.poorFrame("Ảnh mờ");
        assertEquals("Ảnh mờ", scan.hint());
        assertEquals(4, scan.step());
        assertFalse(sample(scan, 1204, 7, 0, 0, true, null));
        assertFalse(sample(scan, 1205, 7, 0, 0, false, null));
        holdOpen(scan, 1206);
        assertEquals(18, scan.peakPose());
    }

    @Test public void singleShotStillStartsImmediatelyAndDoesNotRestartAfterExcessPose() {
        var single = new FaceScanStateMachine(false, 0, () -> true);
        assertEquals(1, single.displayStep());
        sample(single, 1, 7, 0, 0, true, null);
        assertEquals(2, single.displayStep());
        sample(single, 2, 7, 31, 31, true, null);
        assertTrue(single.failed());
        assertFalse(sample(single, 3000, 7, 15, 15, true, null));
        assertTrue(single.failed());
    }

    @Test public void everyBreakRestartsTheStabilityWindow() {
        for (int issue = 0; issue < 6; issue++) {
            var s = new FaceScanStateMachine(true, 0, () -> false);
            sample(s, 0, 7, 0, 0, true, null);
            switch (issue) {
                case 0 -> s.missing(499, false);
                case 1 -> s.multiple(499, true);
                case 2 -> sample(s, 499, 7, 9, 9, true, null);
                case 3 -> sample(s, 499, null, 0, 0, true, null);
                case 4 -> sample(s, 499, 7, 0, 0, true, "Lệch tâm");
                case 5 -> sample(s, 499, 8, 0, 0, true, null);
            }
            sample(s, 500, 7, 0, 0, true, null);
            sample(s, 999, 7, 0, 0, true, null);
            assertEquals(1, s.step());
            sample(s, 1000, 7, 0, 0, true, null);
            assertEquals(2, s.step());
        }
    }

    @Test public void preparationDoesNotConsumeTheChallengeDeadline() {
        scan.missing(60_000, false);
        scan.multiple(90_000, true);
        frame(120_000, 0);
        frame(120_499, 0);
        assertEquals(1, scan.step());
        frame(120_500, 0);
        assertEquals(2, scan.step());
        frame(140_500, 16);
        assertEquals(3, scan.step());
        frame(140_501, -16);
        assertEquals(1, scan.step());
        assertTrue(scan.hint().contains("Hết thời gian"));
    }

    @Test public void preparationRequiresSameCenteredTrackedFaceForHalfASecond() {
        frame(0, 0);
        sample(scan, 490, 7, 0, 0, true, "Quá xa");
        frame(500, 0);
        scan.multiple(990, true);
        frame(1000, 0);
        scan.missing(1499, false);
        frame(1500, 0);
        frame(1999, 9);
        frame(2000, 0);
        sample(scan, 2499, 8, 0, 0, true, null);
        sample(scan, 2998, 8, 0, 0, true, null);
        assertEquals(1, scan.step());
        assertFalse(scan.needsHelp());
        sample(scan, 2999, 8, 0, 0, true, null);
        assertEquals(2, scan.step());
    }

    @Test public void wrongDirectionAndPartialTurnCorrectWithoutResetting() {
        startChallenge(0);
        frame(510, -15);
        frame(910, -15);
        assertTrue(scan.hint().contains("phải"));
        assertTrue(scan.warning());
        frame(920, 12);
        frame(1320, 12);
        assertTrue(scan.hint().contains("thêm"));
        assertEquals(2, scan.step());
        frame(1330, 13);
        assertEquals(3, scan.step());
        frame(1340, 26);
        frame(1740, 26);
        assertTrue(scan.hint().contains("giữa"));
        frame(1750, -30);
        assertEquals(4, scan.step());
        assertEquals(30, scan.peakPose());
        assertFalse(sample(scan, 1760, 7, 0, 0, false, null));
        holdOpen(scan, 1770);
    }

    @Test public void preparationPoseDoesNotContaminateTheSignedPeak() {
        frame(10, 30);
        frame(20, 31);
        startChallenge(30);
        assertEquals(0, scan.peakPose());
        frame(540, 16);
        sample(scan, 550, 7, 0, 31, true, "Quá xa");
        assertEquals(1, scan.step());
        assertEquals(0, scan.peakPose());
        assertTrue(scan.hint().contains("quá"));
    }

    @Test public void adjustmentCannotPauseOrExtendAnActiveAttempt() {
        startChallenge(0);
        sample(scan, 20499, 7, 16, 16, true, "Quá xa");
        sample(scan, 20501, 7, 16, 16, true, "Quá xa");
        assertEquals(1, scan.step());
        assertEquals(0, scan.peakPose());
        assertTrue(scan.hint().contains("Hết thời gian"));
    }

    private static FaceScene scene(int... widths) {
        var scene = new FaceScene(1000, 1000);
        for (int w : widths) scene.add(w, 500, 500);
        return scene;
    }

    @Test public void smallSecondaryFacesAreOnlyAHintRegardlessOfDetectionOrder() {
        assertTrue(scene(400, 60).possibleBackground());
        assertTrue(scene(60, 400).possibleBackground());
        assertTrue(scene(60, 50, 400).possibleBackground());
        assertFalse(scene(400, 60, 300).possibleBackground());
        assertFalse(scene(60, 60).possibleBackground());
        assertFalse(scene(60).possibleBackground());
        assertFalse(scene(400, 400).possibleBackground());
    }

    @Test public void sizeThresholdsAreStrictAndPrimaryMustBeCentered() {
        assertTrue(scene(200, 59).possibleBackground());
        assertFalse(scene(200, 60).possibleBackground());
        assertFalse(scene(199, 50).possibleBackground());
        assertTrue(scene(400, 99).possibleBackground());
        assertFalse(scene(400, 100).possibleBackground());
        var edge = new FaceScene(1000, 1000);
        edge.add(400, 900, 500);
        edge.add(60, 500, 500);
        assertFalse(edge.possibleBackground());
        var outside = scene(400);
        outside.add(50, 50, 50);
        assertTrue(outside.possibleBackground());
    }

    @Test public void backgroundWarningIsStableAndClearsWhenOnlyOneFaceRemains() {
        scan.multiple(0, true);
        scan.multiple(399, true);
        assertFalse(scan.warning());
        scan.multiple(400, true);
        assertEquals("Hãy đổi góc camera", scan.hint());
        assertEquals(1, scan.step());
        scan.multiple(410, false);
        assertEquals("Hãy đổi góc camera", scan.hint());
        scan.multiple(810, false);
        assertEquals("Phát hiện nhiều khuôn mặt", scan.hint());
        frame(900, 0);
        frame(1400, 0);
        assertEquals(2, scan.step());
        assertFalse(scan.warning());
    }

    @Test public void extraFaceAtFinalStepInvalidatesAllProgressEvenIfTiny() {
        startChallenge(0);
        frame(501, 16);
        frame(502, -16);
        assertEquals(4, scan.step());
        scan.multiple(503, true);
        assertEquals(1, scan.step());
        assertEquals(0, scan.peakPose());
        assertEquals("Hãy đổi góc camera", scan.hint());
        assertFalse(sample(scan, 1503, 7, 0, 0, true, null));
        assertFalse(sample(scan, 2003, 7, 0, 0, true, null));
        assertEquals(2, scan.step());
    }

    @Test public void singleShotNeverIgnoresSmallSecondaryFace() {
        var single = new FaceScanStateMachine(false, 0, () -> true);
        single.multiple(0, true);
        assertTrue(single.failed());
    }

    @Test public void multipleFacesGiveActionableGuidanceWithoutAdvancing() {
        scan.missing(0, true);
        assertFalse(scan.warning());
        scan.missing(400, true);
        assertEquals("Phát hiện nhiều khuôn mặt", scan.hint());
        assertEquals(1, scan.step());
        assertFalse(scan.failed());
        startChallenge(450);
    }

    @Test public void multipleFacesStillFailSingleAttemptEvenBeforeFirstStep() {
        var single = new FaceScanStateMachine(false, 0, () -> true);
        single.missing(10, true);
        assertTrue(single.failed());
    }

    @Test public void mirrorFrontCameraYawToMatchTheVisibleArrow() {
        assertEquals(16f, FaceScanStateMachine.previewYaw(-16f), 0f);
        assertEquals(-17f, FaceScanStateMachine.previewYaw(17f), 0f);
    }

    @Test public void restartDrawsANewChallengeAndRequiresANewStraightFrame() {
        var turns = new java.util.ArrayDeque<>(java.util.Arrays.asList(true, false));
        var s = new FaceScanStateMachine(true, 0, turns::remove);
        sample(s, 1, 7, 0, 0, true, null);
        sample(s, 501, 7, 0, 0, true, null);
        assertTrue(s.hint().contains("phải"));
        sample(s, 502, null, 16, 16, true, null);
        sample(s, 1502, 9, 17, 17, true, null);
        assertEquals(1, s.step());
        sample(s, 1503, 9, 0, 0, true, null);
        sample(s, 2003, 9, 0, 0, true, null);
        assertTrue(s.hint().contains("trái"));
        assertEquals(2, s.step());
    }

    private void frame(long time, float yaw) {
        sample(scan, time, 7, yaw, (int) Math.ceil(Math.abs(yaw)), true, null);
    }

    @Test public void bothDirectionsRequireFourStepsAndOpenEyes() {
        for (int direction : new int[]{1, -1}) {
            var s = new FaceScanStateMachine(true, 0, () -> direction > 0);
            sample(s, 1, 7, 0, 0, true, null);
            sample(s, 501, 7, 0, 0, true, null);
            assertEquals(2, s.step());
            assertTrue(s.hint().contains(direction > 0 ? "phải" : "trái"));
            sample(s, 502, 7, -direction * 15, 15, true, null);
            assertEquals(2, s.step());
            sample(s, 503, 7, direction * 15, 15, true, null);
            assertEquals(3, s.step());
            assertTrue(s.hint().contains(direction > 0 ? "trái" : "phải"));
            sample(s, 504, 7, -direction * 16, 16, true, null);
            assertEquals(4, s.step());
            assertFalse(sample(s, 505, 7, 0, 0, false, null));
            holdOpen(s, 506);
            assertEquals(16, s.peakPose());
        }
    }

    @Test public void qualityFeedbackDebouncedAndCannotAdvanceChallenge() {
        startChallenge(0);
        sample(scan, 510, 7, 15, 15, true, "Quá xa");
        assertNotEquals("Quá xa", scan.hint());
        sample(scan, 910, 7, 15, 15, true, "Quá xa");
        assertEquals("Quá xa", scan.hint());
        assertEquals(2, scan.step());
        frame(950, 15);
        assertEquals(3, scan.step());
    }

    @Test public void trackingBreakDiscardsProgressAndPeakBeforeRestart() {
        startChallenge(0);
        frame(501, 25);
        sample(scan, 502, 8, -20, 20, true, null);
        assertEquals(1, scan.step());
        assertEquals(0, scan.peakPose());
        frame(999, 0);
        assertEquals(1, scan.step());
        startChallenge(1502);
    }

    @Test public void missingMultipleOrExcessPoseResetImmediately() {
        startChallenge(0);
        scan.missing(501, false);
        assertEquals(1, scan.step());
        startChallenge(1501);
        scan.missing(2002, true);
        assertEquals(1, scan.step());
        startChallenge(3002);
        frame(3503, 31);
        assertEquals(1, scan.step());
        assertTrue(scan.needsHelp());
    }

    @Test public void singleShotIgnoresUntrackedAndDistantFramesAsBefore() {
        var single = new FaceScanStateMachine(false, 0, () -> true);
        sample(single, 1, 7, 0, 0, true, null);
        sample(single, 2, null, 15, 15, true, null);
        sample(single, 3, 8, 15, 15, true, "Quá xa");
        assertFalse(single.failed());
        assertEquals(2, single.step());
        sample(single, 4, 8, 15, 15, true, null);
        assertTrue(single.failed());
    }

    @Test public void timeoutStartsFreshAttemptButSingleShotStillFails() {
        startChallenge(0);
        frame(20501, 15);
        assertEquals(1, scan.step());
        startChallenge(21501);
        var single = new FaceScanStateMachine(false, 0, () -> false);
        single.missing(20001, false);
        assertTrue(single.failed());
        assertFalse(scan.failed());
    }
}
