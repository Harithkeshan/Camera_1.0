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
        RATIO_4_3
    }

    private GridType currentGrid = GridType.NONE;
    private FrameLineRatio frameLineRatio = FrameLineRatio.NONE;
    private boolean showStraighten = false;
    private boolean showCenterMark = false;
    private float tiltAngle = 0f;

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

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();

        // 1. Draw Cinema Frame Lines & Look-Around Area
        if (frameLineRatio != FrameLineRatio.NONE && frameLineRatio != FrameLineRatio.RATIO_4_3) {
            drawCinemaFrameLines(canvas, w, h);
        }

        // 2. Draw Grids inside the active frame
        switch (currentGrid) {
            case RULE_OF_THIRDS:
                drawRuleOfThirds(canvas, w, h);
                break;
            case DIAGONAL_PHI:
                drawDiagonalPhi(canvas, w, h);
                break;
            case GOLDEN_TRIANGLE:
                drawGoldenTriangle(canvas, w, h);
                break;
            case PHI_GRID:
                drawPhiGrid(canvas, w, h);
                break;
            case FIBONACCI_SPIRAL:
                drawFibonacciSpiral(canvas, w, h);
                break;
        }

        if (showStraighten) drawStraighten(canvas, w, h);
        if (showCenterMark) drawCenterMark(canvas, w, h);
    }

    private void drawCinemaFrameLines(Canvas canvas, int w, int h) {
        boolean isPortrait = h > w;
        float targetRatio = isPortrait ? (9f / 16f) : (16f / 9f);
        if (frameLineRatio == FrameLineRatio.RATIO_239_1) {
            targetRatio = isPortrait ? (1f / 2.39f) : 2.39f;
        } else if (frameLineRatio == FrameLineRatio.RATIO_1_1) {
            targetRatio = 1.0f;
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
        frameRect.set(left, top, right, bottom);

        // A. Draw Outer Look-Around Shade
        if (outerDimOpacity > 0.01f) {
            // Top shade
            if (top > 0) canvas.drawRect(0, 0, w, top, outerDimPaint);
            // Bottom shade
            if (bottom < h) canvas.drawRect(0, bottom, w, h, outerDimPaint);
            // Left shade
            if (left > 0) canvas.drawRect(0, top, left, bottom, outerDimPaint);
            // Right shade
            if (right < w) canvas.drawRect(right, top, w, bottom, outerDimPaint);
        }

        // B. Draw Thin Frame Line Outline
        canvas.drawRect(frameRect, frameLinePaint);

        // C. Draw Bold Corner Brackets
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

    private void drawRuleOfThirds(Canvas canvas, int w, int h) {
        canvas.drawLine(w / 3f, 0, w / 3f, h, gridPaint);
        canvas.drawLine(2 * w / 3f, 0, 2 * w / 3f, h, gridPaint);
        canvas.drawLine(0, h / 3f, w, h / 3f, gridPaint);
        canvas.drawLine(0, 2 * h / 3f, w, 2 * h / 3f, gridPaint);
        
        Paint dotPaint = new Paint(gridPaint);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(Color.argb(220, 255, 255, 255));
        float[] xs = {w / 3f, 2 * w / 3f};
        float[] ys = {h / 3f, 2 * h / 3f};
        for (float x : xs)
            for (float y : ys)
                canvas.drawCircle(x, y, 6f, dotPaint);
    }

    private void drawDiagonalPhi(Canvas canvas, int w, int h) {
        float phi = 1.618f;
        canvas.drawLine(0, 0, w, h, gridPaint);
        canvas.drawLine(w, 0, 0, h, gridPaint);
        float offset = w / phi;
        canvas.drawLine(0, h, offset, 0, gridPaint);
        canvas.drawLine(w, h, w - offset, 0, gridPaint);
        canvas.drawLine(0, 0, offset, h, gridPaint);
        canvas.drawLine(w, 0, w - offset, h, gridPaint);
    }

    private void drawGoldenTriangle(Canvas canvas, int w, int h) {
        float wf = (float) w;
        float hf = (float) h;
        float d2 = wf * wf + hf * hf;

        canvas.drawLine(0, hf, wf, 0, gridPaint);

        float p1x = wf * hf * hf / d2;
        float p1y = hf - (hf * hf * hf / d2);
        canvas.drawLine(0, 0, p1x, p1y, gridPaint);

        float p2x = wf - p1x;
        float p2y = hf - p1y;
        canvas.drawLine(wf, hf, p2x, p2y, gridPaint);
    }

    private void drawPhiGrid(Canvas canvas, int w, int h) {
        float phi = 1.618f;
        float x1 = w / (1 + phi);
        float x2 = w - x1;
        float y1 = h / (1 + phi);
        float y2 = h - y1;

        canvas.drawLine(x1, 0, x1, h, gridPaint);
        canvas.drawLine(x2, 0, x2, h, gridPaint);
        canvas.drawLine(0, y1, w, y1, gridPaint);
        canvas.drawLine(0, y2, w, y2, gridPaint);
    }

    private void drawFibonacciSpiral(Canvas canvas, int w, int h) {
        float curX = 0, curY = 0, curW = w, curH = h;
        RectF arcRect = new RectF();
        Paint spiralPaint = new Paint(yellowPaint);

        for (int i = 0; i < 6; i++) {
            float squareSize;
            switch (i % 4) {
                case 0:
                    squareSize = curH;
                    arcRect.set(curX, curY, curX + 2 * squareSize, curY + 2 * squareSize);
                    canvas.drawArc(arcRect, 180, 90, false, spiralPaint);
                    canvas.drawRect(curX, curY, curX + squareSize, curY + squareSize, gridPaint);
                    curX += squareSize;
                    curW -= squareSize;
                    break;
                case 1:
                    squareSize = curW;
                    arcRect.set(curX + curW - 2 * squareSize, curY, curX + curW, curY + 2 * squareSize);
                    canvas.drawArc(arcRect, 270, 90, false, spiralPaint);
                    canvas.drawRect(curX, curY, curX + curW, curY + squareSize, gridPaint);
                    curY += squareSize;
                    curH -= squareSize;
                    break;
                case 2:
                    squareSize = curH;
                    arcRect.set(curX + curW - 2 * squareSize, curY + curH - 2 * squareSize, curX + curW, curY + curH);
                    canvas.drawArc(arcRect, 0, 90, false, spiralPaint);
                    canvas.drawRect(curX + curW - squareSize, curY, curX + curW, curY + curH, gridPaint);
                    curW -= squareSize;
                    break;
                case 3:
                    squareSize = curW;
                    arcRect.set(curX, curY + curH - 2 * squareSize, curX + 2 * squareSize, curY + curH);
                    canvas.drawArc(arcRect, 90, 90, false, spiralPaint);
                    canvas.drawRect(curX, curY + curH - squareSize, curX + squareSize, curY + curH, gridPaint);
                    curH -= squareSize;
                    break;
            }
            if (curW < 1f || curH < 1f) break;
        }
    }

    private void drawStraighten(Canvas canvas, int w, int h) {
        float cx = w / 2f;
        float cy = h / 2f;
        float lineWidth = w * 0.35f;

        boolean isLevel = Math.abs(tiltAngle) < 1.0f;
        Paint paint = isLevel ? yellowPaint : gridPaint;

        canvas.drawLine(cx - lineWidth, cy, cx + lineWidth, cy, horizonPaint);
        
        canvas.save();
        canvas.rotate(-tiltAngle, cx, cy);
        canvas.drawLine(cx - lineWidth, cy, cx + lineWidth, cy, paint);
        canvas.drawLine(cx, cy - 15f, cx, cy + 15f, paint);
        canvas.drawLine(cx - lineWidth, cy - 10f, cx - lineWidth, cy + 10f, paint);
        canvas.drawLine(cx + lineWidth, cy - 10f, cx + lineWidth, cy + 10f, paint);
        canvas.restore();
    }

    private void drawCenterMark(Canvas canvas, int w, int h) {
        float cx = w / 2f;
        float cy = h / 2f;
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
