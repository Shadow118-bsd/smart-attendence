package com.smartattendance.mobile.features.attendance;

import android.content.Context;
import com.smartattendance.mobile.R;

// Implements: FR-004. One instance per screen, no persistent rejection counter.
final class FaceRetry {
    private int rejections;

    boolean recordRejection() { return ++rejections >= 3; }

    String message(Context context) {
        return context.getString(recordRejection() ? R.string.ci_face_correction : R.string.ci_face_retry);
    }
}
