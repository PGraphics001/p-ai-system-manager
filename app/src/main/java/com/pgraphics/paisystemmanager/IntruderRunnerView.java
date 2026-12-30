package com.pgraphics.paisystemmanager;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Lightweight, original vector animation for the PAI Anti-Theft screen. */
public final class IntruderRunnerView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private ValueAnimator animator;
    private float phase;
    private boolean armed;

    public IntruderRunnerView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    public void setArmed(boolean value) {
        armed = value;
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
            animator.setDuration(720);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                phase = (float) a.getAnimatedValue();
                invalidate();
            });
        }
        if (!animator.isStarted()) animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float s = density;
        float left = 1f * s, top = 1f * s, right = w - s, bottom = h - s;
        float cyan = PAITheme.CYAN;
        float blue = PAITheme.ELECTRIC_BLUE;
        float white = PAITheme.ICE_WHITE;

        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(PAITheme.PANEL);
        canvas.drawRoundRect(left, top, right, bottom, 20*s, 20*s, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f*s);
        paint.setColor(armed ? PAITheme.SUCCESS : cyan);
        canvas.drawRoundRect(left, top, right, bottom, 20*s, 20*s, paint);
        paint.setStyle(Paint.Style.FILL);

        float cx = w * .5f;
        float cy = h * .47f;
        paint.setShader(new RadialGradient(cx, cy, 105*s,
                new int[]{0x5530BFFF, 0x183080C0, 0x00102040},
                null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, 105*s, paint);
        paint.setShader(null);

        // Motion trails behind the character.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2*s);
        paint.setColor(0xAA00BFFF);
        float trail = (float) Math.sin(phase);
        for (int i=0;i<3;i++) {
            float yy = cy - 15*s + i*13*s;
            float shift = ((phase/(float)(Math.PI*2)) + i*.28f) % 1f;
            float x1 = cx - (65 + shift*18)*s;
            canvas.drawLine(x1, yy, x1 + (13 + i*3)*s, yy, paint);
        }

        float swing = (float) Math.sin(phase);
        float bounce = Math.abs((float) Math.cos(phase*2f))*3*s;
        float headX = cx;
        float headY = cy - 62*s + bounce;
        float shoulderY = cy - 28*s + bounce;
        float hipY = cy + 20*s + bounce;

        // Legs alternate in a running cycle.
        float legA = swing * 29*s;
        float legB = -legA;
        paint.setStrokeWidth(7*s);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFF66D8FF);
        canvas.drawLine(cx, hipY, cx - 17*s + legA, hipY + 35*s, paint);
        canvas.drawLine(cx - 17*s + legA, hipY + 35*s,
                cx - 28*s + legA*1.45f, hipY + 48*s, paint);
        paint.setColor(0xFF2C9EFF);
        canvas.drawLine(cx, hipY, cx + 17*s + legB, hipY + 35*s, paint);
        canvas.drawLine(cx + 17*s + legB, hipY + 35*s,
                cx + 28*s + legB*1.45f, hipY + 48*s, paint);

        // Arms swing opposite to the legs.
        paint.setStrokeWidth(6*s);
        paint.setColor(0xFFFFB66E);
        canvas.drawLine(cx, shoulderY, cx - 20*s - legB*.45f,
                shoulderY + 17*s, paint);
        canvas.drawLine(cx - 20*s - legB*.45f, shoulderY + 17*s,
                cx - 10*s - legB*.8f, shoulderY + 32*s, paint);
        canvas.drawLine(cx, shoulderY, cx + 20*s - legA*.45f,
                shoulderY + 17*s, paint);
        canvas.drawLine(cx + 20*s - legA*.45f, shoulderY + 17*s,
                cx + 10*s - legA*.8f, shoulderY + 32*s, paint);

        // Body and head.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF1D9FEA);
        canvas.drawRoundRect(cx - 13*s, shoulderY - 4*s,
                cx + 13*s, hipY + 5*s, 10*s, 10*s, paint);
        paint.setColor(0xFFFFC58F);
        canvas.drawCircle(headX, headY, 13*s, paint);
        paint.setColor(0xFF17314A);
        canvas.drawArc(headX - 13*s, headY - 14*s, headX + 13*s, headY + 9*s,
                180, 180, true, paint);
        paint.setColor(0xFF0B2038);
        canvas.drawCircle(headX + 4*s, headY - 1*s, 1.5f*s, paint);

        // Ground shadow.
        paint.setColor(0x6631BFFF);
        canvas.drawOval(cx - 45*s, hipY + 53*s, cx + 45*s, hipY + 63*s, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(12*s);
        paint.setColor(armed ? PAITheme.SUCCESS : cyan);
        canvas.drawText(armed ? "PAI IS ON GUARD" : "INTRUDER SIMULATION",
                cx, h - 17*s, paint);
        paint.setTextSize(9*s);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        paint.setColor(PAITheme.MUTED);
        canvas.drawText("Animated security illustration • not live detection",
                cx, h - 5*s, paint);
    }
}
