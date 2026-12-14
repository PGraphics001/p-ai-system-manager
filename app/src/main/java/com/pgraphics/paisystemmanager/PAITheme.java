package com.pgraphics.paisystemmanager;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

/**
 * Calm, low-glare visual foundation for P AI System Manager.
 * Uses deep navy surfaces and muted blue accents without neon glow or grid effects.
 */
public final class PAITheme {
    public static final int ELECTRIC_BLUE = Color.rgb(91, 151, 198);
    public static final int ROYAL_BLUE = Color.rgb(54, 105, 151);
    public static final int CYAN = Color.rgb(105, 190, 216);
    public static final int ICE_WHITE = Color.rgb(238, 244, 250);
    public static final int PANEL = Color.rgb(17, 38, 62);
    public static final int PANEL_LIGHT = Color.rgb(24, 50, 78);
    public static final int MUTED = Color.rgb(174, 194, 212);

    private PAITheme() { }

    public static GradientDrawable createTechBackground() {
        GradientDrawable background = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {
                        Color.rgb(7, 17, 31),
                        Color.rgb(11, 25, 43),
                        Color.rgb(7, 18, 33)
                });
        return background;
    }

    /** Subtle navy toolbar surface with a quiet steel-blue divider. */
    public static GradientDrawable createTechBarBackground() {
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(Color.rgb(13, 30, 50));
        bar.setStroke(1, Color.rgb(43, 70, 96));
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
            surface.setColor(lightTheme ? Color.rgb(239, 245, 250) : PANEL);
            surface.setCornerRadius(18f);
            surface.setStroke(1, lightTheme ? ELECTRIC_BLUE : Color.rgb(54, 82, 108));
            dialog.getWindow().setBackgroundDrawable(surface);
            dialog.getWindow().setDimAmount(0.55f);
        }
        int primary = lightTheme ? Color.rgb(20, 39, 58) : ICE_WHITE;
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
            list.setBackgroundColor(lightTheme ? Color.rgb(239, 245, 250) : PANEL);
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                if (child instanceof TextView) ((TextView) child).setTextColor(primary);
            }
        }
    }
}
