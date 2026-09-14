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

        // Soft gradient depth alpha based on aperture strength
        int maxBlurAlpha = Math.min(130, aperture.blurRadius * 3);

        for (int i = 0; i < maskW * maskH; i++) {
            float confidence = floatBuffer.get();
            // confidence: 1.0 = subject foreground, 0.0 = background
            // Use smoothstep falloff for smooth organic boundary
            float bgFactor = Math.max(0.0f, 1.0f - confidence);
            bgFactor = bgFactor * bgFactor * (3.0f - 2.0f * bgFactor);
            int alpha = (int) (bgFactor * maxBlurAlpha);
            
            // Soft cinematic depth vignette tone
            maskColors[i] = Color.argb(alpha, 12, 12, 18);
        }

        if (maskBitmap == null || maskBitmap.getWidth() != maskW || maskBitmap.getHeight() != maskH) {
            maskBitmap = Bitmap.createBitmap(maskW, maskH, Bitmap.Config.ARGB_8888);
        }

        maskBitmap.setPixels(maskColors, 0, maskW, 0, 0, maskW, maskH);

        // Compute exact center-crop fillCenter coordinate transformation
        transformMatrix.reset();

        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW > 0 && viewH > 0) {
            float srcW = maskW;
            float srcH = maskH;

            if (maskW > maskH && viewH > viewW) {
                // Mask buffer is landscape while device view is portrait
                if (rotationDegrees == 90) {
                    transformMatrix.postRotate(90);
                    transformMatrix.postTranslate(maskH, 0);
                    srcW = maskH;
                    srcH = maskW;
                } else if (rotationDegrees == 270) {
                    transformMatrix.postRotate(270);
                    transformMatrix.postTranslate(0, maskW);
                    srcW = maskH;
                    srcH = maskW;
                } else if (rotationDegrees == 180) {
                    transformMatrix.postRotate(180);
                    transformMatrix.postTranslate(maskW, maskH);
                }
            }

            // Calculate uniform scale and center-crop translation matching PreviewView scaleType="fillCenter"
            float scale = Math.max((float) viewW / srcW, (float) viewH / srcH);
            float scaledW = srcW * scale;
            float scaledH = srcH * scale;
            float dx = (viewW - scaledW) / 2.0f;
            float dy = (viewH - scaledH) / 2.0f;

            transformMatrix.postScale(scale, scale);
            transformMatrix.postTranslate(dx, dy);

            if (isFrontCamera) {
                transformMatrix.postScale(-1.0f, 1.0f, viewW / 2.0f, viewH / 2.0f);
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
