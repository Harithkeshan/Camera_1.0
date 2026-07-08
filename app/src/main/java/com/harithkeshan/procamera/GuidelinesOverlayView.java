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

    private GridType currentGrid = GridType.NONE;
    private boolean showStraighten = false;
    private boolean showCenterMark = false;
    private float tiltAngle = 0f;

    private Paint gridPaint;
    private Paint yellowPaint;
    private Paint centerPaint;
    private Paint horizonPaint;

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
        yellowPaint.setColor(Color.YELLOW);
        yellowPaint.setStrokeWidth(3.0f);
        yellowPaint.setStyle(Paint.Style.STROKE);
        yellowPaint.setAntiAlias(true);

        centerPaint = new Paint();
        centerPaint.setColor(Color.argb(200, 255, 255, 255));
        centerPaint.setStrokeWidth(2.5f);
        centerPaint.setStyle(Paint.Style.STROKE);
        centerPaint.setAntiAlias(true);

        horizonPaint = new Paint();
        horizonPaint.setColor(Color.argb(150, 255, 255, 255));
        horizonPaint.setStrokeWidth(2.0f);
        horizonPaint.setStyle(Paint.Style.STROKE);
        horizonPaint.setPathEffect(new DashPathEffect(new float[]{10, 10}, 0));
        horizonPaint.setAntiAlias(true);
    }

    public void setGridType(GridType type) {
        this.currentGrid = type;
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

        // Diagonal from top-left (0, 0) to bottom-right (w, h)
        canvas.drawLine(0, 0, wf, hf, gridPaint);

        // Perpendicular from top-right (w, 0) to the diagonal
        // Intersection point: (w^3 / d2, w^2*h / d2)
        float x1 = wf * wf * wf / d2;
        float y1 = wf * wf * hf / d2;
        canvas.drawLine(wf, 0, x1, y1, gridPaint);

        // Perpendicular from bottom-left (0, h) to the diagonal
        // Intersection point: (w*h^2 / d2, h^3 / d2)
        float x2 = wf * hf * hf / d2;
        float y2 = hf * hf * hf / d2;
        canvas.drawLine(0, hf, x2, y2, gridPaint);
    }

    private void drawPhiGrid(Canvas canvas, int w, int h) {
        float phi = 1.618f;
        float total = 1 + phi;
        float unit = w / total;
        canvas.drawLine(unit, 0, unit, h, gridPaint);
        canvas.drawLine(w - unit, 0, w - unit, h, gridPaint);
        float hUnit = h / total;
        canvas.drawLine(0, hUnit, w, hUnit, gridPaint);
        canvas.drawLine(0, h - hUnit, w, h - hUnit, gridPaint);
        Paint innerPaint = new Paint(gridPaint);
        innerPaint.setColor(Color.argb(100, 255, 255, 255));
        canvas.drawRect(unit, hUnit, w - unit, h - hUnit, innerPaint);
    }

    private void drawFibonacciSpiral(Canvas canvas, int w, int h) {
        float wf = (float) w;
        float hf = (float) h;
        float phi = 1.6180339f;

        // Fit a golden rectangle into the available space, respecting orientation
        float rw, rh;
        boolean isPortrait = hf > wf;

        if (isPortrait) {
            // Fit portrait golden rectangle: height/width = phi
            if (hf / wf > phi) {
                rw = wf;
                rh = wf * phi;
            } else {
                rh = hf;
                rw = hf / phi;
            }
        } else {
            // Fit landscape golden rectangle: width/height = phi
            if (wf / hf > phi) {
                rh = hf;
                rw = hf * phi;
            } else {
                rw = wf;
                rh = wf / phi;
            }
        }

        float rx = (wf - rw) / 2f;
        float ry = (hf - rh) / 2f;

        Paint spiralPaint = new Paint(gridPaint);
        spiralPaint.setColor(Color.argb(200, 255, 215, 0));
        spiralPaint.setStrokeWidth(3.0f);

        RectF arcRect = new RectF();
        float curX = rx, curY = ry, curW = rw, curH = rh;

        // Shift the starting point for portrait to rotate the spiral 90 deg CW
        int startStep = isPortrait ? 1 : 0;

        for (int i = 0; i < 10; i++) {
            int step = (i + startStep) % 4;
            float squareSize;
            switch (step) {
                case 0: // Square on left
                    squareSize = curH;
                    arcRect.set(curX, curY, curX + 2 * squareSize, curY + 2 * squareSize);
                    canvas.drawArc(arcRect, 180, 90, false, spiralPaint);
                    canvas.drawRect(curX, curY, curX + squareSize, curY + squareSize, gridPaint);
                    curX += squareSize;
                    curW -= squareSize;
                    break;
                case 1: // Square on top
                    squareSize = curW;
                    arcRect.set(curX - squareSize, curY, curX + squareSize, curY + 2 * squareSize);
                    canvas.drawArc(arcRect, 270, 90, false, spiralPaint);
                    canvas.drawRect(curX, curY, curX + squareSize, curY + squareSize, gridPaint);
                    curY += squareSize;
                    curH -= squareSize;
                    break;
                case 2: // Square on right
                    squareSize = curH;
                    arcRect.set(curX + curW - 2 * squareSize, curY - squareSize, curX + curW, curY + squareSize);
                    canvas.drawArc(arcRect, 0, 90, false, spiralPaint);
                    canvas.drawRect(curX + curW - squareSize, curY, curX + curW, curY + squareSize, gridPaint);
                    curW -= squareSize;
                    break;
                case 3: // Square on bottom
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

        // Threshold for "level"
        boolean isLevel = Math.abs(tiltAngle) < 1.0f;
        Paint paint = isLevel ? yellowPaint : gridPaint;

        // 1. Draw static reference line (dashed and faint)
        canvas.drawLine(cx - lineWidth, cy, cx + lineWidth, cy, horizonPaint);
        
        // 2. Draw rotating horizon line
        canvas.save();
        canvas.rotate(-tiltAngle, cx, cy);
        
        // Main level line
        canvas.drawLine(cx - lineWidth, cy, cx + lineWidth, cy, paint);

        // Center notch on rotating line
        canvas.drawLine(cx, cy - 15f, cx, cy + 15f, paint);
        
        // Side notches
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
        
        // Draw brackets around center
        float bSize = 60f;
        float bLen = 15f;
        // Top-left
        canvas.drawLine(cx - bSize, cy - bSize, cx - bSize + bLen, cy - bSize, centerPaint);
        canvas.drawLine(cx - bSize, cy - bSize, cx - bSize, cy - bSize + bLen, centerPaint);
        // Top-right
        canvas.drawLine(cx + bSize, cy - bSize, cx + bSize - bLen, cy - bSize, centerPaint);
        canvas.drawLine(cx + bSize, cy - bSize, cx + bSize, cy - bSize + bLen, centerPaint);
        // Bottom-left
        canvas.drawLine(cx - bSize, cy + bSize, cx - bSize + bLen, cy + bSize, centerPaint);
        canvas.drawLine(cx - bSize, cy + bSize, cx - bSize, cy + bSize - bLen, centerPaint);
        // Bottom-right
        canvas.drawLine(cx + bSize, cy + bSize, cx + bSize - bLen, cy + bSize, centerPaint);
        canvas.drawLine(cx + bSize, cy + bSize, cx + bSize, cy + bSize - bLen, centerPaint);
    }
}

