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
    private float scaleX = 1f;
    private float scaleY = 1f;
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
        this.scaleX = (float) getWidth() / imageWidth;
        this.scaleY = (float) getHeight() / imageHeight;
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

        for (Face face : faces) {
            android.graphics.Rect bounds = face.getBoundingBox();

            float left   = bounds.left   * scaleX;
            float top    = bounds.top    * scaleY;
            float right  = bounds.right  * scaleX;
            float bottom = bounds.bottom * scaleY;

            // Mirror for front camera
            if (isFrontCamera) {
                float tempLeft = getWidth() - right;
                float tempRight = getWidth() - left;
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
