package com.smartattendance.mobile.features.admin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Biểu đồ vòng Donut hiển thị cơ cấu ca làm việc bằng Android Canvas thuần (0 thư viện ngoài).
 */
public class ShiftDonutChartView extends View {

    public static final class Slice {
        public final String label;
        public final float value;
        public final int color;

        public Slice(String label, float value, int color) {
            this.label = label;
            this.value = value;
            this.color = color;
        }
    }

    private final List<Slice> slices = new ArrayList<>();
    private String centerTitle = "100%";
    private String centerSubtitle = "Toàn hệ thống";

    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subtitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcBounds = new RectF();

    public ShiftDonutChartView(Context context) {
        super(context);
        init();
    }

    public ShiftDonutChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ShiftDonutChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(18f * density);
        arcPaint.setStrokeCap(Paint.Cap.BUTT);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(18f * density);
        trackPaint.setColor(0xFFF4F4F5);

        titlePaint.setColor(0xFF09090B);
        titlePaint.setTextSize(18f * density);
        titlePaint.setFakeBoldText(true);
        titlePaint.setTextAlign(Paint.Align.CENTER);

        subtitlePaint.setColor(0xFF71717A);
        subtitlePaint.setTextSize(10.5f * density);
        subtitlePaint.setTextAlign(Paint.Align.CENTER);

        // Default hybrid distribution
        slices.add(new Slice("Ca gãy Cafe", 46, 0xFF0D9488));
        slices.add(new Slice("Ca hành chính", 29, 0xFF16A34A));
        slices.add(new Slice("Ca đêm (+30%)", 16, 0xFF6366F1));
        slices.add(new Slice("Tăng ca OT", 9, 0xFFD97706));
    }

    public void setSlices(List<Slice> newSlices, String title, String subtitle) {
        slices.clear();
        if (newSlices != null) slices.addAll(newSlices);
        if (title != null) centerTitle = title;
        if (subtitle != null) centerSubtitle = subtitle;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int size = Math.min(getWidth(), getHeight());
        if (size <= 0) return;

        float stroke = arcPaint.getStrokeWidth();
        float pad = stroke / 2f + 4f;
        float left = (getWidth() - size) / 2f + pad;
        float top = (getHeight() - size) / 2f + pad;
        float right = left + size - 2f * pad;
        float bottom = top + size - 2f * pad;
        arcBounds.set(left, top, right, bottom);

        canvas.drawOval(arcBounds, trackPaint);

        float total = 0f;
        for (Slice s : slices) {
            if (s.value > 0) total += s.value;
        }
        if (total > 0f) {
            float startAngle = -90f;
            for (Slice s : slices) {
                if (s.value <= 0) continue;
                float sweep = (s.value / total) * 360f;
                arcPaint.setColor(s.color);
                canvas.drawArc(arcBounds, startAngle, Math.max(1f, sweep - 1.5f), false, arcPaint);
                startAngle += sweep;
            }
        }

        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        canvas.drawText(centerTitle, cx, cy + 2f, titlePaint);
        canvas.drawText(centerSubtitle, cx, cy + 16f * getResources().getDisplayMetrics().density, subtitlePaint);
    }
}
