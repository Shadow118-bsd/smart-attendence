package com.smartattendance.mobile.core.evidence;

import java.util.ArrayDeque;

// Implements: FR-002. Only the final, frontal frames of first enrollment count.
final class EyeHold {
    enum State { OPEN, CLOSED, UNCERTAIN, UNKNOWN }

    private static final float OPEN_MIN = 0.75f;
    private static final long HOLD_NS = 700_000_000L;
    private static final long MAX_GAP_NS = 500_000_000L;
    private static final long WINDOW_NS = 1_500_000_000L;
    private static final int MIN_OPEN = 4;

    private record Sample(long ns, boolean open) {}
    private final ArrayDeque<Sample> window = new ArrayDeque<>();
    private int progress;
    private boolean interrupted;

    static State classify(Float left, Float right) {
        if (!valid(left) || !valid(right)) return State.UNKNOWN;
        if (left >= OPEN_MIN && right >= OPEN_MIN) return State.OPEN;
        return Math.min(left, right) < 0.5f ? State.CLOSED : State.UNCERTAIN;
    }

    private static boolean valid(Float score) {
        return score != null && score >= 0f && score <= 1f;
    }

    void reset() {
        window.clear();
        progress = 0;
        interrupted = false;
    }

    int progress() { return progress; }
    boolean interrupted() { return interrupted; }

    boolean observe(State state, long frameNs) {
        interrupted = false;
        if (state == State.CLOSED || state == State.UNKNOWN || state == null) {
            reset();
            return false;
        }
        Sample last = window.peekLast();
        if (last != null && frameNs <= last.ns()) {
            reset();
            interrupted = true;
            return false;
        }
        if (last != null && frameNs - last.ns() > MAX_GAP_NS) {
            reset();
            interrupted = true;
        }
        while (!window.isEmpty() && frameNs - window.getFirst().ns() > WINDOW_NS) {
            window.removeFirst();
        }

        // Uncertain frames count against the ratio and cannot start or finish the hold.
        boolean open = state == State.OPEN;
        boolean finalPair = open && !window.isEmpty() && window.getLast().open();
        window.addLast(new Sample(frameNs, open));
        int count = 0;
        long firstOpen = frameNs;
        for (Sample sample : window) {
            if (!sample.open()) continue;
            if (count == 0) firstOpen = sample.ns();
            count++;
        }
        long span = frameNs - firstOpen;
        boolean enough = finalPair && count >= MIN_OPEN && count * 5 >= window.size() * 4
                && span >= HOLD_NS;
        int byTime = (int) (span * 100 / HOLD_NS);
        int byCount = count * 100 / MIN_OPEN;
        int byRatio = count * 125 / window.size();
        progress = enough ? 100 : Math.min(finalPair ? 95 : 50,
                Math.min(byTime, Math.min(byCount, byRatio)));
        return enough;
    }
}
