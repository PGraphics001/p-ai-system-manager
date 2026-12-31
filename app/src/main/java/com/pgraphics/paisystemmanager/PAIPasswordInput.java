package com.pgraphics.paisystemmanager;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Shared outlined eye control for revealing and concealing password/PIN fields. */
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

        EyeToggle eye = new EyeToggle(context);
        eye.setContentDescription("Show password");
        eye.setClickable(true);
        eye.setFocusable(true);
        eye.setOnClickListener(v -> {
            int selection = input.getSelectionStart();
            boolean showPassword = !eye.isPasswordVisible();
            eye.setPasswordVisible(showPassword);

            if (showPassword) {
                input.setTransformationMethod(
                        HideReturnsTransformationMethod.getInstance());
                eye.setContentDescription("Hide password");
            } else {
                input.setTransformationMethod(
                        PasswordTransformationMethod.getInstance());
                eye.setContentDescription("Show password");
            }

            int length = input.length();
            if (selection >= 0) {
                input.setSelection(Math.min(selection, length));
            }
        });

        int eyeWidth = dp(context, 48);
        container.addView(eye, new LinearLayout.LayoutParams(
                eyeWidth, height > 0 ? height : ViewGroup.LayoutParams.WRAP_CONTENT));
        return container;
    }

    /** Draws a clean transparent eye outline; a diagonal slash marks hidden text. */
    private static final class EyeToggle extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean passwordVisible;

        EyeToggle(Context context) {
            super(context);
            setBackground(null);
            setMinimumWidth(dp(context, 48));
            setMinimumHeight(dp(context, 44));
            paint.setColor(PAITheme.CYAN);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(context, 1.8f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        boolean isPasswordVisible() {
            return passwordVisible;
        }

        void setPasswordVisible(boolean visible) {
            passwordVisible = visible;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float eyeWidth = dp(getContext(), 25);
            float eyeHeight = dp(getContext(), 15);

            Path outline = new Path();
            outline.moveTo(cx - eyeWidth / 2f, cy);
            outline.cubicTo(cx - eyeWidth / 4f, cy - eyeHeight,
                    cx + eyeWidth / 4f, cy - eyeHeight,
                    cx + eyeWidth / 2f, cy);
            outline.cubicTo(cx + eyeWidth / 4f, cy + eyeHeight,
                    cx - eyeWidth / 4f, cy + eyeHeight,
                    cx - eyeWidth / 2f, cy);
            canvas.drawPath(outline, paint);

            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(cx, cy, dp(getContext(), 3.1f), paint);
            paint.setStyle(Paint.Style.STROKE);

            if (!passwordVisible) {
                // Crossed eye = password is concealed.
                canvas.drawLine(cx - eyeWidth * 0.58f, cy + eyeHeight * 0.82f,
                        cx + eyeWidth * 0.58f, cy - eyeHeight * 0.82f, paint);
            }
        }
    }

    private static int dp(Context context, float value) {
        return (int) (value * context.getResources()
                .getDisplayMetrics().density + 0.5f);
    }
}
