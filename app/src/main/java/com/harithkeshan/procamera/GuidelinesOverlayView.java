package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public class GuidelinesOverlayView extends View {

    public enum GridType {
        NONE,
        RULE_OF_THIRDS,
        DIAGONAL_PHI,
        GOLDEN_TRIANGLE,
        PHI_GRID,
        FIBONACCI_SPIRAL
    }

    public enum FrameLineRatio {
        NONE,
        RATIO_16_9,
        RATIO_239_1,
        RATIO_9_16,
        RATIO_1_1,
        RATIO_3_2,
        RATIO_4_3
    }

    private GridType currentGrid = GridType.NONE;
    private FrameLineRatio frameLineRatio = FrameLineRatio.NONE;
    private boolean showStraighten = false;
    private boolean showCenterMark = false;
    private float tiltAngle = 0f;
    private float uiRotation = 0f;

    private int frameLineColor = Color.parseColor("#00FF66"); // Neon Green
    private float outerDimOpacity = 0.25f; // 25% look-around shade

    private Paint gridPaint;
    private Paint yellowPaint;
    private Paint centerPaint;
    private Paint horizonPaint;
    private Paint frameLinePaint;
    private Paint frameLineBracketPaint;
    private Paint outerDimPaint;
    private RectF frameRect = new RectF();

    public GuidelinesOverlayView(Context context) {
        super(context);
        init();
    }

    public GuidelinesOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        gridPaint = new Paint();
        gridPaint.setColor(Color.argb(180, 255, 255, 255));
        gridPaint.setStrokeWidth(2.0f);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setAntiAlias(true);

        yellowPaint = new Paint();
        yellowPaint.setColor(Color.parseColor("#FF9800"));
        yellowPaint.setStrokeWidth(3.0f);
        yellowPaint.setStyle(Paint.Style.STROKE);
        yellowPaint.setAntiAlias(true);

        centerPaint = new Paint();
        centerPaint.setColor(Color.argb(220, 255, 255, 255));
        centerPaint.setStrokeWidth(2.5f);
        centerPaint.setStyle(Paint.Style.STROKE);
        centerPaint.setAntiAlias(true);

        horizonPaint = new Paint();
        horizonPaint.setColor(Color.argb(160, 255, 255, 255));
        horizonPaint.setStrokeWidth(2.0f);
        horizonPaint.setStyle(Paint.Style.STROKE);
        horizonPaint.setPathEffect(new DashPathEffect(new float[]{10, 10}, 0));
        horizonPaint.setAntiAlias(true);

        frameLinePaint = new Paint();
        frameLinePaint.setColor(frameLineColor);
        frameLinePaint.setStrokeWidth(2.5f);
        frameLinePaint.setStyle(Paint.Style.STROKE);
        frameLinePaint.setAntiAlias(true);

        frameLineBracketPaint = new Paint();
        frameLineBracketPaint.setColor(frameLineColor);
        frameLineBracketPaint.setStrokeWidth(4.5f);
        frameLineBracketPaint.setStyle(Paint.Style.STROKE);
        frameLineBracketPaint.setStrokeCap(Paint.Cap.SQUARE);
        frameLineBracketPaint.setAntiAlias(true);

        outerDimPaint = new Paint();
        outerDimPaint.setColor(Color.argb((int)(outerDimOpacity * 255), 0, 0, 0));
        outerDimPaint.setStyle(Paint.Style.FILL);
    }

    public void setGridType(GridType type) {
        this.currentGrid = type;
        invalidate();
    }

    public void setFrameLineRatio(FrameLineRatio ratio) {
        this.frameLineRatio = ratio;
        invalidate();
    }

    public FrameLineRatio getFrameLineRatio() {
        return this.frameLineRatio;
    }

    public void setFrameLineColor(int color) {
        this.frameLineColor = color;
        frameLinePaint.setColor(color);
        frameLineBracketPaint.setColor(color);
        invalidate();
    }

    public void setOuterDimOpacity(float opacity) {
        this.outerDimOpacity = Math.max(0f, Math.min(1f, opacity));
        outerDimPaint.setColor(Color.argb((int)(this.outerDimOpacity * 255), 0, 0, 0));
        invalidate();
    }

    public void setShowStraighten(boolean show) {
        this.showStraighten = show;
        invalidate();
    }

    public void setShowCenterMark(boolean show) {
        this.showCenterMark = show;
        invalidate();
    }

    public void setTiltAngle(float angle) {
        this.tiltAngle = angle;
        if (showStraighten) invalidate();
    }

    public void setUiRotation(float rotation) {
        this.uiRotation = rotation;
        if (showStraighten || showCenterMark) invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        // 1. Calculate Active Composition Frame Rectangle
        RectF activeRect = new RectF();
        if (frameLineRatio != FrameLineRatio.NONE) {
            calculateFrameRect(w, h, activeRect);
            drawCinemaFrameLines(canvas, w, h, activeRect);
        } else {
            activeRect.set(0, 0, w, h);
        }

        // 2. Draw Grids adapted strictly inside the active composition frame
        switch (currentGrid) {
            case RULE_OF_THIRDS:
                drawRuleOfThirds(canvas, activeRect);
                break;
            case DIAGONAL_PHI:
                drawDiagonalPhi(canvas, activeRect);
                break;
            case GOLDEN_TRIANGLE:
                drawGoldenTriangle(canvas, activeRect);
                break;
            case PHI_GRID:
                drawPhiGrid(canvas, activeRect);
                break;
            case FIBONACCI_SPIRAL:
                drawFibonacciSpiral(canvas, activeRect);
                break;
            default:
                break;
        }

        if (showStraighten) drawStraighten(canvas, activeRect);
        if (showCenterMark) drawCenterMark(canvas, activeRect);
    }

    private void calculateFrameRect(int w, int h, RectF outRect) {
        boolean isPortrait = h > w;
        float targetRatio = isPortrait ? (9f / 16f) : (16f / 9f);
        if (frameLineRatio == FrameLineRatio.RATIO_239_1) {
            targetRatio = isPortrait ? (1f / 2.39f) : 2.39f;
        } else if (frameLineRatio == FrameLineRatio.RATIO_1_1) {
            targetRatio = 1.0f;
        } else if (frameLineRatio == FrameLineRatio.RATIO_3_2) {
            targetRatio = isPortrait ? (2f / 3f) : (3f / 2f);
        } else if (frameLineRatio == FrameLineRatio.RATIO_9_16 || frameLineRatio == FrameLineRatio.RATIO_16_9) {
            targetRatio = isPortrait ? (9f / 16f) : (16f / 9f);
        } else if (frameLineRatio == FrameLineRatio.RATIO_4_3) {
            targetRatio = isPortrait ? (3f / 4f) : (4f / 3f);
        }

        float boxW, boxH;
        float currentRatio = (float) w / (float) h;

        if (currentRatio < targetRatio) {
            // Screen is taller than target -> fit width, letterbox top/bottom
            boxW = w;
            boxH = w / targetRatio;
        } else {
            // Screen is wider than target -> fit height, pillarbox sides
            boxH = h;
            boxW = h * targetRatio;
        }

        float left = (w - boxW) / 2f;
        float top = (h - boxH) / 2f;
        float right = left + boxW;
        float bottom = top + boxH;
        outRect.set(left, top, right, bottom);
        frameRect.set(outRect);
    }

    private void drawCinemaFrameLines(Canvas canvas, int w, int h, RectF rect) {
        float left = rect.left;
        float top = rect.top;
        float right = rect.right;
        float bottom = rect.bottom;
        float boxW = rect.width();
        float boxH = rect.height();

        // A. Draw Outer Look-Around Shade
        if (outerDimOpacity > 0.01f) {
            if (top > 0) canvas.drawRect(0, 0, w, top, outerDimPaint);
            if (bottom < h) canvas.drawRect(0, bottom, w, h, outerDimPaint);
            if (left > 0) canvas.drawRect(0, top, left, bottom, outerDimPaint);
            if (right < w) canvas.drawRect(right, top, w, bottom, outerDimPaint);
        }

        // B. Draw Frame Line Outline
        canvas.drawRect(rect, frameLinePaint);

        // C. Draw Corner Brackets
        float bracketLen = Math.min(boxW, boxH) * 0.12f;
        // Top-Left
        canvas.drawLine(left, top, left + bracketLen, top, frameLineBracketPaint);
        canvas.drawLine(left, top, left, top + bracketLen, frameLineBracketPaint);
        // Top-Right
        canvas.drawLine(right, top, right - bracketLen, top, frameLineBracketPaint);
        canvas.drawLine(right, top, right, top + bracketLen, frameLineBracketPaint);
        // Bottom-Left
        canvas.drawLine(left, bottom, left + bracketLen, bottom, frameLineBracketPaint);
        canvas.drawLine(left, bottom, left, bottom - bracketLen, frameLineBracketPaint);
        // Bottom-Right
        canvas.drawLine(right, bottom, right - bracketLen, bottom, frameLineBracketPaint);
        canvas.drawLine(right, bottom, right, bottom - bracketLen, frameLineBracketPaint);
    }

    private void drawRuleOfThirds(Canvas canvas, RectF r) {
        float rw = r.width();
        float rh = r.height();

        float x1 = r.left + rw / 3f;
        float x2 = r.left + 2f * rw / 3f;
        float y1 = r.top + rh / 3f;
        float y2 = r.top + 2f * rh / 3f;

        // Vertical guide lines
        canvas.drawLine(x1, r.top, x1, r.bottom, gridPaint);
        canvas.drawLine(x2, r.top, x2, r.bottom, gridPaint);

        // Horizontal guide lines
        canvas.drawLine(r.left, y1, r.right, y1, gridPaint);
        canvas.drawLine(r.left, y2, r.right, y2, gridPaint);
        
        // 4 Intersection Power Dots
        Paint dotPaint = new Paint(gridPaint);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(Color.argb(220, 255, 255, 255));
        float[] xs = {x1, x2};
        float[] ys = {y1, y2};
        for (float x : xs) {
            for (float y : ys) {
                canvas.drawCircle(x, y, 6f, dotPaint);
            }
        }
    }

    private void drawDiagonalPhi(Canvas canvas, RectF r) {
        float rw = r.width();
        float rh = r.height();
        float phi = 1.618f;

        canvas.drawLine(r.left, r.top, r.right, r.bottom, gridPaint);
        canvas.drawLine(r.right, r.top, r.left, r.bottom, gridPaint);
        float offset = rw / phi;
        canvas.drawLine(r.left, r.bottom, r.left + offset, r.top, gridPaint);
        canvas.drawLine(r.right, r.bottom, r.right - offset, r.top, gridPaint);
        canvas.drawLine(r.left, r.top, r.left + offset, r.bottom, gridPaint);
        canvas.drawLine(r.right, r.top, r.right - offset, r.bottom, gridPaint);
    }

    private void drawGoldenTriangle(Canvas canvas, RectF r) {
        float wf = r.width();
        float hf = r.height();
        float d2 = wf * wf + hf * hf;

        canvas.drawLine(r.left, r.bottom, r.right, r.top, gridPaint);

        float p1x = r.left + (wf * hf * hf / d2);
        float p1y = r.top + (hf - (hf * hf * hf / d2));
        canvas.drawLine(r.left, r.top, p1x, p1y, gridPaint);

        float p2x = r.right - (wf * hf * hf / d2);
        float p2y = r.bottom - (hf - (hf * hf * hf / d2));
        canvas.drawLine(r.right, r.bottom, p2x, p2y, gridPaint);
    }

    private void drawPhiGrid(Canvas canvas, RectF r) {
        float rw = r.width();
        float rh = r.height();
        float phi = 1.618f;

        float x1 = r.left + rw / (1 + phi);
        float x2 = r.right - rw / (1 + phi);
        float y1 = r.top + rh / (1 + phi);
        float y2 = r.bottom - rh / (1 + phi);

        canvas.drawLine(x1, r.top, x1, r.bottom, gridPaint);
        canvas.drawLine(x2, r.top, x2, r.bottom, gridPaint);
        canvas.drawLine(r.left, y1, r.right, y1, gridPaint);
        canvas.drawLine(r.left, y2, r.right, y2, gridPaint);
    }

    private void drawFibonacciSpiral(Canvas canvas, RectF r) {
        float curX = r.left, curY = r.top, curW = r.width(), curH = r.height();
        boolean isPortrait = curH > curW;
        Path spiralPath = new Path();

        if (isPortrait) {
            // Portrait: start top-right, spiral clockwise inward.
            // Verified pivot cycle (6-step): TL→BL→BR→BR'→BR→TR
            // At every step: oval = (pX-S, pY-S, pX+S, pY+S), sweep = +90°
            spiralPath.moveTo(curX + curW, curY);
            for (int i = 0; i < 12 && curW >= 2f && curH >= 2f; i++) {
                float pX, pY, S;
                int startAngle;
                switch (i % 6) {
                    case 0: // pivot=TL, S=curW, cut top
                        S = curW; pX = curX; pY = curY; startAngle = 0;
                        canvas.drawLine(curX, curY + S, curX + curW, curY + S, gridPaint);
                        curY += S; curH -= S; break;
                    case 1: // pivot=BL, S=curH, cut left
                        S = curH; pX = curX; pY = curY + curH; startAngle = 270;
                        canvas.drawLine(curX + S, curY, curX + S, curY + curH, gridPaint);
                        curX += S; curW -= S; break;
                    case 2: // pivot=BR, S=curW, cut bottom
                        S = curW; pX = curX + curW; pY = curY + curH; startAngle = 180;
                        canvas.drawLine(curX, curY + curH - S, curX + curW, curY + curH - S, gridPaint);
                        curH -= S; break;
                    case 3: // pivot=BR-shifted, S=curW, cut bottom
                        S = curW; pX = curX + curW; pY = curY + curH - S; startAngle = 90;
                        canvas.drawLine(curX, curY + curH - S, curX + S, curY + curH - S, gridPaint);
                        curH -= S; break;
                    case 4: // pivot=BR, S=curW, cut bottom
                        S = curW; pX = curX + curW; pY = curY + curH; startAngle = 180;
                        canvas.drawLine(curX, curY + curH - S, curX + curW, curY + curH - S, gridPaint);
                        curH -= S; break;
                    default: // pivot=TR, S=curH, cut right
                        S = curH; pX = curX + curW; pY = curY; startAngle = 90;
                        canvas.drawLine(curX + curW - S, curY, curX + curW - S, curY + curH, gridPaint);
                        curW -= S; break;
                }
                spiralPath.arcTo(new RectF(pX - S, pY - S, pX + S, pY + S), startAngle, 90, false);
            }
        } else {
            // Landscape: start top-left, spiral clockwise inward.
            // Verified pivot cycle (6-step): BL→BR→TR→TR'→TR→TL
            spiralPath.moveTo(curX, curY);
            for (int i = 0; i < 12 && curW >= 2f && curH >= 2f; i++) {
                float pX, pY, S;
                int startAngle;
                switch (i % 6) {
                    case 0: // pivot=BL, S=curH, cut left
                        S = curH; pX = curX; pY = curY + curH; startAngle = 270;
                        canvas.drawLine(curX + S, curY, curX + S, curY + curH, gridPaint);
                        curX += S; curW -= S; break;
                    case 1: // pivot=BR, S=curW, cut bottom
                        S = curW; pX = curX + curW; pY = curY + curH; startAngle = 180;
                        canvas.drawLine(curX, curY + curH - S, curX + curW, curY + curH - S, gridPaint);
                        curH -= S; break;
                    case 2: // pivot=TR, S=curH, cut right
                        S = curH; pX = curX + curW; pY = curY; startAngle = 90;
                        canvas.drawLine(curX + curW - S, curY, curX + curW - S, curY + curH, gridPaint);
                        curW -= S; break;
                    case 3: // pivot=TR-shifted, S=curH, cut right
                        S = curH; pX = curX + curW - S; pY = curY; startAngle = 0;
                        canvas.drawLine(curX + curW - S, curY, curX + curW - S, curY + S, gridPaint);
                        curW -= S; break;
                    case 4: // pivot=TR, S=curH, cut right
                        S = curH; pX = curX + curW; pY = curY; startAngle = 90;
                        canvas.drawLine(curX + curW - S, curY, curX + curW - S, curY + curH, gridPaint);
                        curW -= S; break;
                    default: // pivot=TL, S=curW, cut top
                        S = curW; pX = curX; pY = curY; startAngle = 0;
                        canvas.drawLine(curX, curY + S, curX + curW, curY + S, gridPaint);
                        curY += S; curH -= S; break;
                }
                spiralPath.arcTo(new RectF(pX - S, pY - S, pX + S, pY + S), startAngle, 90, false);
            }
        }

        canvas.drawRect(r, gridPaint);
        canvas.drawPath(spiralPath, yellowPaint);
    }


    private void drawStraighten(Canvas canvas, RectF r) {
        float cx = r.centerX();
        float cy = r.centerY();
        float lineWidth = r.width() * 0.35f;

        boolean isLevel = Math.abs(tiltAngle) < 1.0f;
        Paint paint = isLevel ? yellowPaint : gridPaint;

        canvas.save();
        canvas.rotate(uiRotation, cx, cy);
        canvas.drawLine(cx - lineWidth, cy, cx + lineWidth, cy, horizonPaint);
        
        canvas.rotate(-tiltAngle, cx, cy);
        canvas.drawLine(cx - lineWidth, cy, cx + lineWidth, cy, paint);
        canvas.drawLine(cx, cy - 15f, cx, cy + 15f, paint);
        canvas.drawLine(cx - lineWidth, cy - 10f, cx - lineWidth, cy + 10f, paint);
        canvas.drawLine(cx + lineWidth, cy - 10f, cx + lineWidth, cy + 10f, paint);
        canvas.restore();
    }

    private void drawCenterMark(Canvas canvas, RectF r) {
        float cx = r.centerX();
        float cy = r.centerY();
        float size = 30f;
        canvas.drawLine(cx - size, cy, cx + size, cy, centerPaint);
        canvas.drawLine(cx, cy - size, cx, cy + size, centerPaint);
        
        float bSize = 60f;
        float bLen = 15f;
        canvas.drawLine(cx - bSize, cy - bSize, cx - bSize + bLen, cy - bSize, centerPaint);
        canvas.drawLine(cx - bSize, cy - bSize, cx - bSize, cy - bSize + bLen, centerPaint);
        canvas.drawLine(cx + bSize, cy - bSize, cx + bSize - bLen, cy - bSize, centerPaint);
        canvas.drawLine(cx + bSize, cy - bSize, cx + bSize, cy - bSize + bLen, centerPaint);
        canvas.drawLine(cx - bSize, cy + bSize, cx - bSize + bLen, cy + bSize, centerPaint);
        canvas.drawLine(cx - bSize, cy + bSize, cx - bSize, cy + bSize - bLen, centerPaint);
        canvas.drawLine(cx + bSize, cy + bSize, cx + bSize - bLen, cy + bSize, centerPaint);
        canvas.drawLine(cx + bSize, cy + bSize, cx + bSize, cy + bSize - bLen, centerPaint);
    }
}
