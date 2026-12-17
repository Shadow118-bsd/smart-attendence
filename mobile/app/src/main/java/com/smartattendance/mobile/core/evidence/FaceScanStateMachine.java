package com.smartattendance.mobile.core.evidence;

import java.util.function.BooleanSupplier;

// Implements: BR-001. One instance per camera session, confined to the analyzer thread.
final class FaceScanStateMachine {
    static final String BACKGROUND = "Hãy đổi góc camera";
    static final String MULTIPLE = "Phát hiện nhiều khuôn mặt";
    static final String HOLD_EYES = "Giữ yên và mở mắt";
    static final String OPEN_EYES = "Hãy mở cả hai mắt";
    static final String UNCLEAR_EYES = "Chưa thấy rõ hai mắt";
    private final EyeHold eyeHold = new EyeHold();
    private boolean collecting;
    boolean collecting() { return collecting; }
    static final String SLOW_CAMERA = "Camera chưa thu đủ hình ảnh";
    int eyeProgress() { return eyeHold.progress(); }
    private static final long ATTEMPT_MS = 20_000, RESTART_MS = 1_000, HINT_MS = 400;
    private static final long STABLE_MS = 500;
    private final boolean continuous;
    private final BooleanSupplier rightFirst;
    private int step, direction, peakPose, interruptions;
    private Integer track;
    private long start, resumeAt, pendingSince, stableSince;
    private String hint, pending;
    private boolean failed, warning;

    FaceScanStateMachine(boolean continuous, long now, BooleanSupplier rightFirst) {
        this.continuous = continuous;
        this.rightFirst = rightFirst;
        begin(now);
    }

    int step() { return step; }
    // Step zero is the untimed camera setup, before a candidate starts holding still.
    int displayStep() { return continuous && step == 1 && track == null ? 0 : step; }
    int peakPose() { return peakPose; }
    String hint() { return hint; }
    boolean failed() { return failed; }
    boolean warning() { return warning; }
    boolean restarting() { return resumeAt != 0; }
    boolean needsHelp() { return interruptions >= 3; }

    // ML Kit reports yaw in unmirrored image coordinates. The front preview is mirrored.
    static float previewYaw(float imageYaw) { return -imageYaw; }

    private void begin(long now) {
        start = now;
        resumeAt = 0;
        step = 1;
        direction = rightFirst.getAsBoolean() ? 1 : -1;
        guide();
    }

    private void guide() {
        pending = null;
        warning = false;
        hint = switch (step) {
            case 1 -> track == null ? "Nhìn thẳng vào camera" : "Giữ yên và nhìn thẳng";
            case 2, 3 -> (step == 2 ? direction : -direction) > 0
                    ? "Quay nhẹ sang phải →" : "← Quay nhẹ sang trái";
            default -> "Nhìn thẳng và mở mắt";
        };
    }

    void adjust(long now, String message) {
        if (!message.equals(pending)) {
            pending = message;
            pendingSince = now;
        }
        if (now - pendingSince >= HINT_MS) {
            hint = message;
            warning = true;
        }
    }

    private void interrupt(long now, String message) {
        eyeHold.reset();
        if (!continuous) {
            failed = true;
            return;
        }
        track = null;
        pending = null;
        peakPose = 0;
        step = 1;
        interruptions++;
        resumeAt = now + RESTART_MS;
        warning = true;
        hint = message;
    }

    private boolean ready(long now) {
        if (failed || now < resumeAt) return false;
        if (resumeAt != 0) begin(now);
        if (continuous && step == 1) return true;
        if (now - start <= ATTEMPT_MS) return true;
        interrupt(now, "Hết thời gian. Hãy nhìn thẳng để bắt đầu lượt mới.");
        return false;
    }

    void missing(long now, boolean multiple) {
        collecting = false;
        if (multiple) {
            multiple(now, false);
            return;
        }
        unavailable(now, step == 1 ? "Đưa khuôn mặt vào khung" : "Camera mất dấu khuôn mặt", false);
    }

    void multiple(long now, boolean possibleBackground) {
        collecting = false;
        unavailable(now, continuous && possibleBackground ? BACKGROUND : MULTIPLE, true);
    }

    private void unavailable(long now, String message, boolean multiple) {
        if (!ready(now)) return;
        if (step != 1 || (multiple && !continuous)) interrupt(now, message);
        else if (continuous) realign(now, message);
    }

    private void realign(long now, String message) {
        if (track != null) {
            track = null;
            guide();
        }
        adjust(now, message);
    }

    // FR-002: alignment frames do not consume the challenge clock or contribute to signed pose.
    private void prepare(long now, Integer id, float yaw, int pose, String adjustment) {
        if (id == null || adjustment != null || pose > 30 || Math.abs(yaw) >= 9) {
            realign(now, id == null ? "Đưa khuôn mặt vào khung"
                    : adjustment != null ? adjustment : "Nhìn thẳng vào camera");
            return;
        }
        if (!id.equals(track)) {
            track = id;
            stableSince = now;
        }
        if (now - stableSince >= STABLE_MS) {
            start = now;
            peakPose = pose;
            step = 2;
        }
        guide();
    }

    private void guideTurn(long now, float yaw) {
        int target = step == 2 ? direction : -direction;
        float progress = target * yaw;
        if (step == 3 && progress < -5) {
            adjust(now, "Từ từ quay về giữa");
        } else if (progress < -5) {
            adjust(now, target > 0 ? "Ngược hướng, quay sang phải →" : "← Ngược hướng, quay sang trái");
        } else if (progress > 5) {
            adjust(now, target > 0 ? "Quay phải thêm một chút →" : "← Quay trái thêm một chút");
        } else {
            guide();
        }
    }

    void poorFrame(String message) {
        collecting = false;
        eyeHold.reset();
        pending = null;
        warning = true;
        hint = message;
    }

    private boolean confirmEyes(EyeHold.State eyes, long frameNs) {
        pending = null;
        boolean accepted = eyeHold.observe(eyes, frameNs);
        if (eyeHold.interrupted() && eyes == EyeHold.State.OPEN) {
            warning = true;
            hint = SLOW_CAMERA;
            return false;
        }
        warning = eyes != EyeHold.State.OPEN;
        hint = switch (eyes) {
            case OPEN -> HOLD_EYES;
            case CLOSED -> OPEN_EYES;
            case UNCERTAIN, UNKNOWN -> UNCLEAR_EYES;
        };
        return accepted;
    }

    boolean face(long now, Integer id, float yaw, int pose, EyeHold.State eyes,
            String adjustment, long frameNs) {
        collecting = false;
        if (!ready(now)) return false;
        if (continuous && step == 1) {
            prepare(now, id, yaw, pose, adjustment);
            return false;
        }
        // Keep temporary actions and approved replacements on their single-attempt policy.
        if (!continuous && (id == null || adjustment != null)) return false;
        if (id == null || (track != null && !track.equals(id))) {
            missing(now, false);
            return false;
        }
        if (pose > 30) {
            interrupt(now, "Bạn đã quay hoặc nghiêng đầu quá xa");
            return false;
        }
        peakPose = Math.max(peakPose, pose);
        if (adjustment != null) {
            eyeHold.reset();
            if (step == 4 && (HOLD_EYES.equals(hint) || SLOW_CAMERA.equals(hint))) guide();
            adjust(now, adjustment);
            return false;
        }
        if (step == 4) {
            if (Math.abs(yaw) < 9) {
                collecting = eyes == EyeHold.State.OPEN;
                if (continuous) return confirmEyes(eyes, frameNs);
                if (eyes == EyeHold.State.OPEN) return true;
            }
            eyeHold.reset();
        }
        if ((step == 1 && Math.abs(yaw) < 9)
                || (step == 2 && direction * yaw > 12)
                || (step == 3 && direction * yaw < -12)) {
            track = id;
            step++;
        } else if (continuous && (step == 2 || step == 3)) {
            guideTurn(now, yaw);
            return false;
        }
        guide();
        return false;
    }
}
