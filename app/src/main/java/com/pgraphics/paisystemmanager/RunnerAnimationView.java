package com.pgraphics.paisystemmanager;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Lightweight, original vector cartoon runner for the PAI Anti-Theft screen.
 * Drawn locally with Canvas: no image downloads, external animation library,
 * or background service is required.
 */
public final class RunnerAnimationView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator animator;
    private float phase;

    private final int navy = 0xFF07182B;
    private final int cyan = 0xFF00C8F5;
    private final int coral = 0xFFFF946B;
    private final int white = 0xFFEAF6FF;
    private final int ink = 0xFF101C2B;
    private final int gold = 0xFFFFC857;

    public RunnerAnimationView(Context context) {
        super(context);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        animator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
        animator.setDuration(760);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(value -> {
            phase = (float) value.getAnimatedValue();
            invalidate();
        });
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!animator.isStarted()) animator.start();
    }

    @Override protected void onDetachedFromWindow() {
        animator.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        paint.setShader(new LinearGradient(0, 0, w, h,
                new int[] { 0xFF0D3453, 0xFF0A223C, 0xFF102B45 },
                null, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(new RectF(0, 0, w, h), dp(12), dp(12), paint);
        paint.setShader(null);

        // Soft cyan/orange motion streaks keep the scene lively but restrained.
        float centerX = w * 0.53f;
        float floorY = h * 0.82f;
        paint.setStrokeWidth(dp(2));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0x5544CFFF);
        for (int i = 0; i < 4; i++) {
            float y = h * (0.28f + i * 0.105f);
            float shift = (float) Math.sin(phase + i) * dp(5);
            canvas.drawLine(w * 0.12f + shift, y, w * 0.29f + shift, y, paint);
        }
        paint.setColor(0x66FF946B);
        canvas.drawLine(w * 0.72f, h * 0.30f, w * 0.86f, h * 0.30f, paint);

        // Ground shadow and dashed running track.
        paint.setColor(0x55000000);
        canvas.drawOval(centerX - dp(42), floorY - dp(2),
                centerX + dp(42), floorY + dp(8), paint);
        paint.setColor(0x6677DDF5);
        paint.setStrokeWidth(dp(1));
        canvas.drawLine(w * 0.20f, floorY + dp(8), w * 0.83f, floorY + dp(8), paint);
        for (int i = 0; i < 7; i++) {
            float x = w * 0.25f + i * w * 0.075f;
            canvas.drawCircle(x, floorY + dp(8), dp(1.4f), paint);
        }

        float bounce = (float) Math.abs(Math.sin(phase * 2)) * dp(4);
        float bodyY = floorY - dp(53) - bounce;
        float swing = (float) Math.sin(phase);
        float legSwing = (float) Math.sin(phase + 0.35f);
        float scale = Math.min(1f, Math.min(w / dp(280), h / dp(142)));
        canvas.save();
        canvas.translate(centerX, bodyY);
        canvas.scale(scale, scale);

        // Back leg and shoe.
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(7));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(ink);
        float backKneeX = -dp(13) - legSwing * dp(12);
        float backKneeY = dp(30) + Math.max(0, swing) * dp(8);
        canvas.drawLine(-dp(7), dp(15), backKneeX, backKneeY, paint);
        canvas.drawLine(backKneeX, backKneeY,
                -dp(25) + legSwing * dp(18), dp(49) - Math.max(0, swing) * dp(10), paint);
        paint.setStrokeWidth(dp(8));
        paint.setColor(gold);
        canvas.drawLine(-dp(25) + legSwing * dp(18), dp(49) - Math.max(0, swing) * dp(10),
                -dp(34) + legSwing * dp(18), dp(49) - Math.max(0, swing) * dp(10), paint);

        // Forward leg.
        float frontKneeX = dp(12) + legSwing * dp(13);
        float frontKneeY = dp(32) - Math.max(0, swing) * dp(13);
        paint.setStrokeWidth(dp(7));
        paint.setColor(ink);
        canvas.drawLine(dp(7), dp(15), frontKneeX, frontKneeY, paint);
        canvas.drawLine(frontKneeX, frontKneeY,
                dp(26) - legSwing * dp(18), dp(49) + Math.max(0, swing) * dp(4), paint);
        paint.setStrokeWidth(dp(8));
        paint.setColor(gold);
        canvas.drawLine(dp(26) - legSwing * dp(18), dp(49) + Math.max(0, swing) * dp(4),
                dp(36) - legSwing * dp(18), dp(49) + Math.max(0, swing) * dp(4), paint);

        // Arms swing opposite the legs.
        paint.setStrokeWidth(dp(6));
        paint.setColor(coral);
        canvas.drawLine(-dp(8), -dp(20), -dp(23) + swing * dp(9),
                -dp(5) - swing * dp(12), paint);
        canvas.drawLine(-dp(23) + swing * dp(9), -dp(5) - swing * dp(12),
                -dp(30) + swing * dp(12), dp(4) - swing * dp(10), paint);
        canvas.drawLine(dp(8), -dp(20), dp(23) - swing * dp(9),
                -dp(8) + swing * dp(12), paint);
        canvas.drawLine(dp(23) - swing * dp(9), -dp(8) + swing * dp(12),
                dp(30) - swing * dp(12), dp(2) + swing * dp(10), paint);

        // Jacket/body.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(coral);
        canvas.drawRoundRect(new RectF(-dp(14), -dp(32), dp(14), dp(19)),
                dp(9), dp(9), paint);
        paint.setColor(white);
        canvas.drawRoundRect(new RectF(-dp(10), -dp(25), dp(10), -dp(20)),
                dp(2), dp(2), paint);
        canvas.drawRoundRect(new RectF(-dp(10), -dp(13), dp(10), -dp(8)),
                dp(2), dp(2), paint);

        // Neck and cartoon head.
        paint.setColor(0xFFE9B58D);
        canvas.drawRoundRect(new RectF(-dp(5), -dp(39), dp(5), -dp(29)),
                dp(3), dp(3), paint);
        paint.setColor(0xFFE9B58D);
        canvas.drawCircle(0, -dp(48), dp(15), paint);

        // Beanie and small eye mask make the character read as a playful thief.
        paint.setColor(ink);
        canvas.drawArc(new RectF(-dp(16), -dp(64), dp(16), -dp(39)),
                180, 180, true, paint);
        paint.setColor(0xFF25384C);
        canvas.drawRoundRect(new RectF(-dp(14), -dp(52), dp(14), -dp(45)),
                dp(3), dp(3), paint);
        paint.setColor(white);
        canvas.drawCircle(-dp(5), -dp(49), dp(1.8f), paint);
        canvas.drawCircle(dp(5), -dp(49), dp(1.8f), paint);
        paint.setColor(cyan);
        canvas.drawCircle(dp(11), -dp(60), dp(2.2f), paint);

        canvas.restore();

        // Small label anchored to the scene.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFB8D8EB);
        paint.setTextSize(dp(9));
        paint.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        canvas.drawText("KEEP YOUR DEVICE IN SIGHT", dp(12), h - dp(10), paint);
    }

    private float dp(int value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
