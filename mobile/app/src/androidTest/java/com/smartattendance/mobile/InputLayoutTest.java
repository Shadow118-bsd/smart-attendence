package com.smartattendance.mobile;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;

import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/** Build with -PinputLayoutTest and run com.smartattendance.mobile.test/com.smartattendance.mobile.InputLayoutTest. */
public final class InputLayoutTest extends Instrumentation {
    private static final String VIETNAMESE = "ẤỄỒỨỸệậ";
    private static final int[] LAYOUTS = {
        R.layout.activity_admin_revenue, R.layout.activity_admin_work_hours,
        R.layout.activity_approval_detail, R.layout.activity_attendance_correction,
        R.layout.activity_break_temp_out, R.layout.activity_internal_directory,
        R.layout.activity_join_by_invite, R.layout.activity_login,
        R.layout.activity_org_onboarding, R.layout.activity_request_menu,
        R.layout.activity_settings_security, R.layout.activity_shift_swap
    };

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        List<String> failures = new ArrayList<>();
        StringBuilder results = new StringBuilder();
        runOnMainSync(() -> {
            try {
                for (float scale : new float[] {1f, 1.3f, 1.5f, 2f}) {
                    int count = 0;
                    for (int layout : LAYOUTS) {
                        count += auditLayout(layout, scale, failures);
                    }
                    results.append("\nFont scale ").append(scale).append(": ")
                            .append(count).append(" fields checked");
                }
            } catch (RuntimeException | AssertionError failure) {
                failures.add(android.util.Log.getStackTraceString(failure));
            }
        });
        Bundle report = new Bundle();
        report.putString("stream", results + "\n" + String.join("\n", failures)
                + "\nInputLayoutTest " + (failures.isEmpty() ? "passed" : "failed") + "\n");
        finish(failures.isEmpty() ? Activity.RESULT_OK : Activity.RESULT_CANCELED, report);
    }

    private int auditLayout(int layout, float scale, List<String> failures) {
        ContextThemeWrapper context =
                new ContextThemeWrapper(getTargetContext(), R.style.Theme_SmartAttendanceV2);
        Configuration config = new Configuration();
        config.fontScale = scale;
        context.applyOverrideConfiguration(config);
        FrameLayout container = new FrameLayout(context);
        View content = LayoutInflater.from(context).inflate(layout, container, false);
        List<EditText> inputs = new ArrayList<>();
        collectInputs(content, inputs);
        for (EditText input : inputs) {
            String sample = usesDateOrTime(input) ? "17/12" : VIETNAMESE;
            input.setCursorVisible(false);
            input.setTextColor(Color.MAGENTA);
            input.setText("");
            if (input.isFocusable()) {
                var connection = input.onCreateInputConnection(new EditorInfo());
                if (connection != null) {
                    connection.setComposingText(sample.substring(0, 1), 1);
                    connection.commitText(sample, 1);
                } else {
                    input.setText(sample);
                }
            } else {
                input.setText(sample);
            }
            if (!sample.contentEquals(input.getText())) {
                failures.add(input.getResources().getResourceEntryName(input.getId())
                        + " did not retain the input at font scale " + scale);
            }
        }
        float density = context.getResources().getDisplayMetrics().density;
        layoutAtSize(content, Math.round(411 * density), Math.round(880 * density));
        if (layout == R.layout.activity_login) {
            TextInputLayout passwordBox = content.findViewById(R.id.loginPasswordBox);
            EditText password = content.findViewById(R.id.edtPassword);
            View toggle = passwordBox.findViewById(com.google.android.material.R.id.text_input_end_icon);
            if (!(password.getTransformationMethod() instanceof PasswordTransformationMethod)
                    || !toggle.performClick()
                    || password.getTransformationMethod() instanceof PasswordTransformationMethod
                    || !VIETNAMESE.contentEquals(password.getText())) {
                failures.add("Login password visibility toggle failed at font scale " + scale);
            }
            layoutAtSize(content, Math.round(411 * density), Math.round(880 * density));
        }
        for (EditText input : inputs) {
            int width = input.getWidth();
            int height = input.getHeight();
            String name = input.getResources().getResourceEntryName(input.getId());
            if (width <= 0 || height <= 0) {
                failures.add(name + " was not laid out at font scale " + scale);
                continue;
            }
            int actual = countTextPixels(input);
            // Draw the same text at the same width with extra height as the reference.
            layoutAtSize(input, width, height + Math.round(64 * density));
            int reference = countTextPixels(input);
            if (actual < reference || reference == 0) {
                failures.add(name + " clips text at font scale " + scale
                        + " (" + actual + "/" + reference + " text pixels)");
            }
        }
        return inputs.size();
    }

    private static void collectInputs(View view, List<EditText> inputs) {
        int previousCount = inputs.size();
        if (view instanceof EditText input) {
            inputs.add(input);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                collectInputs(group.getChildAt(i), inputs);
            }
        }
        // Measure sections that the Activity only reveals in certain form states.
        if (inputs.size() > previousCount) {
            view.setVisibility(View.VISIBLE);
        }
    }

    private static boolean usesDateOrTime(EditText input) {
        return (input.getInputType() & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_DATETIME
                || input.getId() == R.id.edtFromDate || input.getId() == R.id.edtToDate;
    }

    private static void layoutAtSize(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    private static int countTextPixels(EditText input) {
        Bitmap bitmap = Bitmap.createBitmap(input.getWidth(), input.getHeight(), Bitmap.Config.ARGB_8888);
        input.draw(new Canvas(bitmap));
        int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        bitmap.recycle();
        int count = 0;
        for (int pixel : pixels) {
            if (Color.red(pixel) > 220 && Color.green(pixel) < 80 && Color.blue(pixel) > 220) {
                count++;
            }
        }
        return count;
    }
}
