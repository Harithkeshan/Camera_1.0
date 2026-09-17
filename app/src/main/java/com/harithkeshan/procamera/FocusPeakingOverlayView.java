package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * Lightweight hardware-accelerated overlay that paints in-focus glowing edge contours
 * directly over the camera preview viewfinder.
 */
public class FocusPeakingOverlayView extends View {

    private Bitmap currentEdgeBitmap;
    private final Matrix transformMatrix = new Matrix();
    private final Paint edgePaint = new Paint();

    public FocusPeakingOverlayView(Context context) {
        super(context);
        init();
    }

    public FocusPeakingOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public FocusPeakingOverlayView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        edgePaint.setAntiAlias(true);
        edgePaint.setFilterBitmap(true);
    }

    public void updatePeakingEdges(Bitmap bitmap, int rotationDegrees, boolean isFrontCamera) {
        if (bitmap == null) {
            clear();
            return;
        }

        this.currentEdgeBitmap = bitmap;
        int bmpW = bitmap.getWidth();
        int bmpH = bitmap.getHeight();

        int viewW = getWidth();
        int viewH = getHeight();

        transformMatrix.reset();

        if (viewW > 0 && viewH > 0 && bmpW > 0 && bmpH > 0) {
            float srcW = bmpW;
            float srcH = bmpH;

            // Handle sensor rotation (standard 90 deg for portrait phones)
            if (bmpW > bmpH && viewH > viewW) {
                if (rotationDegrees == 90) {
                    transformMatrix.postRotate(90);
                    transformMatrix.postTranslate(bmpH, 0);
                    srcW = bmpH;
                    srcH = bmpW;
                } else if (rotationDegrees == 270) {
                    transformMatrix.postRotate(270);
                    transformMatrix.postTranslate(0, bmpW);
                    srcW = bmpH;
                    srcH = bmpW;
                } else if (rotationDegrees == 180) {
                    transformMatrix.postRotate(180);
                    transformMatrix.postTranslate(bmpW, bmpH);
                }
            }

            // Uniform fillCenter scaling matching CameraX PreviewView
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
        this.currentEdgeBitmap = null;
        postInvalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (currentEdgeBitmap != null && !currentEdgeBitmap.isRecycled()) {
            canvas.drawBitmap(currentEdgeBitmap, transformMatrix, edgePaint);
        }
    }
}
