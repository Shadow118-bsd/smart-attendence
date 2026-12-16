package com.smartattendance.mobile.features.attendance;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import com.smartattendance.mobile.R;

/** FR-004. Draw the guidance above the mirrored preview, never on the input image. */
public final class CheckInOverlay extends View {
    private final float dp = getResources().getDisplayMetrics().density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shade = new Path();
    private final ValueAnimator pulse = ValueAnimator.ofFloat(0, 8 * dp);
    private int step, direction, top;
    private boolean warning;

    public CheckInOverlay(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setStrokeCap(Paint.Cap.ROUND);
        pulse.setDuration(600);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.addUpdateListener(animation -> invalidate());
    }

    void update(int step, String message, boolean warning, int top) {
        this.step = step;
        this.top = top;
        this.warning = warning;
        direction = message.contains("←") ? -1 : message.contains("→") ? 1 : 0;
        if (direction == 0) pulse.cancel();
        else if (!pulse.isStarted() && ValueAnimator.areAnimatorsEnabled()) pulse.start();
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        pulse.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float y = Math.max(top, 50 * dp);
        float cx = w / 2, cy = (h + y - 20 * dp) / 2;
        float ry = Math.min(w * .48f, Math.max(0, (h - y - 60 * dp) / 2));
        float rx = ry * .765f;
        int mint = getContext().getColor(R.color.check_in_mint);
        int accent = warning ? getContext().getColor(R.color.check_in_alert) : mint;

        shade.rewind();
        shade.setFillType(Path.FillType.EVEN_ODD);
        shade.addRect(0, 0, w, h, Path.Direction.CW);
        shade.addOval(cx-rx, cy-ry, cx+rx, cy+ry, Path.Direction.CW);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xAA081314);
        canvas.drawPath(shade, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4 * dp);
        for (int i = 0; i < 4; i++) {
            float segment = (w - 40 * dp) / 4;
            float x = 25 * dp + segment * i;
            paint.setColor(i < step ? mint : 0x77FFFFFF);
            canvas.drawLine(x, y, x + segment - 10 * dp, y, paint);
        }
        paint.setColor(accent);
        canvas.drawOval(cx-rx, cy-ry, cx+rx, cy+ry, paint);
        if (direction == 0) return;
        paint.setStrokeWidth(6 * dp);
        float offset = pulse.isStarted() ? (float) pulse.getAnimatedValue() : 0;
        for (int i = 0; i < 2; i++) {
            float x = cx + direction * (rx + (21 - i * 20) * dp + offset);
            float tail = x - direction * 14 * dp;
            canvas.drawLine(tail, cy - 16 * dp, x, cy, paint);
            canvas.drawLine(tail, cy + 16 * dp, x, cy, paint);
        }
    }
}
