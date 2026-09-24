package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * AudioVuMeterView: Professional Studio Vertical Dual-Channel Decibel Peak Meter.
 * Placed vertically in the top-right corner of the viewfinder (in unused 16:9 letterbox space).
 * Layout (Top to Bottom):
 * -12dB (live readout)
 * [■] [■] (14 segments filling bottom-to-top)
 * [■] [■]
 * [□] [□]
 *  L   R  (channel labels)
 */
public class AudioVuMeterView extends View {

    private static final int NUM_SEGMENTS = 14;
    private static final float DECAY_RATE = 0.07f;

    // Paints
    private Paint bgPaint;
    private Paint borderPaint;
    private Paint labelPaint;
    private Paint dbTextPaint;
    private Paint segmentFillPaint;
    private Paint segmentEmptyPaint;
    private Paint peakPaint;

    // State
    private float targetLevelL = 0.0f; // 0.0 to 1.0
    private float targetLevelR = 0.0f;
    private float currentLevelL = 0.0f;
    private float currentLevelR = 0.0f;
    private float peakLevelL = 0.0f;
    private float peakLevelR = 0.0f;
    private long peakHoldTimeL = 0;
    private long peakHoldTimeR = 0;
    private float currentDb = -60f;
    private boolean isMuted = false;

    // Segment colors (0 = bottom/quiet, 13 = top/peak)
    private final int COLOR_NORMAL = Color.parseColor("#4ECDC4"); // Pro cinema cyan-teal
    private final int COLOR_WARN = Color.parseColor("#FFD166");   // Studio amber (-12dB to -3dB)
    private final int COLOR_CLIP = Color.parseColor("#FF4D4D");   // Peak crimson (0dB)
    private final int COLOR_EMPTY = Color.parseColor("#253242");  // Unfilled block outline

    private final RectF bgRect = new RectF();
    private final RectF segmentRect = new RectF();

    public AudioVuMeterView(Context context) {
        super(context);
        init();
    }

    public AudioVuMeterView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AudioVuMeterView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(Color.parseColor("#D90D1117")); // Studio frosted dark
        bgPaint.setStyle(Paint.Style.FILL);

        borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        borderPaint.setColor(Color.parseColor("#2B3A4A"));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dpToPx(1f));

        labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        labelPaint.setColor(Color.parseColor("#80B4D6")); // Signature blue-cyan label
        labelPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        labelPaint.setTextSize(spToPx(9.5f));
        labelPaint.setTextAlign(Paint.Align.CENTER);

        dbTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dbTextPaint.setColor(Color.parseColor("#E6EDF3"));
        dbTextPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        dbTextPaint.setTextSize(spToPx(9f));
        dbTextPaint.setTextAlign(Paint.Align.CENTER);

        segmentFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        segmentFillPaint.setStyle(Paint.Style.FILL);

        segmentEmptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        segmentEmptyPaint.setColor(COLOR_EMPTY);
        segmentEmptyPaint.setStyle(Paint.Style.STROKE);
        segmentEmptyPaint.setStrokeWidth(dpToPx(0.9f));

        peakPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        peakPaint.setColor(Color.WHITE);
        peakPaint.setStyle(Paint.Style.FILL);
    }

    /**
     * Updates stereo audio levels.
     * @param levelL Normalized level 0.0 to 1.0
     * @param levelR Normalized level 0.0 to 1.0
     * @param db Calculated decibels (typically -60dB to 0dB)
     */
    public void setLevels(float levelL, float levelR, float db) {
        if (isMuted) {
            this.targetLevelL = 0f;
            this.targetLevelR = 0f;
            this.currentDb = -60f;
        } else {
            this.targetLevelL = Math.max(0f, Math.min(1f, levelL));
            this.targetLevelR = Math.max(0f, Math.min(1f, levelR));
            this.currentDb = db;

            long now = System.currentTimeMillis();
            if (this.targetLevelL >= peakLevelL) {
                peakLevelL = this.targetLevelL;
                peakHoldTimeL = now;
            }
            if (this.targetLevelR >= peakLevelR) {
                peakLevelR = this.targetLevelR;
                peakHoldTimeR = now;
            }
        }
        postInvalidateOnAnimation();
    }

    public void setMuted(boolean muted) {
        this.isMuted = muted;
        if (muted) {
            targetLevelL = 0f;
            targetLevelR = 0f;
            currentLevelL = 0f;
            currentLevelR = 0f;
            peakLevelL = 0f;
            peakLevelR = 0f;
        }
        postInvalidateOnAnimation();
    }

    private boolean isHorizontal = false;

    public void setHorizontal(boolean horizontal) {
        if (this.isHorizontal != horizontal) {
            this.isHorizontal = horizontal;
            requestLayout();
            invalidate();
        }
    }

    public boolean isHorizontal() {
        return isHorizontal;
    }

    private float textRotation = 0f;

    public void setTextRotation(float rotation) {
        if (this.textRotation != rotation) {
            this.textRotation = rotation;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredWidth = isHorizontal ? (int) dpToPx(130f) : (int) dpToPx(38f);
        int desiredHeight = isHorizontal ? (int) dpToPx(32f) : (int) dpToPx(130f);
        setMeasuredDimension(
                resolveSize(desiredWidth, widthMeasureSpec),
                resolveSize(desiredHeight, heightMeasureSpec)
        );
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (isHorizontal) {
            drawHorizontalMeter(canvas, w, h);
            return;
        }

        // 1. Draw rounded background pill
        float cornerRadius = dpToPx(6f);
        bgRect.set(0, 0, w, h);
        canvas.drawRoundRect(bgRect, cornerRadius, cornerRadius, bgPaint);
        canvas.drawRoundRect(bgRect, cornerRadius, cornerRadius, borderPaint);

        // 2. Ballistics: fast attack, smooth decay
        if (targetLevelL > currentLevelL) {
            currentLevelL = targetLevelL;
        } else {
            currentLevelL = Math.max(0f, currentLevelL - DECAY_RATE);
        }

        if (targetLevelR > currentLevelR) {
            currentLevelR = targetLevelR;
        } else {
            currentLevelR = Math.max(0f, currentLevelR - DECAY_RATE);
        }

        long now = System.currentTimeMillis();
        if (now - peakHoldTimeL > 700) {
            peakLevelL = Math.max(0f, peakLevelL - 0.04f);
        }
        if (now - peakHoldTimeR > 700) {
            peakLevelR = Math.max(0f, peakLevelR - 0.04f);
        }

        float centerX = w / 2f;

        // 3. Top Section: dB Text Readout
        float dbTextY = dpToPx(13f);
        String dbStr;
        if (isMuted) {
            dbTextPaint.setColor(Color.parseColor("#FF6B6B"));
            dbStr = "MUTE";
        } else if (currentDb <= -55f) {
            dbTextPaint.setColor(Color.parseColor("#66FFFFFF"));
            dbStr = "-∞";
        } else {
            int dbInt = Math.round(currentDb);
            if (dbInt >= -3) {
                dbTextPaint.setColor(COLOR_CLIP);
            } else if (dbInt >= -12) {
                dbTextPaint.setColor(COLOR_WARN);
            } else {
                dbTextPaint.setColor(Color.parseColor("#E6EDF3"));
            }
            dbStr = (dbInt > 0 ? "+" : "") + dbInt;
        }
        canvas.save();
        canvas.rotate(textRotation, centerX, dbTextY - dpToPx(3f));
        canvas.drawText(dbStr, centerX, dbTextY, dbTextPaint);
        canvas.restore();

        // 4. Middle Section: Dual Vertical Bar Columns (L and R)
        float topY = dpToPx(18f);
        float bottomY = h - dpToPx(18f);
        float meterH = bottomY - topY;

        float segGap = dpToPx(1.6f);
        float totalGaps = (NUM_SEGMENTS - 1) * segGap;
        float segH = (meterH - totalGaps) / NUM_SEGMENTS;
        float segW = dpToPx(9.5f);

        float colL_X = centerX - dpToPx(3f) - segW;
        float colR_X = centerX + dpToPx(3f);

        // Draw Left Column (L)
        drawVerticalColumn(canvas, colL_X, segW, segH, segGap, bottomY, currentLevelL, peakLevelL);

        // Draw Right Column (R)
        drawVerticalColumn(canvas, colR_X, segW, segH, segGap, bottomY, currentLevelR, peakLevelR);

        // 5. Bottom Section: "L" and "R" Channel Labels
        float labelY = h - dpToPx(5f);
        canvas.save();
        canvas.rotate(textRotation, colL_X + (segW / 2f), labelY - dpToPx(3f));
        canvas.drawText("L", colL_X + (segW / 2f), labelY, labelPaint);
        canvas.restore();

        canvas.save();
        canvas.rotate(textRotation, colR_X + (segW / 2f), labelY - dpToPx(3f));
        canvas.drawText("R", colR_X + (segW / 2f), labelY, labelPaint);
        canvas.restore();

        // Animate decay smoothly if levels are dropping
        if (currentLevelL > 0.01f || currentLevelR > 0.01f || peakLevelL > 0.01f || peakLevelR > 0.01f) {
            postInvalidateOnAnimation();
        }
    }

    private void drawVerticalColumn(Canvas canvas, float leftX, float segW, float segH, float segGap,
                                    float bottomY, float level, float peak) {
        float activeSegments = level * NUM_SEGMENTS;
        float rightX = leftX + segW;

        // Draw 14 segments from bottom (i=0) to top (i=13)
        for (int i = 0; i < NUM_SEGMENTS; i++) {
            float segBottom = bottomY - (i * (segH + segGap));
            float segTop = segBottom - segH;
            segmentRect.set(leftX, segTop, rightX, segBottom);

            // Determine color: 0..8 = Normal, 9..11 = Amber, 12..13 = Red
            int color;
            if (i >= 12) {
                color = COLOR_CLIP;
            } else if (i >= 9) {
                color = COLOR_WARN;
            } else {
                color = COLOR_NORMAL;
            }

            if (i < (int) activeSegments) {
                // Filled block
                segmentFillPaint.setColor(color);
                canvas.drawRect(segmentRect, segmentFillPaint);
            } else if (i == (int) activeSegments && (activeSegments - (int) activeSegments) > 0.2f) {
                // Partial fill
                segmentFillPaint.setColor(color);
                float partialH = segH * (activeSegments - (int) activeSegments);
                canvas.drawRect(leftX, segBottom - partialH, rightX, segBottom, segmentFillPaint);
            } else {
                // Hollow outline
                canvas.drawRect(segmentRect, segmentEmptyPaint);
            }
        }

        // Peak Hold Tick Mark
        int peakSeg = Math.min(NUM_SEGMENTS - 1, (int) (peak * NUM_SEGMENTS));
        if (peakSeg > 0 && !isMuted) {
            float peakBottom = bottomY - (peakSeg * (segH + segGap));
            float peakTop = peakBottom - dpToPx(1.5f);
            canvas.drawRect(leftX, peakTop, rightX, peakBottom, peakPaint);
        }
    }

    private void drawHorizontalMeter(Canvas canvas, float w, float h) {
        float cornerRadius = dpToPx(6f);
        bgRect.set(0, 0, w, h);
        canvas.drawRoundRect(bgRect, cornerRadius, cornerRadius, bgPaint);
        canvas.drawRoundRect(bgRect, cornerRadius, cornerRadius, borderPaint);

        // Ballistics update
        if (targetLevelL > currentLevelL) currentLevelL = targetLevelL;
        else currentLevelL = Math.max(0f, currentLevelL - DECAY_RATE);

        if (targetLevelR > currentLevelR) currentLevelR = targetLevelR;
        else currentLevelR = Math.max(0f, currentLevelR - DECAY_RATE);

        long now = System.currentTimeMillis();
        if (now - peakHoldTimeL > 700) peakLevelL = Math.max(0f, peakLevelL - 0.04f);
        if (now - peakHoldTimeR > 700) peakLevelR = Math.max(0f, peakLevelR - 0.04f);

        // 1. Channel Labels on the left
        float labelX = dpToPx(9.5f);
        float labelY_L = dpToPx(12f);
        float labelY_R = dpToPx(24f);
        canvas.drawText("L", labelX, labelY_L, labelPaint);
        canvas.drawText("R", labelX, labelY_R, labelPaint);

        // 2. dB Text Readout on the right
        float dbTextX = w - dpToPx(15f);
        float dbTextY = h / 2f + dpToPx(3.5f);
        String dbStr;
        if (isMuted) {
            dbTextPaint.setColor(Color.parseColor("#FF6B6B"));
            dbStr = "MUTE";
        } else if (currentDb <= -55f) {
            dbTextPaint.setColor(Color.parseColor("#66FFFFFF"));
            dbStr = "-∞";
        } else {
            int dbInt = Math.round(currentDb);
            if (dbInt >= -3) {
                dbTextPaint.setColor(COLOR_CLIP);
            } else if (dbInt >= -12) {
                dbTextPaint.setColor(COLOR_WARN);
            } else {
                dbTextPaint.setColor(Color.parseColor("#E6EDF3"));
            }
            dbStr = (dbInt > 0 ? "+" : "") + dbInt;
        }
        canvas.drawText(dbStr, dbTextX, dbTextY, dbTextPaint);

        // 3. Middle Section: Dual Horizontal Bar Rows (L on top, R on bottom)
        float startX = dpToPx(18f);
        float endX = w - dpToPx(32f);
        float meterW = endX - startX;

        float segGap = dpToPx(1.6f);
        float totalGaps = (NUM_SEGMENTS - 1) * segGap;
        float segW = (meterW - totalGaps) / NUM_SEGMENTS;
        float segH = dpToPx(6.5f);

        float rowL_Y = dpToPx(6f);
        float rowR_Y = dpToPx(17.5f);

        drawHorizontalRow(canvas, startX, segW, segH, segGap, rowL_Y, currentLevelL, peakLevelL);
        drawHorizontalRow(canvas, startX, segW, segH, segGap, rowR_Y, currentLevelR, peakLevelR);

        if (currentLevelL > 0.01f || currentLevelR > 0.01f || peakLevelL > 0.01f || peakLevelR > 0.01f) {
            postInvalidateOnAnimation();
        }
    }

    private void drawHorizontalRow(Canvas canvas, float startX, float segW, float segH, float segGap,
                                   float topY, float level, float peak) {
        float activeSegments = level * NUM_SEGMENTS;
        float bottomY = topY + segH;

        for (int i = 0; i < NUM_SEGMENTS; i++) {
            float segLeft = startX + (i * (segW + segGap));
            float segRight = segLeft + segW;
            segmentRect.set(segLeft, topY, segRight, bottomY);

            int color;
            if (i >= 12) {
                color = COLOR_CLIP;
            } else if (i >= 9) {
                color = COLOR_WARN;
            } else {
                color = COLOR_NORMAL;
            }

            if (i < (int) activeSegments) {
                segmentFillPaint.setColor(color);
                canvas.drawRect(segmentRect, segmentFillPaint);
            } else if (i == (int) activeSegments && (activeSegments - (int) activeSegments) > 0.2f) {
                segmentFillPaint.setColor(color);
                float partialW = segW * (activeSegments - (int) activeSegments);
                canvas.drawRect(segLeft, topY, segLeft + partialW, bottomY, segmentFillPaint);
            } else {
                canvas.drawRect(segmentRect, segmentEmptyPaint);
            }
        }

        // Peak Hold Tick Mark
        int peakSeg = Math.min(NUM_SEGMENTS - 1, (int) (peak * NUM_SEGMENTS));
        if (peakSeg > 0 && !isMuted) {
            float peakLeft = startX + (peakSeg * (segW + segGap)) + segW - dpToPx(1.5f);
            float peakRight = peakLeft + dpToPx(1.5f);
            canvas.drawRect(peakLeft, topY, peakRight, bottomY, peakPaint);
        }
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    private float spToPx(float sp) {
        return sp * getResources().getDisplayMetrics().scaledDensity;
    }
}
