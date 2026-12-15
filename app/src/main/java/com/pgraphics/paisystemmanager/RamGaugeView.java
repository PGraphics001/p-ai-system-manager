package com.pgraphics.paisystemmanager;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A compact, locally measured RAM usage gauge for the dashboard. */
public final class RamGaugeView extends View {
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcBounds = new RectF();
    private int percentage = -1;
    private float density;

    public RamGaugeView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeWidth(10f * density);
        trackPaint.setColor(Color.rgb(30, 66, 105));
        progressPaint.setStyle(Paint.Style.STROKE);
        progressPaint.setStrokeCap(Paint.Cap.ROUND);
        progressPaint.setStrokeWidth(10f * density);
        valuePaint.setColor(Color.WHITE);
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setTypeface(android.graphics.Typeface.create(
                "sans-serif", android.graphics.Typeface.BOLD));
        valuePaint.setTextSize(27f * density);
        labelPaint.setColor(Color.rgb(173, 210, 235));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(9f * density);
        labelPaint.setLetterSpacingCompat();
        setContentDescription("RAM usage gauge");
    }

    public void setPercentage(int value) {
        percentage = value < 0 ? -1 : Math.max(0, Math.min(100, value));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float radius = Math.min(getWidth(), getHeight()) / 2f - 12f * density;
        arcBounds.set(cx - radius, cy - radius, cx + radius, cy + radius);
        canvas.drawArc(arcBounds, -90f, 360f, false, trackPaint);

        if (percentage >= 0) {
            int color = percentage >= 85
                    ? Color.rgb(255, 105, 105)
                    : percentage >= 70
                    ? Color.rgb(255, 190, 75)
                    : Color.rgb(0, 205, 255);
            progressPaint.setColor(color);
            canvas.drawArc(arcBounds, -90f, percentage * 3.6f, false, progressPaint);
            valuePaint.setTextSize(27f * density);
            canvas.drawText(percentage + "%", cx, cy + 7f * density, valuePaint);
        } else {
            valuePaint.setTextSize(23f * density);
            canvas.drawText("--", cx, cy + 7f * density, valuePaint);
        }
        canvas.drawText("RAM USED", cx, cy + 28f * density, labelPaint);
    }
}
