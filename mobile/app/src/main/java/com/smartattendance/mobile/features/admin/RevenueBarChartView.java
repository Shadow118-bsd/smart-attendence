package com.smartattendance.mobile.features.admin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Biểu đồ cột doanh thu theo Ngày / Tuần / Quý vẽ bằng Android Canvas thuần (0 thư viện ngoài).
 * Hiển thị chồng Đã chốt khóa (Teal) + Đang mở (Amber) và hỗ trợ chạm cột để xem số liệu chi tiết.
 */
public class RevenueBarChartView extends View {

    public interface OnBucketSelectedListener {
        void onBucketSelected(RevenueChartAggregator.Bucket bucket);
    }

    private final List<RevenueChartAggregator.Bucket> buckets = new ArrayList<>();
    private int selectedIndex = -1;
    private OnBucketSelectedListener selectionListener;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lockedBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint openBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedOutlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float leftMarginPx;
    private float slotWidthPx;

    public RevenueBarChartView(Context context) {
        super(context);
        init();
    }

    public RevenueBarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public RevenueBarChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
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

        lockedBarPaint.setColor(0xFF0D9488); // Teal 600 (Đã chốt khóa)
        openBarPaint.setColor(0xFFF59E0B);   // Amber 500 (Đang mở)

        selectedOutlinePaint.setColor(0xFF0F766E);
        selectedOutlinePaint.setStyle(Paint.Style.STROKE);
        selectedOutlinePaint.setStrokeWidth(2f * d);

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
        this.selectionListener = listener;
    }

    public void setBuckets(@Nullable List<RevenueChartAggregator.Bucket> items) {
        buckets.clear();
        if (items != null) {
            buckets.addAll(items);
        }
        selectedIndex = buckets.isEmpty() ? -1 : buckets.size() - 1;
        requestLayout();
        invalidate();
        if (selectionListener != null && selectedIndex >= 0) {
            selectionListener.onBucketSelected(buckets.get(selectedIndex));
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float d = getResources().getDisplayMetrics().density;
        int minWidth = MeasureSpec.getSize(widthMeasureSpec);
        if (minWidth <= 0) {
            minWidth = getResources().getDisplayMetrics().widthPixels - Math.round(64f * d);
        }
        int contentWidth = Math.round(48f * d + Math.max(buckets.size(), 4) * 58f * d);
        int desiredWidth = Math.max(minWidth, contentWidth);
        int desiredHeight = resolveSize(Math.round(210f * d), heightMeasureSpec);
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
            canvas.drawText("Chưa có dữ liệu doanh thu trong khoảng thời gian chọn.", w / 2f, h / 2f, emptyPaint);
            return;
        }

        leftMarginPx = 42f * d;
        float rightMargin = 12f * d;
        float topPad = 24f * d;
        float bottomPad = 36f * d;
        float chartH = Math.max(24f * d, h - topPad - bottomPad);
        float chartBottom = h - bottomPad;

        double maxVal = 0.0;
        for (RevenueChartAggregator.Bucket b : buckets) {
            maxVal = Math.max(maxVal, b.totalRevenue.doubleValue());
        }
        if (maxVal <= 0.0) {
            maxVal = 1_000_000.0;
        } else {
            // Round ceiling to a clean grid interval
            double step = Math.pow(10, Math.floor(Math.log10(maxVal)));
            maxVal = Math.ceil(maxVal / step) * step;
        }

        // Draw 3 horizontal gridlines (0%, 50%, 100%)
        for (int i = 0; i <= 2; i++) {
            float ratio = i / 2f;
            float y = chartBottom - chartH * ratio;
            canvas.drawLine(leftMarginPx, y, w - rightMargin, y, gridPaint);
            String axisText = RevenueChartAggregator.formatCompactVnd(BigDecimal.valueOf(maxVal * ratio));
            canvas.drawText(axisText, leftMarginPx - 6f * d, y + 3.5f * d, axisPaint);
        }

        float usableW = Math.max(40f * d, w - leftMarginPx - rightMargin);
        slotWidthPx = usableW / buckets.size();
        float barW = Math.min(30f * d, Math.max(14f * d, slotWidthPx * 0.52f));
        float radius = 5f * d;

        for (int i = 0; i < buckets.size(); i++) {
            RevenueChartAggregator.Bucket b = buckets.get(i);
            float centerX = leftMarginPx + slotWidthPx * i + slotWidthPx / 2f;
            float left = centerX - barW / 2f;
            float right = centerX + barW / 2f;

            double total = b.totalRevenue.doubleValue();
            double locked = b.lockedRevenue.doubleValue();
            double open = b.openRevenue.doubleValue();

            float totalH = (float) ((total / maxVal) * chartH);
            float lockedH = (float) ((locked / maxVal) * chartH);
            float openH = (float) ((open / maxVal) * chartH);

            if (total > 0) {
                if (lockedH > 0.5f) {
                    rect.set(left, chartBottom - lockedH, right, chartBottom);
                    canvas.drawRoundRect(rect, radius, radius, lockedBarPaint);
                }
                if (openH > 0.5f) {
                    float openBottom = chartBottom - lockedH;
                    float openTop = Math.max(topPad, openBottom - openH);
                    rect.set(left, openTop, right, openBottom);
                    canvas.drawRoundRect(rect, radius, radius, openBarPaint);
                }
                if (i == selectedIndex) {
                    rect.set(left - 2f * d, Math.max(topPad, chartBottom - totalH) - 2f * d, right + 2f * d, chartBottom);
                    canvas.drawRoundRect(rect, radius, radius, selectedOutlinePaint);
                }
                String compact = RevenueChartAggregator.formatCompactVnd(b.totalRevenue);
                canvas.drawText(
                        compact,
                        centerX,
                        Math.max(13f * d, chartBottom - totalH - 5f * d),
                        valuePaint);
            } else {
                // Draw subtle baseline stub for zero-revenue periods (e.g. empty quarters)
                rect.set(left, chartBottom - 2f * d, right, chartBottom);
                canvas.drawRect(rect, gridPaint);
            }

            // Multi-line label support (e.g., "T50\n14/12")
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
                if (selectionListener != null) {
                    selectionListener.onBucketSelected(buckets.get(idx));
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
