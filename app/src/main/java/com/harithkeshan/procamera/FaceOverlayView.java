package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import com.google.mlkit.vision.face.Face;

import java.util.List;

public class FaceOverlayView extends View {

    private Paint boxPaint;
    private Paint textPaint;
    private List<Face> faces;
    private boolean isFrontCamera = false;
    private int imageWidth = 1;
    private int imageHeight = 1;

    public FaceOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public FaceOverlayView(Context context) {
        super(context);
        init();
    }

    private void init() {
        // Box paint — yellow border
        boxPaint = new Paint();
        boxPaint.setColor(Color.YELLOW);
        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setStrokeWidth(5f);
        boxPaint.setAntiAlias(true);

        // Text paint
        textPaint = new Paint();
        textPaint.setColor(Color.YELLOW);
        textPaint.setTextSize(40f);
        textPaint.setAntiAlias(true);
    }

    public void setFaces(List<Face> faces, int imageWidth,
                         int imageHeight, boolean isFrontCamera) {
        this.faces = faces;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
        this.isFrontCamera = isFrontCamera;
        postInvalidate();
    }

    public void clearFaces() {
        this.faces = null;
        postInvalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (faces == null || faces.isEmpty()) return;

        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW == 0 || viewH == 0) return;

        // The camera sensor is landscape, but the phone is in portrait.
        // ML Kit's InputImage.fromMediaImage() applies the rotation to the coordinates,
        // so the bounding box X maps to the portrait X axis and Y maps to the portrait Y axis,
        // BUT the imageProxy.getWidth()/getHeight() are the RAW sensor dimensions (landscape).
        // After rotation: effective width = imageHeight, effective height = imageWidth.
        float effectiveW = imageHeight;
        float effectiveH = imageWidth;

        float scaleX = viewW / effectiveW;
        float scaleY = viewH / effectiveH;

        for (Face face : faces) {
            android.graphics.Rect bounds = face.getBoundingBox();

            float left   = bounds.left   * scaleX;
            float top    = bounds.top    * scaleY;
            float right  = bounds.right  * scaleX;
            float bottom = bounds.bottom * scaleY;

            // Mirror for front camera
            if (isFrontCamera) {
                float tempLeft = viewW - right;
                float tempRight = viewW - left;
                left  = tempLeft;
                right = tempRight;
            }

            // Draw corner brackets instead of full box
            float cornerLen = (right - left) * 0.2f;

            // Top left corner
            canvas.drawLine(left, top, left + cornerLen, top, boxPaint);
            canvas.drawLine(left, top, left, top + cornerLen, boxPaint);

            // Top right corner
            canvas.drawLine(right - cornerLen, top, right, top, boxPaint);
            canvas.drawLine(right, top, right, top + cornerLen, boxPaint);

            // Bottom left corner
            canvas.drawLine(left, bottom - cornerLen, left, bottom, boxPaint);
            canvas.drawLine(left, bottom, left + cornerLen, bottom, boxPaint);

            // Bottom right corner
            canvas.drawLine(right - cornerLen, bottom, right, bottom, boxPaint);
            canvas.drawLine(right, bottom - cornerLen, right, bottom, boxPaint);

            // Label
            canvas.drawText("FACE", left, top - 10, textPaint);
        }
    }
}
