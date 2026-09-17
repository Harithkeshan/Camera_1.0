package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.OverScroller;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ProWheelView extends View {

    public interface OnValueChangeListener {
        void onValueChanged(int index, String value, boolean isUserInteraction);
    }

    private final List<String> items = new ArrayList<>();
    private int selectedIndex = 0;
    private OnValueChangeListener listener;

    private Paint tickMinorPaint;
    private Paint tickMajorPaint;
    private Paint centerNeedlePaint;

    private float tickSpacingPx = 64f;
    private float currentScrollOffset = 0f; // in pixels
    private OverScroller scroller;
    private GestureDetector gestureDetector;
    private boolean isDragging = false;
    private int lastHapticIndex = -1;

    public ProWheelView(Context context) {
        super(context);
        init(context);
    }

    public ProWheelView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ProWheelView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        setClickable(true);
        setFocusable(true);

        float density = context.getResources().getDisplayMetrics().density;
        tickSpacingPx = 28f * density;

        tickMinorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        tickMinorPaint.setColor(Color.parseColor("#99FFFFFF"));
        tickMinorPaint.setStrokeWidth(2f * density);
        tickMinorPaint.setStrokeCap(Paint.Cap.ROUND);

        tickMajorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        tickMajorPaint.setColor(Color.parseColor("#FFFFFFFF"));
        tickMajorPaint.setStrokeWidth(2.8f * density);
        tickMajorPaint.setStrokeCap(Paint.Cap.ROUND);

        centerNeedlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        centerNeedlePaint.setColor(Color.parseColor("#FFB300")); // Brand Amber
        centerNeedlePaint.setStrokeWidth(3.5f * density);
        centerNeedlePaint.setStrokeCap(Paint.Cap.ROUND);

        scroller = new OverScroller(context);

        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                if (!scroller.isFinished()) {
                    scroller.abortAnimation();
                }
                isDragging = true;
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
                currentScrollOffset += distanceX;
                clampScrollOffset();
                invalidate();
                checkIndexChange(true);
                return true;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (items.isEmpty()) return false;
                int maxScroll = (int) ((items.size() - 1) * tickSpacingPx);
                scroller.fling(
                        (int) currentScrollOffset, 0,
                        (int) -velocityX, 0,
                        0, maxScroll,
                        0, 0
                );
                invalidate();
                return true;
            }
        });
    }

    public void setItems(List<String> newItems, int defaultIndex) {
        this.items.clear();
        if (newItems != null) {
            this.items.addAll(newItems);
        }
        setSelectedIndex(defaultIndex, false);
        invalidate();
    }

    public void setSelectedIndex(int index, boolean notifyListener) {
        if (items.isEmpty()) {
            selectedIndex = 0;
            currentScrollOffset = 0f;
            return;
        }
        selectedIndex = Math.max(0, Math.min(index, items.size() - 1));
        currentScrollOffset = selectedIndex * tickSpacingPx;
        lastHapticIndex = selectedIndex;
        if (notifyListener && listener != null) {
            listener.onValueChanged(selectedIndex, items.get(selectedIndex), false);
        }
        invalidate();
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public String getSelectedValue() {
        if (items.isEmpty() || selectedIndex < 0 || selectedIndex >= items.size()) {
            return "";
        }
        return items.get(selectedIndex);
    }

    public void setOnValueChangeListener(OnValueChangeListener listener) {
        this.listener = listener;
    }

    private void clampScrollOffset() {
        if (items.isEmpty()) {
            currentScrollOffset = 0f;
            return;
        }
        float maxOffset = (items.size() - 1) * tickSpacingPx;
        if (currentScrollOffset < 0) currentScrollOffset = 0;
        if (currentScrollOffset > maxOffset) currentScrollOffset = maxOffset;
    }

    private void checkIndexChange(boolean isUser) {
        if (items.isEmpty()) return;
        int newIndex = Math.round(currentScrollOffset / tickSpacingPx);
        newIndex = Math.max(0, Math.min(newIndex, items.size() - 1));
        if (newIndex != selectedIndex) {
            selectedIndex = newIndex;
            if (newIndex != lastHapticIndex) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                lastHapticIndex = newIndex;
            }
            if (listener != null) {
                listener.onValueChanged(selectedIndex, items.get(selectedIndex), isUser);
            }
        }
    }

    private void snapToNearest() {
        if (items.isEmpty()) return;
        int targetIndex = Math.round(currentScrollOffset / tickSpacingPx);
        targetIndex = Math.max(0, Math.min(targetIndex, items.size() - 1));
        int targetScroll = (int) (targetIndex * tickSpacingPx);
        int dx = targetScroll - (int) currentScrollOffset;
        scroller.startScroll((int) currentScrollOffset, 0, dx, 0, 220);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        boolean handled = gestureDetector.onTouchEvent(event);
        if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
            isDragging = false;
            if (scroller.isFinished()) {
                snapToNearest();
            }
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
        }
        return handled || super.onTouchEvent(event);
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            currentScrollOffset = scroller.getCurrX();
            clampScrollOffset();
            checkIndexChange(true);
            invalidate();
            if (scroller.isFinished() && !isDragging) {
                snapToNearest();
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (items.isEmpty()) return;

        int width = getWidth();
        int height = getHeight();
        float centerX = width / 2f;
        float centerY = height / 2f;

        float density = getResources().getDisplayMetrics().density;
        float topMinor = centerY - 8f * density;
        float bottomMinor = centerY + 8f * density;

        float topMajor = centerY - 14f * density;
        float bottomMajor = centerY + 14f * density;

        float topNeedle = centerY - 18f * density;
        float bottomNeedle = centerY + 18f * density;

        // Draw ticks
        for (int i = 0; i < items.size(); i++) {
            float tickX = centerX + (i * tickSpacingPx) - currentScrollOffset;
            if (tickX < -tickSpacingPx || tickX > width + tickSpacingPx) {
                continue; // offscreen
            }

            boolean isMajor = (i % 3 == 0) || (i == 0) || (i == items.size() - 1);
            if (isMajor) {
                canvas.drawLine(tickX, topMajor, tickX, bottomMajor, tickMajorPaint);
            } else {
                canvas.drawLine(tickX, topMinor, tickX, bottomMinor, tickMinorPaint);
            }
        }

        // Draw fixed center amber needle
        canvas.drawLine(centerX, topNeedle, centerX, bottomNeedle, centerNeedlePaint);
    }
}
