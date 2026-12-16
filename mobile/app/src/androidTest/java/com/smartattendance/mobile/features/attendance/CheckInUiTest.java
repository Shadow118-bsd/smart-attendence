package com.smartattendance.mobile.features.attendance;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.FaceBiometricService.Guidance;
import com.smartattendance.mobile.databinding.ScreenCheckInBinding;

// Build with assembleDebugAndroidTest -PcheckInUiTest and run with:
// am instrument -w com.smartattendance.mobile.test/com.smartattendance.mobile.features.attendance.CheckInUiTest
// No account, camera or check-in submission required.
public final class CheckInUiTest extends Instrumentation {
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        checkLegacy = arguments != null && "true".equals(arguments.getString("legacy"));
        start();
    }

    private boolean checkLegacy;

    @Override public void onStart() {
        Bundle result = new Bundle();
        Intent intent = new Intent(getTargetContext(), FaceVerificationActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(FaceVerificationActivity.EXTRA_MODE, FaceVerificationActivity.MODE_CHECK_IN);
        Activity activity = startActivitySync(intent);
        waitForIdleSync();
        runOnMainSync(() -> {
            View root = activity.findViewById(android.R.id.content);
            var ui = ScreenCheckInBinding.bind(((android.view.ViewGroup) root).getChildAt(0));
            require(activity.getString(R.string.ci_no_shift).contentEquals(ui.instruction.getText()));
            require(ui.preview.getPreviewStreamState().getValue()
                    != androidx.camera.view.PreviewView.StreamState.STREAMING);
            require(ui.camera.getHeight() > 0 && ui.action.isShown());
            var guidance = new CheckInGuidance(ui);
            guidance.render(2, "← Quay nhẹ sang trái", false, false, Guidance.STANDARD, 0);
            require("Quay nhẹ sang trái".contentEquals(ui.instruction.getText()));
            require("2/4".contentEquals(ui.step.getText()));
            guidance.render(3, "Quay nhẹ sang phải →", false, false, Guidance.STANDARD, 0);
            require("Quay nhẹ sang phải".contentEquals(ui.instruction.getText()));
            guidance.render(4, "", false, false, Guidance.HOLD_EYES, 68);
            require(ui.eyes.getProgress() == 68 && ui.eyes.isShown());
            guidance.render(4, "Hãy mở cả hai mắt", true, false, Guidance.OPEN_EYES, 0);
            require(ui.eyes.getProgress() == 0);
            guidance.render(0, "Phát hiện nhiều khuôn mặt", true, false, Guidance.RESTART, 0);
            require(!ui.eyes.isShown() && ui.step.length() == 0);
            ui.back.performClick();
            require(activity.isFinishing());
        });
        if (checkLegacy) {
            // Opt in only on an isolated emulator with camera and location permissions.
            for (String mode : new String[]{"CHECK_OUT", "TEMP_IN", "TEMP_OUT"}) {
                waitForIdleSync();
                Activity other = startActivitySync(new Intent(intent)
                        .putExtra(FaceVerificationActivity.EXTRA_MODE, mode));
                waitForIdleSync();
                runOnMainSync(() -> {
                    require(other.findViewById(R.id.btnConfirmVerify).isShown());
                    require(other.findViewById(R.id.btnConfirmVerify).isEnabled());
                    require(other.findViewById(R.id.overlay) == null);
                    other.finish();
                });
            }
        }
        result.putString("stream", "PASS: shift required, directions, eye progress, restart, exit"
                + (checkLegacy ? ", manual CHECK_OUT, TEMP_IN, TEMP_OUT" : ""));
        finish(Activity.RESULT_OK, result);
    }

    private static void require(boolean value) {
        if (!value) throw new AssertionError("Check-in UI regression");
    }
}
