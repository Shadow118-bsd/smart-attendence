package com.smartattendance.mobile.features.attendance;

import android.content.Context;
import android.view.View;
import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.FaceBiometricService;
import com.smartattendance.mobile.databinding.ScreenCheckInBinding;

final class CheckInGuidance {
    private final ScreenCheckInBinding ui;
    private final Context host;

    CheckInGuidance(ScreenCheckInBinding ui) {
        this.ui = ui;
        host = ui.getRoot().getContext();
    }

    void render(int step, String message, boolean warning, boolean help,
            FaceBiometricService.Guidance guidance, int eyes) {
        ui.step.setText(step == 0 ? "" : host.getString(R.string.ci_step, step));
        ui.overlay.update(step, message, warning, ui.factors.getHeight());
        ui.eyes.setVisibility(step == 4 ? View.VISIBLE : View.GONE);
        ui.eyes.setProgress(eyes);
        String heading = message.replace("←", "").replace("→", "").trim();
        if (!warning) {
            if (step == 0) heading = host.getString(R.string.ci_setup);
            if (step == 1) heading = host.getString(R.string.ci_front);
            if (step == 4) heading = host.getString(R.string.ci_eyes);
        }
        int hint = switch (guidance) {
            case MULTIPLE -> R.string.face_enroll_multiple;
            case BACKGROUND -> R.string.face_enroll_background;
            case RESTART -> R.string.face_enroll_restart;
            case OPEN_EYES, UNCLEAR_EYES -> R.string.ci_blink;
            case SLOW_CAMERA -> R.string.face_enroll_slow_camera;
            default -> help ? R.string.face_enroll_help : step == 4 ? R.string.ci_hold
                    : step <= 1 ? R.string.ci_center : R.string.ci_steady;
        };
        guide(heading, host.getString(hint), warning);
    }

    void guide(String heading, String detail, boolean warning) {
        ui.instruction.setTextColor(host.getColor(warning
                ? R.color.check_in_alert : android.R.color.white));
        if (!heading.contentEquals(ui.instruction.getText())) ui.instruction.setText(heading);
        if (!detail.contentEquals(ui.hint.getText())) ui.hint.setText(detail);
    }
}
