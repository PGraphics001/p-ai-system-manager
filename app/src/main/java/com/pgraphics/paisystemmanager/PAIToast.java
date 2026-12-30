package com.pgraphics.paisystemmanager;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Branded, readable in-app toast notifications for P AI.
 *
 * Android controls the timing and placement of Toast windows, while this
 * custom view provides PAI's navy-and-cyan visual identity.
 */
public final class PAIToast {
    private PAIToast() { }

    public static Toast makeText(Context context, CharSequence message, int duration) {
        Context appContext = context;
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(density, 13), dp(density, 11),
                dp(density, 17), dp(density, 11));

        GradientDrawable background = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {
                        Color.rgb(5, 23, 45),
                        Color.rgb(9, 43, 78),
                        Color.rgb(5, 23, 45)
                });
        background.setCornerRadius(dp(density, 17));
        background.setStroke(dp(density, 1), Color.rgb(0, 185, 245));
        card.setBackground(background);
        card.setElevation(dp(density, 9));

        TextView emblem = new TextView(context);
        emblem.setText("P");
        emblem.setTextColor(Color.rgb(5, 23, 45));
        emblem.setTextSize(18);
        emblem.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        emblem.setGravity(Gravity.CENTER);
        GradientDrawable emblemBackground = new GradientDrawable();
        emblemBackground.setColor(Color.rgb(0, 205, 255));
        emblemBackground.setShape(GradientDrawable.OVAL);
        emblem.setBackground(emblemBackground);
        card.addView(emblem, new LinearLayout.LayoutParams(
                dp(density, 38), dp(density, 38)));

        LinearLayout textColumn = new LinearLayout(context);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.setPadding(dp(density, 11), 0, 0, 0);

        TextView brand = new TextView(context);
        brand.setText("P AI  •  SYSTEM MESSAGE");
        brand.setTextColor(Color.rgb(0, 205, 255));
        brand.setTextSize(9);
        brand.setLetterSpacing(0.08f);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        textColumn.addView(brand);

        TextView body = new TextView(context);
        body.setText(message == null ? "" : message);
        body.setTextColor(Color.rgb(240, 248, 255));
        body.setTextSize(13);
        body.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        body.setMaxLines(3);
        body.setMaxWidth(context.getResources().getDisplayMetrics().widthPixels
                - dp(density, 105));
        body.setPadding(0, dp(density, 3), 0, 0);
        textColumn.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(textColumn, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Toast toast = Toast.makeText(appContext, "", duration);
        toast.setView(card);
        toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL,
                0, dp(density, 82));
        return toast;
    }

    private static int dp(float density, int value) {
        return (int) (value * density + 0.5f);
    }
}
