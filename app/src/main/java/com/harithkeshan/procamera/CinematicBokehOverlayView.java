package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.util.AttributeSet;
import android.view.View;

import com.google.mlkit.vision.segmentation.SegmentationMask;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

public class CinematicBokehOverlayView extends View {

    private Bitmap maskBitmap;
    private int[] maskColors;
    private Matrix transformMatrix = new Matrix();
    private Paint maskPaint;
    private Paint blurTintPaint;
    private boolean isFrontCamera = false;
    private CinematicBokehProcessor.Aperture aperture = CinematicBokehProcessor.Aperture.OFF;

    public CinematicBokehOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public CinematicBokehOverlayView(Context context) {
        super(context);
        init();
    }

    private void init() {
        maskPaint = new Paint();
        maskPaint.setAntiAlias(true);
        maskPaint.setFilterBitmap(true);

        blurTintPaint = new Paint();
        blurTintPaint.setAntiAlias(true);
        blurTintPaint.setStyle(Paint.Style.FILL);
    }

    public void updateMask(SegmentationMask mask, int imageWidth, int imageHeight, int rotationDegrees, boolean isFrontCamera, CinematicBokehProcessor.Aperture aperture) {
        this.aperture = aperture;
        this.isFrontCamera = isFrontCamera;

        if (aperture == CinematicBokehProcessor.Aperture.OFF) {
            clear();
            return;
        }

        int maskW = mask.getWidth();
        int maskH = mask.getHeight();
        ByteBuffer byteBuffer = mask.getBuffer();
        byteBuffer.rewind();
        FloatBuffer floatBuffer = byteBuffer.asFloatBuffer();

        if (maskColors == null || maskColors.length != maskW * maskH) {
            maskColors = new int[maskW * maskH];
        }

        // Depth blur alpha based on aperture strength
        // f/1.4 = stronger depth tint/blur (e.g. 140 alpha), f/4.0 = subtle (e.g. 40 alpha)
        int maxBlurAlpha = Math.min(180, aperture.blurRadius * 4);

        for (int i = 0; i < maskW * maskH; i++) {
            float confidence = floatBuffer.get();
            // confidence: 1.0 = subject, 0.0 = background
            // Background gets bokeh tint/blur alpha, Subject gets transparent 0 alpha
            float bgFactor = Math.max(0.0f, 1.0f - confidence);
            int alpha = (int) (bgFactor * maxBlurAlpha);
            
            // Subtle cinematic depth color (neutral warm dark tone for optical falloff)
            maskColors[i] = Color.argb(alpha, 10, 10, 15);
        }

        if (maskBitmap == null || maskBitmap.getWidth() != maskW || maskBitmap.getHeight() != maskH) {
            maskBitmap = Bitmap.createBitmap(maskW, maskH, Bitmap.Config.ARGB_8888);
        }

        maskBitmap.setPixels(maskColors, 0, maskW, 0, 0, maskW, maskH);

        // Compute coordinate transformation for rotation and view scaling
        transformMatrix.reset();

        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW > 0 && viewH > 0) {
            // ML Kit produces rotated mask or raw coordinates
            // Rotate center
            transformMatrix.postRotate(rotationDegrees, maskW / 2f, maskH / 2f);
            
            // Effective rotated dimensions
            float effectiveW = (rotationDegrees == 90 || rotationDegrees == 270) ? maskH : maskW;
            float effectiveH = (rotationDegrees == 90 || rotationDegrees == 270) ? maskW : maskH;

            float scaleX = (float) viewW / effectiveW;
            float scaleY = (float) viewH / effectiveH;
            transformMatrix.postScale(scaleX, scaleY);

            if (isFrontCamera) {
                transformMatrix.postScale(-1f, 1f, viewW / 2f, viewH / 2f);
            }
        }

        postInvalidate();
    }

    public void clear() {
        this.aperture = CinematicBokehProcessor.Aperture.OFF;
        if (maskBitmap != null) {
            maskBitmap.eraseColor(Color.TRANSPARENT);
        }
        postInvalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (aperture == CinematicBokehProcessor.Aperture.OFF || maskBitmap == null) {
            return;
        }

        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW == 0 || viewH == 0) return;

        canvas.drawBitmap(maskBitmap, transformMatrix, maskPaint);
    }
}
