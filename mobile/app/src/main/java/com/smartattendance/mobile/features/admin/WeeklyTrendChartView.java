package com.smartattendance.mobile.features.admin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * Biểu đồ cột đôi 7 ngày (Tuần này vs Tuần trước) vẽ bằng Android Canvas thuần (0 thư viện ngoài).
 */
public class WeeklyTrendChartView extends View {

    private String[] labels = new String[] {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};
    private float[] currentValues = new float[] {34, 38, 36, 41, 39, 44, 42};
    private float[] previousValues = new float[] {31, 35, 34, 38, 37, 40, 39};

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint currentBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint prevBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();

    public WeeklyTrendChartView(Context context) {
        super(context);
        init();
    }

    public WeeklyTrendChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public WeeklyTrendChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;
        gridPaint.setColor(0xFFE4E4E7);
        gridPaint.setStrokeWidth(1f * density);

        currentBarPaint.setColor(0xFF0D9488); // Primary Teal
        prevBarPaint.setColor(0xFFD4D4D8); // Neutral Zinc

        labelPaint.setColor(0xFF71717A);
        labelPaint.setTextSize(11f * density);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        valuePaint.setColor(0xFF0F766E);
        valuePaint.setTextSize(10f * density);
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setFakeBoldText(true);
    }

    public void setData(String[] dayLabels, float[] currentWeek, float[] previousWeek) {
        if (dayLabels != null
                && currentWeek != null
                && previousWeek != null
                && dayLabels.length == currentWeek.length
                && currentWeek.length == previousWeek.length
                && dayLabels.length > 0) {
            this.labels = dayLabels;
            this.currentValues = currentWeek;
            this.previousValues = previousWeek;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || labels.length == 0) return;

        float density = getResources().getDisplayMetrics().density;
        float padTop = 22f * density;
        float padBottom = 24f * density;
        float padSide = 8f * density;
        float chartHeight = Math.max(20f, h - padTop - padBottom);
        float chartBottom = h - padBottom;

        float maxVal = 10f;
        for (float v : currentValues) maxVal = Math.max(maxVal, v);
        for (float v : previousValues) maxVal = Math.max(maxVal, v);
        maxVal = (float) Math.ceil(maxVal / 10.0) * 10f;

        // 3 horizontal subtle gridlines
        for (int i = 0; i <= 3; i++) {
            float y = padTop + chartHeight * (i / 3f);
            canvas.drawLine(padSide, y, w - padSide, y, gridPaint);
        }

        float groupWidth = (w - 2f * padSide) / labels.length;
        float barW = Math.min(12f * density, groupWidth * 0.28f);
        float gap = 3f * density;
        float radius = 4f * density;

        for (int i = 0; i < labels.length; i++) {
            float centerX = padSide + groupWidth * i + groupWidth / 2f;

            // Previous week bar (left)
            float prevH = (previousValues[i] / maxVal) * chartHeight;
            barRect.set(centerX - gap / 2f - barW, chartBottom - prevH, centerX - gap / 2f, chartBottom);
            canvas.drawRoundRect(barRect, radius, radius, prevBarPaint);

            // Current week bar (right)
            float curH = (currentValues[i] / maxVal) * chartHeight;
            barRect.set(centerX + gap / 2f, chartBottom - curH, centerX + gap / 2f + barW, chartBottom);
            canvas.drawRoundRect(barRect, radius, radius, currentBarPaint);

            // Peak value label on current bar
            canvas.drawText(
                    String.valueOf(Math.round(currentValues[i])),
                    centerX + gap / 2f + barW / 2f,
                    Math.max(12f * density, chartBottom - curH - 4f * density),
                    valuePaint);

            // Day label
            canvas.drawText(labels[i], centerX, h - 6f * density, labelPaint);
        }
    }
}
