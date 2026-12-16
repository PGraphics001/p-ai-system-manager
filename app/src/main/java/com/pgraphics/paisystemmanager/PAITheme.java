package com.pgraphics.paisystemmanager;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

/** Shared electric-blue visual system for P AI System Manager. */
public final class PAITheme {
    public static final int BACKGROUND = Color.rgb(5, 18, 36);
    public static final int ELECTRIC_BLUE = Color.rgb(0, 145, 255);
    public static final int ROYAL_BLUE = Color.rgb(0, 92, 210);
    public static final int CYAN = Color.rgb(0, 205, 255);
    public static final int ICE_WHITE = Color.rgb(240, 248, 255);
    public static final int PANEL = Color.rgb(9, 31, 58);
    public static final int PANEL_LIGHT = Color.rgb(13, 48, 84);
    public static final int MUTED = Color.rgb(174, 207, 232);
    public static final int SUCCESS = Color.rgb(91, 190, 145);
    public static final int WARNING = Color.rgb(255, 190, 95);
    public static final int DANGER = Color.rgb(255, 105, 105);
    public static final int DANGER_PANEL = Color.rgb(105, 35, 85);
    public static final int CARD_ACCENT = Color.rgb(43, 66, 91);
    public static final int AVATAR = Color.rgb(38, 77, 105);

    private PAITheme() { }

    public static GradientDrawable createTechBackground() {
        GradientDrawable background = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {
                        Color.rgb(4, 17, 35),
                        Color.rgb(7, 35, 68),
                        Color.rgb(5, 22, 44)
                });
        background.setGradientType(GradientDrawable.LINEAR_GRADIENT);
        return background;
    }

    public static GradientDrawable createTechBarBackground() {
        GradientDrawable bar = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {
                        Color.rgb(5, 23, 45),
                        Color.rgb(9, 43, 78),
                        Color.rgb(5, 23, 45)
                });
        bar.setStroke(1, Color.argb(150, 0, 170, 255));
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
            surface.setColor(lightTheme ? Color.rgb(242, 248, 253) : PANEL);
            surface.setCornerRadius(18f);
            surface.setStroke(1, lightTheme ? ELECTRIC_BLUE : CYAN);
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
            list.setBackgroundColor(lightTheme ? Color.rgb(242, 248, 253) : PANEL);
            for (int i = 0; i < list.getChildCount(); i++) {
                View child = list.getChildAt(i);
                if (child instanceof TextView) ((TextView) child).setTextColor(primary);
            }
        }
    }
}
