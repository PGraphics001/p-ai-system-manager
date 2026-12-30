package com.pgraphics.paisystemmanager;

import android.content.Context;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared PAI eye control for revealing and concealing password/PIN fields. */
public final class PAIPasswordInput {
    private PAIPasswordInput() { }

    public static LinearLayout wrap(Context context, EditText input) {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setGravity(Gravity.CENTER_VERTICAL);

        ViewGroup.LayoutParams original = input.getLayoutParams();
        int height = original == null
                ? ViewGroup.LayoutParams.WRAP_CONTENT : original.height;
        LinearLayout.LayoutParams fieldParams =
                new LinearLayout.LayoutParams(0, height, 1f);
        input.setLayoutParams(fieldParams);
        container.addView(input, fieldParams);

        TextView eye = new TextView(context);
        eye.setText("👁️");
        eye.setTextSize(20);
        eye.setGravity(Gravity.CENTER);
        eye.setTextColor(PAITheme.CYAN);
        eye.setPadding(dp(context, 8), dp(context, 8),
                dp(context, 8), dp(context, 8));
        eye.setContentDescription("Show password");
        eye.setClickable(true);
        eye.setFocusable(true);

        final boolean[] visible = { false };
        eye.setOnClickListener(v -> {
            int selection = input.getSelectionStart();
            visible[0] = !visible[0];
            if (visible[0]) {
                input.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance());
                eye.setText("🙈");
                eye.setContentDescription("Hide password");
            } else {
                input.setTransformationMethod(
                        PasswordTransformationMethod.getInstance());
                eye.setText("👁️");
                eye.setContentDescription("Show password");
            }
            int length = input.length();
            if (selection >= 0) {
                int safeSelection = Math.min(selection, length);
                input.setSelection(safeSelection);
            }
        });

        int eyeWidth = dp(context, 48);
        container.addView(eye, new LinearLayout.LayoutParams(
                eyeWidth, height > 0 ? height : ViewGroup.LayoutParams.WRAP_CONTENT));
        return container;
    }

    private static int dp(Context context, int value) {
        return (int) (value * context.getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}
