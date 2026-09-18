package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * High-performance hardware-accelerated overlay that paints the cinematic AI depth-of-field blur.
 * Where the subject is detected, the overlay is completely transparent so the pin-sharp preview shows through.
 * Where background is detected, the smooth optical aperture blur is rendered over the preview.
 */
public class CinematicBokehOverlayView extends View {

    private Bitmap bokehBitmap;
    private final Matrix transformMatrix = new Matrix();
    private Paint paint;
    private boolean isFrontCamera = false;
    private volatile boolean isActive = false;

    public CinematicBokehOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public CinematicBokehOverlayView(Context context) {
        super(context);
        init();
    }

    private void init() {
        paint = new Paint();
        paint.setAntiAlias(true);
        paint.setFilterBitmap(true);
        paint.setDither(true);
    }

    public void updateBokeh(int[] pixels, int width, int height, boolean isFrontCamera) {
        if (pixels == null || width <= 0 || height <= 0) {
            clear();
            return;
        }

        this.isFrontCamera = isFrontCamera;
        this.isActive = true;

        if (bokehBitmap == null || bokehBitmap.getWidth() != width || bokehBitmap.getHeight() != height) {
            bokehBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        }

        bokehBitmap.setPixels(pixels, 0, width, 0, 0, width, height);

        updateTransform(width, height);
        postInvalidate();
    }

    private void updateTransform(int srcW, int srcH) {
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW == 0 || viewH == 0 || srcW == 0 || srcH == 0) return;

        transformMatrix.reset();

        // Exact match with PreviewView scaleType="fillCenter"
        float scale = Math.max((float) viewW / srcW, (float) viewH / srcH);
        float scaledW = srcW * scale;
        float scaledH = srcH * scale;
        float dx = (viewW - scaledW) / 2.0f;
        float dy = (viewH - scaledH) / 2.0f;

        transformMatrix.postScale(scale, scale);
        transformMatrix.postTranslate(dx, dy);

        // Mirror horizontally across view center for selfie camera
        if (isFrontCamera) {
            transformMatrix.postScale(-1.0f, 1.0f, viewW / 2.0f, viewH / 2.0f);
        }
    }

    public void clear() {
        this.isActive = false;
        if (bokehBitmap != null) {
            bokehBitmap.eraseColor(Color.TRANSPARENT);
        }
        postInvalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (bokehBitmap != null) {
            updateTransform(bokehBitmap.getWidth(), bokehBitmap.getHeight());
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!isActive || bokehBitmap == null) {
            return;
        }

        canvas.drawBitmap(bokehBitmap, transformMatrix, paint);
    }
}
