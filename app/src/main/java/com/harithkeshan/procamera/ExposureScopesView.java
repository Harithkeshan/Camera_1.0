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
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/**
 * Broadcast-quality on-screen exposure monitor view supporting:
 * - Multi-curve RGB + Luma Histogram with Clipping alerts
 * - 0-100 IRE Horizontal Waveform Monitor
 * - Clean Luma Distribution Scope
 *
 * Tap directly on the view to cycle through modes:
 * RGB Histo -> Waveform -> Luma Only -> OFF.
 */
public class ExposureScopesView extends View {

    public interface OnScopeModeChangedListener {
        void onScopeModeChanged(ExposureScopesProcessor.ScopeMode newMode, String modeLabel);
    }

    private final ExposureScopesProcessor.ScopeData scopeData = new ExposureScopesProcessor.ScopeData();
    private OnScopeModeChangedListener modeChangedListener;

    // Paints
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint alertPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint redStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint redFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint greenStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint greenFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blueStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blueFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lumaStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lumaFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint waveTracePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unavailablePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint unavailableTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Reusable geometry to eliminate onDraw GC
    private final RectF boundsRect = new RectF();
    private final RectF graphRect = new RectF();
    private final Path redPath = new Path();
    private final Path greenPath = new Path();
    private final Path bluePath = new Path();
    private final Path lumaPath = new Path();

    private float density = 1f;

    public ExposureScopesView(Context context) {
        super(context);
        init();
    }

    public ExposureScopesView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ExposureScopesView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;

        // Background Glass Pill
        bgPaint.setColor(0xD90D1117); // Rich dark glass
        bgPaint.setStyle(Paint.Style.FILL);

        borderPaint.setColor(0x33FFFFFF);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(1f * density);

        // Header Label Text
        textPaint.setColor(0xB3FFFFFF);
        textPaint.setTextSize(8.5f * density);
        textPaint.setLetterSpacing(0.08f);
        textPaint.setFakeBoldText(true);

        // Alert Pill Paint
        alertPaint.setColor(0xFFFF3B30);
        alertPaint.setStyle(Paint.Style.FILL);

        // Reference Grid Lines
        gridPaint.setColor(0x2EFFFFFF);
        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(0.8f * density);
        gridPaint.setPathEffect(new DashPathEffect(new float[]{3f * density, 3f * density}, 0));

        // RGB Stroke and Fills
        redStrokePaint.setColor(0xE6FF453A);
        redStrokePaint.setStyle(Paint.Style.STROKE);
        redStrokePaint.setStrokeWidth(1.2f * density);

        redFillPaint.setColor(0x22FF453A);
        redFillPaint.setStyle(Paint.Style.FILL);

        greenStrokePaint.setColor(0xE632D74B);
        greenStrokePaint.setStyle(Paint.Style.STROKE);
        greenStrokePaint.setStrokeWidth(1.2f * density);

        greenFillPaint.setColor(0x2232D74B);
        greenFillPaint.setStyle(Paint.Style.FILL);

        blueStrokePaint.setColor(0xE60A84FF);
        blueStrokePaint.setStyle(Paint.Style.STROKE);
        blueStrokePaint.setStrokeWidth(1.2f * density);

        blueFillPaint.setColor(0x220A84FF);
        blueFillPaint.setStyle(Paint.Style.FILL);

        lumaStrokePaint.setColor(0xF0FFFFFF);
        lumaStrokePaint.setStyle(Paint.Style.STROKE);
        lumaStrokePaint.setStrokeWidth(1.4f * density);

        lumaFillPaint.setColor(0x26FFFFFF);
        lumaFillPaint.setStyle(Paint.Style.FILL);

        // Waveform Phosphor Trace
        waveTracePaint.setColor(0xCC00FF66); // Broadcast phosphor green
        waveTracePaint.setStyle(Paint.Style.FILL);

        // Unavailable Overlay (amber warning)
        unavailablePaint.setColor(0xFFFF9F0A); // system amber
        unavailablePaint.setStyle(Paint.Style.FILL);

        unavailableTextPaint.setColor(0xCCFFFFFF);
        unavailableTextPaint.setTextSize(7.5f * density);
        unavailableTextPaint.setTextAlign(Paint.Align.CENTER);

        // Interactive Tap-to-Cycle Listener
        setOnClickListener(v -> cycleScopeMode());
    }

    public void setOnScopeModeChangedListener(OnScopeModeChangedListener listener) {
        this.modeChangedListener = listener;
    }

    public void setScopeData(ExposureScopesProcessor.ScopeData data) {
        if (data == null) return;
        scopeData.copyFrom(data);
        if (scopeData.mode == ExposureScopesProcessor.ScopeMode.OFF) {
            setVisibility(GONE);
        } else if (scopeData.isUnavailable()) {
            // Show the widget but draw an explanation instead of scope data
            setVisibility(VISIBLE);
            updateViewDimensions(scopeData.mode);
            postInvalidate();
        } else {
            setVisibility(VISIBLE);
            postInvalidate();
        }
    }

    public void setScopeMode(String modeLabel) {
        ExposureScopesProcessor.ScopeMode target;
        if (modeLabel == null || modeLabel.contains("OFF")) {
            target = ExposureScopesProcessor.ScopeMode.OFF;
        } else if (modeLabel.contains("Waveform")) {
            target = ExposureScopesProcessor.ScopeMode.WAVEFORM;
        } else if (modeLabel.contains("Luma")) {
            target = ExposureScopesProcessor.ScopeMode.LUMA;
        } else {
            target = ExposureScopesProcessor.ScopeMode.RGB_HISTO;
        }
        setScopeModeInternal(target, false);
    }

    private void cycleScopeMode() {
        ExposureScopesProcessor.ScopeMode nextMode;
        switch (scopeData.mode) {
            case RGB_HISTO:
                nextMode = ExposureScopesProcessor.ScopeMode.WAVEFORM;
                break;
            case WAVEFORM:
                nextMode = ExposureScopesProcessor.ScopeMode.LUMA;
                break;
            case LUMA:
                nextMode = ExposureScopesProcessor.ScopeMode.OFF;
                break;
            case OFF:
            default:
                nextMode = ExposureScopesProcessor.ScopeMode.RGB_HISTO;
                break;
        }
        setScopeModeInternal(nextMode, true);
    }

    private void setScopeModeInternal(ExposureScopesProcessor.ScopeMode mode, boolean notifyListener) {
        scopeData.mode = mode;
        if (mode == ExposureScopesProcessor.ScopeMode.OFF) {
            setVisibility(GONE);
        } else {
            setVisibility(VISIBLE);
            updateViewDimensions(mode);
            postInvalidate();
        }

        if (notifyListener && modeChangedListener != null) {
            String label;
            switch (mode) {
                case WAVEFORM: label = "Waveform"; break;
                case LUMA: label = "Luma Only"; break;
                case RGB_HISTO: label = "RGB Histo"; break;
                case OFF:
                default: label = "OFF"; break;
            }
            modeChangedListener.onScopeModeChanged(mode, label);
        }
    }

    private void updateViewDimensions(ExposureScopesProcessor.ScopeMode mode) {
        ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp != null) {
            int desiredW = Math.round((mode == ExposureScopesProcessor.ScopeMode.WAVEFORM ? 140 : 120) * density);
            int desiredH = Math.round((mode == ExposureScopesProcessor.ScopeMode.WAVEFORM ? 72 : 64) * density);
            if (lp.width != desiredW || lp.height != desiredH) {
                lp.width = desiredW;
                lp.height = desiredH;
                setLayoutParams(lp);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (scopeData.mode == ExposureScopesProcessor.ScopeMode.OFF) return;

        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float radius = 8f * density;
        boundsRect.set(0.5f * density, 0.5f * density, w - 0.5f * density, h - 0.5f * density);

        // 1. Draw Glass Background & Border
        canvas.drawRoundRect(boundsRect, radius, radius, bgPaint);
        canvas.drawRoundRect(boundsRect, radius, radius, borderPaint);

        // If hardware can't provide 8-bit YUV here, show a friendly explanation
        if (scopeData.isUnavailable()) {
            drawUnavailable(canvas, w, h);
            return;
        }

        // 2. Draw Header Label
        float headerPaddingX = 8f * density;
        float headerY = 12f * density;
        String title = (scopeData.mode == ExposureScopesProcessor.ScopeMode.WAVEFORM) ? "WAVEFORM (0-100 IRE)" :
                (scopeData.mode == ExposureScopesProcessor.ScopeMode.LUMA) ? "LUMA HISTOGRAM" : "RGB HISTOGRAM";
        canvas.drawText(title, headerPaddingX, headerY, textPaint);

        // 3. Highlight Clipping Alert Badge
        if (scopeData.hasHighlightClip) {
            float alertW = 28f * density;
            float alertH = 9f * density;
            float alertX = w - alertW - 6f * density;
            float alertY = 4f * density;
            RectF alertRect = new RectF(alertX, alertY, alertX + alertW, alertY + alertH);
            canvas.drawRoundRect(alertRect, 3f * density, 3f * density, alertPaint);

            Paint clipTextPaint = new Paint(textPaint);
            clipTextPaint.setColor(Color.WHITE);
            clipTextPaint.setTextSize(7f * density);
            canvas.drawText("CLIP", alertX + 4f * density, alertY + 7f * density, clipTextPaint);
        }

        // Inner graph drawable area
        float graphLeft = 6f * density;
        float graphTop = 16f * density;
        float graphRight = w - 6f * density;
        float graphBottom = h - 6f * density;
        graphRect.set(graphLeft, graphTop, graphRight, graphBottom);

        if (scopeData.mode == ExposureScopesProcessor.ScopeMode.WAVEFORM) {
            drawWaveform(canvas, graphRect);
        } else if (scopeData.mode == ExposureScopesProcessor.ScopeMode.LUMA) {
            drawLumaHistogram(canvas, graphRect);
        } else {
            drawRgbHistogram(canvas, graphRect);
        }
    }

    private void drawWaveform(Canvas canvas, RectF r) {
        float gw = r.width();
        float gh = r.height();

        // Reference Grid Lines: 100 IRE, 70 IRE (Skin Tone), 50 IRE, 0 IRE
        float y100 = r.top;
        float y70 = r.top + gh * 0.30f;
        float y50 = r.top + gh * 0.50f;
        float y0 = r.bottom;

        canvas.drawLine(r.left, y100, r.right, y100, gridPaint);
        canvas.drawLine(r.left, y70, r.right, y70, gridPaint);
        canvas.drawLine(r.left, y50, r.right, y50, gridPaint);
        canvas.drawLine(r.left, y0, r.right, y0, gridPaint);

        int cols = ExposureScopesProcessor.ScopeData.WAVE_COLS;
        int rows = ExposureScopesProcessor.ScopeData.WAVE_ROWS;
        int maxDensity = Math.max(1, scopeData.maxWaveDensity);

        float colStep = gw / (float) cols;
        float dotSize = Math.max(1.2f, colStep * 0.85f);

        for (int c = 0; c < cols; c++) {
            float x = r.left + (c * colStep);
            for (int row = 0; row < rows; row++) {
                int count = scopeData.waveDensity[c][row];
                if (count <= 0) continue;

                // Vertical inversion: 0 IRE at bottom, 100 IRE (row 63) at top
                float y = r.bottom - ((float) row / (float) rows) * gh;

                // Density mapped to alpha trace
                float norm = Math.min(1.0f, (float) count / (float) (maxDensity * 0.4f));
                int alpha = (int) (60 + norm * 195);
                waveTracePaint.setColor((alpha << 24) | 0x00FF66); // Neon green phosphor trace

                canvas.drawRect(x, y - dotSize, x + dotSize, y, waveTracePaint);
            }
        }
    }

    private void drawRgbHistogram(Canvas canvas, RectF r) {
        // Draw baseline grid
        canvas.drawLine(r.left, r.bottom, r.right, r.bottom, gridPaint);
        canvas.drawLine(r.left + r.width() * 0.5f, r.top, r.left + r.width() * 0.5f, r.bottom, gridPaint);

        int maxVal = Math.max(1, scopeData.maxHistoCount);

        // Draw curves: Red, Green, Blue, then Luma
        buildCurvePath(redPath, scopeData.rBins, maxVal, r);
        canvas.drawPath(redPath, redFillPaint);
        canvas.drawPath(redPath, redStrokePaint);

        buildCurvePath(greenPath, scopeData.gBins, maxVal, r);
        canvas.drawPath(greenPath, greenFillPaint);
        canvas.drawPath(greenPath, greenStrokePaint);

        buildCurvePath(bluePath, scopeData.bBins, maxVal, r);
        canvas.drawPath(bluePath, blueFillPaint);
        canvas.drawPath(bluePath, blueStrokePaint);

        buildCurvePath(lumaPath, scopeData.lumaBins, maxVal, r);
        canvas.drawPath(lumaPath, lumaStrokePaint);
    }

    private void drawLumaHistogram(Canvas canvas, RectF r) {
        canvas.drawLine(r.left, r.bottom, r.right, r.bottom, gridPaint);
        canvas.drawLine(r.left + r.width() * 0.5f, r.top, r.left + r.width() * 0.5f, r.bottom, gridPaint);

        int maxVal = Math.max(1, scopeData.maxHistoCount);
        buildCurvePath(lumaPath, scopeData.lumaBins, maxVal, r);
        canvas.drawPath(lumaPath, lumaFillPaint);
        canvas.drawPath(lumaPath, lumaStrokePaint);
    }

    private void buildCurvePath(Path path, int[] bins, int maxVal, RectF r) {
        path.reset();
        path.moveTo(r.left, r.bottom);

        float gw = r.width();
        float gh = r.height();

        for (int i = 0; i < 256; i++) {
            float x = r.left + ((float) i / 255f) * gw;
            float norm = Math.min(1.0f, (float) bins[i] / (float) maxVal);
            float y = r.bottom - (norm * gh);
            path.lineTo(x, y);
        }

        path.lineTo(r.right, r.bottom);
        path.close();
    }

    /**
     * Draws a compact amber warning badge explaining why scope data is unavailable.
     * Keeps the glass pill visible so the user knows the feature is active but blocked.
     */
    private void drawUnavailable(Canvas canvas, float w, float h) {
        float cx = w / 2f;

        // Small amber warning dot at top-left corner area
        float dotR = 3.5f * density;
        float dotX = 8f * density + dotR;
        float dotY = 9f * density;
        canvas.drawCircle(dotX, dotY, dotR, unavailablePaint);

        // Header: "SCOPE" label in amber to signal warning state
        Paint warnHeaderPaint = new Paint(textPaint);
        warnHeaderPaint.setColor(0xFFFF9F0A);
        canvas.drawText("SCOPE", dotX + dotR + 4f * density, 13f * density, warnHeaderPaint);

        // Centred reason message — split on \n
        String reason = scopeData.unavailableReason != null
                ? scopeData.unavailableReason
                : "Unavailable";
        String[] lines = reason.split("\n");
        float lineH = unavailableTextPaint.getTextSize() * 1.35f;
        float totalH = lines.length * lineH;
        float startY = (h + totalH) / 2f - (lines.length - 1) * lineH / 2f - lineH * 0.15f;
        for (int i = 0; i < lines.length; i++) {
            canvas.drawText(lines[i], cx, startY + i * lineH, unavailableTextPaint);
        }
    }
}
