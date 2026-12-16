package com.smartattendance.mobile.features.admin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Biểu đồ cột giờ công (Giờ chuẩn Teal + Tăng ca OT Amber) vẽ bằng Android Canvas thuần (0 thư viện ngoài).
 * Hỗ trợ so sánh tổng các chi nhánh, chi nhánh riêng lẻ, và chi tiết giờ công theo Ngày / Tuần từng nhân sự.
 */
public class WorkHoursBarChartView extends View {

    public interface OnBucketSelectedListener {
        void onBucketSelected(WorkHoursChartAggregator.Bucket bucket);
    }

    private final List<WorkHoursChartAggregator.Bucket> buckets = new ArrayList<>();
    private int selectedIndex = -1;
    private OnBucketSelectedListener listener;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint regBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint otBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float leftMarginPx;
    private float slotWidthPx;

    public WorkHoursBarChartView(Context context) {
        super(context);
        init();
    }

    public WorkHoursBarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public WorkHoursBarChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        float d = getResources().getDisplayMetrics().density;

        gridPaint.setColor(0xFFE4E4E7);
        gridPaint.setStrokeWidth(1f * d);

        axisPaint.setColor(0xFF71717A);
        axisPaint.setTextSize(9.5f * d);
        axisPaint.setTextAlign(Paint.Align.RIGHT);

        regBarPaint.setColor(0xFF0D9488); // Teal 600 (Giờ chuẩn)
        otBarPaint.setColor(0xFFF59E0B);  // Amber 500 (Tăng ca OT)

        outlinePaint.setColor(0xFF0F766E);
        outlinePaint.setStyle(Paint.Style.STROKE);
        outlinePaint.setStrokeWidth(2f * d);

        labelPaint.setColor(0xFF52525B);
        labelPaint.setTextSize(10f * d);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        valuePaint.setColor(0xFF0F766E);
        valuePaint.setTextSize(10f * d);
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setFakeBoldText(true);

        emptyPaint.setColor(0xFF71717A);
        emptyPaint.setTextSize(12.5f * d);
        emptyPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setOnBucketSelectedListener(@Nullable OnBucketSelectedListener listener) {
        this.listener = listener;
    }

    public void setBuckets(@Nullable List<WorkHoursChartAggregator.Bucket> items) {
        buckets.clear();
        if (items != null) {
            buckets.addAll(items);
        }
        selectedIndex = buckets.isEmpty() ? -1 : 0;
        requestLayout();
        invalidate();
        if (listener != null && selectedIndex >= 0) {
            listener.onBucketSelected(buckets.get(selectedIndex));
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float d = getResources().getDisplayMetrics().density;
        int minWidth = MeasureSpec.getSize(widthMeasureSpec);
        if (minWidth <= 0) {
            minWidth = getResources().getDisplayMetrics().widthPixels - Math.round(64f * d);
        }
        int contentWidth = Math.round(44f * d + Math.max(buckets.size(), 4) * 64f * d);
        int desiredWidth = Math.max(minWidth, contentWidth);
        int desiredHeight = resolveSize(Math.round(205f * d), heightMeasureSpec);
        setMeasuredDimension(desiredWidth, desiredHeight);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float d = getResources().getDisplayMetrics().density;
        if (buckets.isEmpty()) {
            canvas.drawText(
                    "Chưa có dữ liệu giờ công trong khoảng thời gian đã chọn.",
                    w / 2f,
                    h / 2f,
                    emptyPaint);
            return;
        }

        leftMarginPx = 38f * d;
        float rightMargin = 12f * d;
        float topPad = 24f * d;
        float bottomPad = 36f * d;
        float chartH = Math.max(24f * d, h - topPad - bottomPad);
        float chartBottom = h - bottomPad;

        double maxHours = 0.0;
        for (WorkHoursChartAggregator.Bucket b : buckets) {
            maxHours = Math.max(maxHours, b.totalMinutes / 60.0);
        }
        if (maxHours <= 0.0) {
            maxHours = 8.0;
        } else {
            double step = maxHours <= 12 ? 4.0 : (maxHours <= 40 ? 10.0 : 20.0);
            maxHours = Math.ceil(maxHours / step) * step;
        }

        for (int i = 0; i <= 2; i++) {
            float ratio = i / 2f;
            float y = chartBottom - chartH * ratio;
            canvas.drawLine(leftMarginPx, y, w - rightMargin, y, gridPaint);
            int labelMin = (int) Math.round(maxHours * ratio * 60.0);
            canvas.drawText(
                    WorkHoursChartAggregator.formatHoursCompact(labelMin),
                    leftMarginPx - 6f * d,
                    y + 3.5f * d,
                    axisPaint);
        }

        float usableW = Math.max(40f * d, w - leftMarginPx - rightMargin);
        slotWidthPx = usableW / buckets.size();
        float barW = Math.min(32f * d, Math.max(16f * d, slotWidthPx * 0.50f));
        float radius = 5f * d;

        for (int i = 0; i < buckets.size(); i++) {
            WorkHoursChartAggregator.Bucket b = buckets.get(i);
            float centerX = leftMarginPx + slotWidthPx * i + slotWidthPx / 2f;
            float left = centerX - barW / 2f;
            float right = centerX + barW / 2f;

            double totalHVal = b.totalMinutes / 60.0;
            double regHVal = b.regularMinutes / 60.0;
            double otHVal = b.otMinutes / 60.0;

            float totalPx = (float) ((totalHVal / maxHours) * chartH);
            float regPx = (float) ((regHVal / maxHours) * chartH);
            float otPx = (float) ((otHVal / maxHours) * chartH);

            if (b.totalMinutes > 0) {
                if (regPx > 0.5f) {
                    rect.set(left, chartBottom - regPx, right, chartBottom);
                    canvas.drawRoundRect(rect, radius, radius, regBarPaint);
                }
                if (otPx > 0.5f) {
                    float otBottom = chartBottom - regPx;
                    float otTop = Math.max(topPad, otBottom - otPx);
                    rect.set(left, otTop, right, otBottom);
                    canvas.drawRoundRect(rect, radius, radius, otBarPaint);
                }
                if (i == selectedIndex) {
                    rect.set(
                            left - 2f * d,
                            Math.max(topPad, chartBottom - totalPx) - 2f * d,
                            right + 2f * d,
                            chartBottom);
                    canvas.drawRoundRect(rect, radius, radius, outlinePaint);
                }
                canvas.drawText(
                        WorkHoursChartAggregator.formatHoursCompact(b.totalMinutes),
                        centerX,
                        Math.max(13f * d, chartBottom - totalPx - 5f * d),
                        valuePaint);
            } else {
                rect.set(left, chartBottom - 2f * d, right, chartBottom);
                canvas.drawRect(rect, gridPaint);
            }

            String[] lines = b.label.split("\n");
            for (int li = 0; li < lines.length; li++) {
                canvas.drawText(
                        lines[li],
                        centerX,
                        chartBottom + (14f + li * 12f) * d,
                        labelPaint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && !buckets.isEmpty() && slotWidthPx > 0) {
            float x = event.getX() - leftMarginPx;
            if (x >= 0) {
                int idx = Math.min(buckets.size() - 1, Math.max(0, (int) (x / slotWidthPx)));
                selectedIndex = idx;
                invalidate();
                if (listener != null) {
                    listener.onBucketSelected(buckets.get(idx));
                }
                performClick();
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
