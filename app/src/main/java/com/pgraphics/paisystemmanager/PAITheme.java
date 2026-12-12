package com.pgraphics.paisystemmanager;

import android.app.AlertDialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.LinearGradient;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

/**
 * Shared visual foundation for the P AI System Manager interface.
 * Draws a vivid electric-blue command-centre field with layered light,
 * digital gridwork and restrained circuit pathways.
 */
public final class PAITheme {
    public static final int ELECTRIC_BLUE = Color.rgb(35, 145, 255);
    public static final int ROYAL_BLUE = Color.rgb(5, 82, 205);
    public static final int CYAN = Color.rgb(95, 238, 255);
    public static final int ICE_WHITE = Color.rgb(245, 250, 255);
    public static final int PANEL = Color.rgb(7, 65, 155);
    public static final int PANEL_LIGHT = Color.rgb(12, 100, 205);
    public static final int MUTED = Color.rgb(205, 230, 255);

    private PAITheme() { }

    public static Drawable createTechBackground() {
        return new TechBackground();
    }

    /** Refined blue gradient for navigation bars and command surfaces. */
    public static GradientDrawable createTechBarBackground() {
        GradientDrawable bar = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {
                        Color.rgb(3, 55, 160),
                        Color.rgb(8, 112, 235),
                        Color.rgb(3, 65, 175)
                });
        bar.setStroke(1, Color.argb(150, 95, 238, 255));
        return bar;
    }

    public static void showDialog(AlertDialog.Builder builder, boolean lightTheme) {
        if (builder == null) return;
        AlertDialog dialog = builder.create();
        dialog.show();
        styleDialog(dialog, lightTheme);
    }

    public static void styleDialog(AlertDialog dialog, boolean lightTheme) {
        if (dialog == null) return;
        if (dialog.getWindow() != null) {
            GradientDrawable surface = new GradientDrawable();
            surface.setColor(lightTheme ? Color.rgb(239, 247, 255) : PANEL);
            surface.setCornerRadius(22f);
            surface.setStroke(2, lightTheme ? ELECTRIC_BLUE : CYAN);
            dialog.getWindow().setBackgroundDrawable(surface);
            dialog.getWindow().setDimAmount(0.68f);
        }
        int primary = lightTheme ? Color.rgb(12, 45, 91) : ICE_WHITE;
        int accent = lightTheme ? ROYAL_BLUE : CYAN;
        View title = dialog.findViewById(android.R.id.title);
        if (title instanceof TextView) ((TextView) title).setTextColor(primary);
        View message = dialog.findViewById(android.R.id.message);
        if (message instanceof TextView) ((TextView) message).setTextColor(primary);
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (positive != null) positive.setTextColor(accent);
        if (negative != null) negative.setTextColor(accent);
        if (neutral != null) neutral.setTextColor(accent);
        ListView list = dialog.getListView();
        if (list != null) {
            list.setBackgroundColor(lightTheme ? Color.rgb(239, 247, 255) : PANEL);
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                if (child instanceof TextView) ((TextView) child).setTextColor(primary);
            }
        }
    }

    private static final class TechBackground extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0 || h <= 0) return;

            // Deep-to-electric blue foundation.
            paint.setShader(new LinearGradient(0, 0, w * 0.78f, h,
                    new int[] {
                            Color.rgb(3, 48, 158),
                            Color.rgb(8, 111, 242),
                            Color.rgb(4, 57, 177)
                    }, null, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);
            paint.setShader(null);

            // Soft luminous zones add depth without washing out the controls.
            paint.setShader(new RadialGradient(
                    w * 0.18f, h * 0.20f, Math.max(w, h) * 0.52f,
                    new int[] {
                            Color.argb(82, 35, 177, 255),
                            Color.argb(0, 35, 177, 255)
                    }, null, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);
            paint.setShader(new RadialGradient(
                    w * 0.88f, h * 0.78f, Math.max(w, h) * 0.46f,
                    new int[] {
                            Color.argb(65, 0, 220, 255),
                            Color.argb(0, 0, 220, 255)
                    }, null, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);
            paint.setShader(null);

            // Fine digital grid.
            paint.setColor(Color.argb(31, 170, 238, 255));
            paint.setStrokeWidth(1f);
            float step = Math.max(32f, w / 13f);
            for (float x = step; x < w; x += step) {
                canvas.drawLine(x, 0, x, h, paint);
            }
            for (float y = step; y < h; y += step) {
                canvas.drawLine(0, y, w, y, paint);
            }

            // Circuit traces are concentrated toward the edges to protect readability.
            paint.setColor(Color.argb(112, 115, 239, 255));
            paint.setStrokeWidth(1.7f);
            paint.setStyle(Paint.Style.STROKE);

            path.reset();
            path.moveTo(0, h * 0.15f);
            path.lineTo(w * 0.10f, h * 0.15f);
            path.lineTo(w * 0.16f, h * 0.21f);
            path.lineTo(w * 0.27f, h * 0.21f);
            path.lineTo(w * 0.32f, h * 0.26f);
            canvas.drawPath(path, paint);

            path.reset();
            path.moveTo(0, h * 0.82f);
            path.lineTo(w * 0.09f, h * 0.82f);
            path.lineTo(w * 0.15f, h * 0.76f);
            path.lineTo(w * 0.25f, h * 0.76f);
            canvas.drawPath(path, paint);

            path.reset();
            path.moveTo(w, h * 0.69f);
            path.lineTo(w * 0.89f, h * 0.69f);
            path.lineTo(w * 0.83f, h * 0.63f);
            path.lineTo(w * 0.72f, h * 0.63f);
            path.lineTo(w * 0.67f, h * 0.58f);
            canvas.drawPath(path, paint);

            path.reset();
            path.moveTo(w, h * 0.27f);
            path.lineTo(w * 0.91f, h * 0.27f);
            path.lineTo(w * 0.85f, h * 0.33f);
            path.lineTo(w * 0.77f, h * 0.33f);
            canvas.drawPath(path, paint);

            path.reset();
            path.moveTo(w * 0.76f, 0);
            path.lineTo(w * 0.76f, h * 0.09f);
            path.lineTo(w * 0.70f, h * 0.15f);
            path.lineTo(w * 0.70f, h * 0.22f);
            canvas.drawPath(path, paint);

            path.reset();
            path.moveTo(w * 0.22f, h);
            path.lineTo(w * 0.22f, h * 0.91f);
            path.lineTo(w * 0.28f, h * 0.85f);
            path.lineTo(w * 0.38f, h * 0.85f);
            canvas.drawPath(path, paint);

            // Small data nodes at the ends of the circuit traces.
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(150, 115, 245, 255));
            float node = Math.max(2.5f, w / 115f);
            canvas.drawCircle(w * 0.32f, h * 0.26f, node, paint);
            canvas.drawCircle(w * 0.25f, h * 0.76f, node, paint);
            canvas.drawCircle(w * 0.67f, h * 0.58f, node, paint);
            canvas.drawCircle(w * 0.77f, h * 0.33f, node, paint);
            canvas.drawCircle(w * 0.70f, h * 0.22f, node, paint);
            canvas.drawCircle(w * 0.38f, h * 0.85f, node, paint);

            // A restrained luminous sweep near the lower edge.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setColor(Color.argb(65, 90, 230, 255));
            canvas.drawLine(w * 0.08f, h * 0.965f, w * 0.92f, h * 0.965f, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
        }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
