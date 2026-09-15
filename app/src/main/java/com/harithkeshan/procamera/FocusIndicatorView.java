package com.harithkeshan.procamera;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

public class FocusIndicatorView extends View {

    private float focusX = -1;
    private float focusY = -1;
    private boolean isVisible = false;
    private boolean isLocked = false;
    private float scaleFactor = 1.0f;
    private float alphaFactor = 1.0f;

    private Paint ringPaint;
    private Paint bracketPaint;
    private Paint centerDotPaint;

    private final Handler autoDismissHandler = new Handler(Looper.getMainLooper());
    private Runnable autoDismissRunnable;

    private static final float BOX_SIZE_DP = 68f;
    private float boxSizePx;

    public FocusIndicatorView(Context context) {
        super(context);
        init();
    }

    public FocusIndicatorView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;
        boxSizePx = BOX_SIZE_DP * density;

        ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(1.8f * density);
        ringPaint.setColor(Color.parseColor("#FFC107")); // Amber Yellow

        bracketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bracketPaint.setStyle(Paint.Style.STROKE);
        bracketPaint.setStrokeWidth(3.0f * density);
        bracketPaint.setStrokeCap(Paint.Cap.SQUARE);
        bracketPaint.setColor(Color.parseColor("#FFC107"));

        centerDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        centerDotPaint.setStyle(Paint.Style.FILL);
        centerDotPaint.setColor(Color.parseColor("#FFC107"));

        autoDismissRunnable = () -> {
            ValueAnimator fadeOut = ValueAnimator.ofFloat(1.0f, 0.0f);
            fadeOut.setDuration(280);
            fadeOut.addUpdateListener(animation -> {
                alphaFactor = (float) animation.getAnimatedValue();
                invalidate();
            });
            fadeOut.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    isVisible = false;
                    invalidate();
                }
            });
            fadeOut.start();
        };
    }

    public void showTapFocus(float x, float y) {
        triggerFocusAnimation(x, y, false);
    }

    public void showLockFocus(float x, float y) {
        triggerFocusAnimation(x, y, true);
    }

    private void triggerFocusAnimation(float x, float y, boolean locked) {
        autoDismissHandler.removeCallbacks(autoDismissRunnable);
        this.focusX = x;
        this.focusY = y;
        this.isLocked = locked;
        this.isVisible = true;
        this.alphaFactor = 1.0f;

        ValueAnimator scaleAnim = ValueAnimator.ofFloat(1.35f, 1.0f);
        scaleAnim.setDuration(240);
        scaleAnim.setInterpolator(new DecelerateInterpolator(1.8f));
        scaleAnim.addUpdateListener(animation -> {
            scaleFactor = (float) animation.getAnimatedValue();
            invalidate();
        });
        scaleAnim.start();

        // Automatically fades out after 2.0 seconds
        autoDismissHandler.postDelayed(autoDismissRunnable, 2000);
    }

    public void clearFocus() {
        autoDismissHandler.removeCallbacks(autoDismissRunnable);
        this.isVisible = false;
        this.isLocked = false;
        invalidate();
    }

    public boolean isLocked() {
        return isLocked;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!isVisible || focusX < 0 || focusY < 0) return;

        float currentHalf = (boxSizePx * scaleFactor) / 2.0f;
        float left = focusX - currentHalf;
        float top = focusY - currentHalf;
        float right = focusX + currentHalf;
        float bottom = focusY + currentHalf;

        int color = isLocked ? Color.parseColor("#FF9800") : Color.parseColor("#FFC107");
        int alpha = (int) (alphaFactor * 255);

        ringPaint.setColor(color);
        ringPaint.setAlpha(alpha);
        bracketPaint.setColor(color);
        bracketPaint.setAlpha(alpha);
        centerDotPaint.setColor(color);
        centerDotPaint.setAlpha(alpha);

        // 1. Draw Focus Box Outline
        canvas.drawRect(left, top, right, bottom, ringPaint);

        // 2. Draw Corner Accents
        float cornerLen = currentHalf * 0.38f;
        // Top-Left
        canvas.drawLine(left, top, left + cornerLen, top, bracketPaint);
        canvas.drawLine(left, top, left, top + cornerLen, bracketPaint);
        // Top-Right
        canvas.drawLine(right, top, right - cornerLen, top, bracketPaint);
        canvas.drawLine(right, top, right, top + cornerLen, bracketPaint);
        // Bottom-Left
        canvas.drawLine(left, bottom, left + cornerLen, bottom, bracketPaint);
        canvas.drawLine(left, bottom, left, bottom - cornerLen, bracketPaint);
        // Bottom-Right
        canvas.drawLine(right, bottom, right - cornerLen, bottom, bracketPaint);
        canvas.drawLine(right, bottom, right, bottom - cornerLen, bracketPaint);

        // 3. Center Target Dot
        canvas.drawCircle(focusX, focusY, 2.5f * getResources().getDisplayMetrics().density, centerDotPaint);
    }
}
