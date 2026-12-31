package com.pgraphics.paisystemmanager;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Draws one officer and one phone thief from separate 4x2 sprite atlases.
 * Each character has its own animator and frame timing.
 */
public final class AntiTheftChaseView extends View {
    private static final int COLUMNS = 4;
    private static final int ROWS = 2;
    private static final int FRAME_COUNT = 8;

    private final Bitmap background;
    private final Bitmap officerAtlas;
    private final Bitmap thiefAtlas;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source = new Rect();
    private final RectF destination = new RectF();
    private final ValueAnimator officerAnimator;
    private final ValueAnimator thiefAnimator;
    private int officerFrame;
    private int thiefFrame;

    public AntiTheftChaseView(Context context) {
        super(context);
        background = BitmapFactory.decodeResource(getResources(), R.drawable.anti_theft_background);
        officerAtlas = BitmapFactory.decodeResource(getResources(), R.drawable.anti_theft_officer_atlas);
        thiefAtlas = BitmapFactory.decodeResource(getResources(), R.drawable.anti_theft_thief_atlas);

        if (background == null || officerAtlas == null || thiefAtlas == null) {
            throw new IllegalStateException("Anti Theft animation artwork could not be loaded.");
        }
        if (officerAtlas.getWidth() % COLUMNS != 0
                || officerAtlas.getHeight() % ROWS != 0
                || thiefAtlas.getWidth() % COLUMNS != 0
                || thiefAtlas.getHeight() % ROWS != 0) {
            throw new IllegalStateException("Anti Theft sprite sheets must use a 4 by 2 layout.");
        }

        officerAnimator = createAnimator(760, frame -> {
            officerFrame = frame;
            invalidate();
        });
        thiefAnimator = createAnimator(910, frame -> {
            thiefFrame = frame;
            invalidate();
        });
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
    }

    private ValueAnimator createAnimator(long duration, FrameUpdate update) {
        ValueAnimator animator = ValueAnimator.ofInt(0, FRAME_COUNT - 1);
        animator.setDuration(duration);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(value -> update.set((Integer) value.getAnimatedValue()));
        return animator;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!officerAnimator.isStarted()) officerAnimator.start();
        if (!thiefAnimator.isStarted()) thiefAnimator.start();
    }

    @Override protected void onDetachedFromWindow() {
        officerAnimator.cancel();
        thiefAnimator.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;

        drawCover(canvas, background, 0, 0, width, height);

        float characterWidth = width * 0.43f;
        float characterHeight = height * 0.78f;
        float top = height * 0.13f;
        drawFrame(canvas, officerAtlas, officerFrame,
                width * 0.02f, top, characterWidth, characterHeight);
        drawFrame(canvas, thiefAtlas, thiefFrame,
                width * 0.55f, top, characterWidth, characterHeight);
    }

    private void drawCover(Canvas canvas, Bitmap bitmap, float left, float top,
                           float width, float height) {
        float scale = Math.max(width / bitmap.getWidth(), height / bitmap.getHeight());
        float drawWidth = bitmap.getWidth() * scale;
        float drawHeight = bitmap.getHeight() * scale;
        destination.set(left + (width - drawWidth) / 2f,
                top + (height - drawHeight) / 2f,
                left + (width + drawWidth) / 2f,
                top + (height + drawHeight) / 2f);
        canvas.drawBitmap(bitmap, null, destination, paint);
    }

    private void drawFrame(Canvas canvas, Bitmap atlas, int frame,
                           float left, float top, float width, float height) {
        int frameWidth = atlas.getWidth() / COLUMNS;
        int frameHeight = atlas.getHeight() / ROWS;
        int column = frame % COLUMNS;
        int row = frame / COLUMNS;
        source.set(column * frameWidth, row * frameHeight,
                (column + 1) * frameWidth, (row + 1) * frameHeight);
        destination.set(left, top, left + width, top + height);
        canvas.drawBitmap(atlas, source, destination, paint);
    }

    private interface FrameUpdate {
        void set(int frame);
    }
}
