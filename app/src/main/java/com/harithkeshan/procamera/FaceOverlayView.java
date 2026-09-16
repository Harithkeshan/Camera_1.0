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
    private Paint lockedBoxPaint;
    private Paint lockedTextPaint;

    private List<Face> faces;
    private Integer lockedTrackingId = null;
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
        // Box paint — standard tracking yellow
        boxPaint = new Paint();
        boxPaint.setColor(Color.YELLOW);
        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setStrokeWidth(5f);
        boxPaint.setAntiAlias(true);

        // Text paint — standard yellow
        textPaint = new Paint();
        textPaint.setColor(Color.YELLOW);
        textPaint.setTextSize(38f);
        textPaint.setAntiAlias(true);

        // Locked Box paint — professional neon green
        lockedBoxPaint = new Paint();
        lockedBoxPaint.setColor(Color.parseColor("#00FF66"));
        lockedBoxPaint.setStyle(Paint.Style.STROKE);
        lockedBoxPaint.setStrokeWidth(6.5f);
        lockedBoxPaint.setAntiAlias(true);

        // Locked Text paint — neon green bold
        lockedTextPaint = new Paint();
        lockedTextPaint.setColor(Color.parseColor("#00FF66"));
        lockedTextPaint.setTextSize(38f);
        lockedTextPaint.setFakeBoldText(true);
        lockedTextPaint.setAntiAlias(true);
    }

    public void setFaces(List<Face> faces, int imageWidth,
                         int imageHeight, boolean isFrontCamera) {
        this.faces = faces;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
        this.isFrontCamera = isFrontCamera;
        postInvalidate();
    }

    public void setLockedTrackingId(Integer id) {
        this.lockedTrackingId = id;
        postInvalidate();
    }

    public Integer getLockedTrackingId() {
        return this.lockedTrackingId;
    }

    public void clearFaces() {
        this.faces = null;
        this.lockedTrackingId = null;
        postInvalidate();
    }

    public Face getFaceAt(float touchX, float touchY) {
        if (faces == null || faces.isEmpty()) return null;

        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW == 0 || viewH == 0) return null;

        float srcW = (imageWidth > imageHeight && viewH > viewW) ? imageHeight : imageWidth;
        float srcH = (imageWidth > imageHeight && viewH > viewW) ? imageWidth : imageHeight;

        float scale = Math.max((float) viewW / srcW, (float) viewH / srcH);
        float scaledW = srcW * scale;
        float scaledH = srcH * scale;
        float dx = (viewW - scaledW) / 2.0f;
        float dy = (viewH - scaledH) / 2.0f;

        Face closestFace = null;
        float minDistanceSq = Float.MAX_VALUE;

        for (Face face : faces) {
            android.graphics.Rect bounds = face.getBoundingBox();

            float left   = bounds.left   * scale + dx;
            float top    = bounds.top    * scale + dy;
            float right  = bounds.right  * scale + dx;
            float bottom = bounds.bottom * scale + dy;

            if (isFrontCamera) {
                float tempLeft = viewW - right;
                float tempRight = viewW - left;
                left  = tempLeft;
                right = tempRight;
            }

            // Generous touch target (+45px padding on all sides for comfortable tapping)
            if (touchX >= left - 45 && touchX <= right + 45 &&
                touchY >= top - 45 && touchY <= bottom + 45) {
                float centerX = (left + right) / 2.0f;
                float centerY = (top + bottom) / 2.0f;
                float distSq = (touchX - centerX) * (touchX - centerX) + (touchY - centerY) * (touchY - centerY);
                if (distSq < minDistanceSq) {
                    minDistanceSq = distSq;
                    closestFace = face;
                }
            }
        }
        return closestFace;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (faces == null || faces.isEmpty()) return;

        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW == 0 || viewH == 0) return;

        float srcW = (imageWidth > imageHeight && viewH > viewW) ? imageHeight : imageWidth;
        float srcH = (imageWidth > imageHeight && viewH > viewW) ? imageWidth : imageHeight;

        float scale = Math.max((float) viewW / srcW, (float) viewH / srcH);
        float scaledW = srcW * scale;
        float scaledH = srcH * scale;
        float dx = (viewW - scaledW) / 2.0f;
        float dy = (viewH - scaledH) / 2.0f;

        for (Face face : faces) {
            boolean isLocked = lockedTrackingId != null && face.getTrackingId() != null && face.getTrackingId().equals(lockedTrackingId);
            Paint bp = isLocked ? lockedBoxPaint : boxPaint;
            Paint tp = isLocked ? lockedTextPaint : textPaint;

            android.graphics.Rect bounds = face.getBoundingBox();

            float left   = bounds.left   * scale + dx;
            float top    = bounds.top    * scale + dy;
            float right  = bounds.right  * scale + dx;
            float bottom = bounds.bottom * scale + dy;

            // Mirror for front camera
            if (isFrontCamera) {
                float tempLeft = viewW - right;
                float tempRight = viewW - left;
                left  = tempLeft;
                right = tempRight;
            }

            // Draw full bounding box with clean stroke
            Paint framePaint = new Paint(bp);
            framePaint.setStrokeWidth(2.5f);
            framePaint.setAlpha(180);
            canvas.drawRect(left, top, right, bottom, framePaint);

            // Draw prominent corner brackets
            float cornerLen = Math.min((right - left) * 0.25f, 40f);

            // Top left corner
            canvas.drawLine(left, top, left + cornerLen, top, bp);
            canvas.drawLine(left, top, left, top + cornerLen, bp);

            // Top right corner
            canvas.drawLine(right - cornerLen, top, right, top, bp);
            canvas.drawLine(right, top, right, top + cornerLen, bp);

            // Bottom left corner
            canvas.drawLine(left, bottom, left + cornerLen, bottom, bp);
            canvas.drawLine(left, bottom - cornerLen, left, bottom, bp);

            // Bottom right corner
            canvas.drawLine(right - cornerLen, bottom, right, bottom, bp);
            canvas.drawLine(right, bottom - cornerLen, right, bottom, bp);

            // Label
            String label = isLocked ? "LOCKED AF" : "FACE AF";
            canvas.drawText(label, left, Math.max(34f, top - 12f), tp);
        }
    }
}
