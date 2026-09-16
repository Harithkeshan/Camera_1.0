package com.harithkeshan.procamera;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.core.CameraControl;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.MeteringPointFactory;
import androidx.camera.view.PreviewView;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.util.List;

public class FaceDetectionAnalyzer implements ImageAnalysis.Analyzer {

    public interface FaceDetectionListener {
        void onFacesDetected(List<Face> faces, int width, int height);
        void onFaceDetectionFailed(Exception e);
    }

    private final FaceDetector faceDetector;
    private FaceDetectionListener listener;
    private int frameSkipCounter = 0;

    // UI and Camera dependencies for self-contained logic
    private FaceOverlayView faceOverlay;
    private PreviewView previewView;
    private CameraControl cameraControl;
    private boolean autoFocusEnabled = true;
    private boolean manualFocusActive = false;
    private boolean isFrontCamera = false;
    private boolean trackingEnabled = false;
    private Integer targetedTrackingId = null;
    private long lastFocusTime = 0;
    private float lastFocusX = -1f;
    private float lastFocusY = -1f;

    public FaceDetectionAnalyzer() {
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.15f)
                .enableTracking()
                .build();
        this.faceDetector = FaceDetection.getClient(options);
    }

    public void setListener(FaceDetectionListener listener) {
        this.listener = listener;
    }

    public void setUiComponents(FaceOverlayView faceOverlay, PreviewView previewView) {
        this.faceOverlay = faceOverlay;
        this.previewView = previewView;
    }

    public void setCameraControl(CameraControl cameraControl) {
        this.cameraControl = cameraControl;
    }

    public void setAutoFocusEnabled(boolean enabled) {
        this.autoFocusEnabled = enabled;
    }

    public void setManualFocusActive(boolean active) {
        this.manualFocusActive = active;
    }

    public void setFrontCamera(boolean frontCamera) {
        isFrontCamera = frontCamera;
    }

    public void setTrackingEnabled(boolean enabled) {
        this.trackingEnabled = enabled;
        if (!enabled && faceOverlay != null) {
            faceOverlay.clearFaces();
        }
    }

    public boolean isTrackingEnabled() {
        return this.trackingEnabled;
    }

    public void setTargetedTrackingId(Integer id) {
        this.targetedTrackingId = id;
    }

    public Integer getTargetedTrackingId() {
        return this.targetedTrackingId;
    }

    public void clearTargetedTrackingId() {
        this.targetedTrackingId = null;
    }

    @Override
    @OptIn(markerClass = ExperimentalGetImage.class)
    public void analyze(@NonNull ImageProxy imageProxy) {
        if (!trackingEnabled) {
            imageProxy.close();
            return;
        }

        frameSkipCounter++;
        // Skip 2 out of 3 frames for responsive tracking (~10-15 fps)
        if (frameSkipCounter % 3 != 0) {
            imageProxy.close();
            return;
        }

        android.media.Image mediaImage = imageProxy.getImage();
        if (mediaImage != null) {
            int rotationDegrees = imageProxy.getImageInfo().getRotationDegrees();
            InputImage image = InputImage.fromMediaImage(mediaImage, rotationDegrees);
            faceDetector.process(image)
                    .addOnSuccessListener(faces -> {
                        int rot = rotationDegrees;
                        int width = (rot == 90 || rot == 270) ? imageProxy.getHeight() : imageProxy.getWidth();
                        int height = (rot == 90 || rot == 270) ? imageProxy.getWidth() : imageProxy.getHeight();

                        // 1. Notify listener if any
                        if (listener != null) {
                            listener.onFacesDetected(faces, width, height);
                        }

                        // 2. Update Overlay with detected faces
                        if (faceOverlay != null) {
                            faceOverlay.setFaces(faces, width, height, isFrontCamera);
                        }

                        // 3. Handle Auto Focus on targeted face, or fallback to first face
                        if (!faces.isEmpty() && autoFocusEnabled && cameraControl != null && !manualFocusActive) {
                            Face targetFace = null;
                            if (targetedTrackingId != null) {
                                for (Face f : faces) {
                                    if (f.getTrackingId() != null && f.getTrackingId().equals(targetedTrackingId)) {
                                        targetFace = f;
                                        break;
                                    }
                                }
                            }
                            if (targetFace == null) {
                                targetFace = faces.get(0);
                            }

                            android.graphics.Rect bounds = targetFace.getBoundingBox();
                            float normX = bounds.centerX() / (float) width;
                            float normY = bounds.centerY() / (float) height;
                            float targetX = isFrontCamera ? (1.0f - normX) : normX;
                            float targetY = normY;

                            long now = System.currentTimeMillis();
                            float dx = targetX - lastFocusX;
                            float dy = targetY - lastFocusY;
                            float distMoved = (float) Math.sqrt(dx * dx + dy * dy);
                            if (now - lastFocusTime > 1200 || distMoved > 0.12f) {
                                lastFocusTime = now;
                                lastFocusX = targetX;
                                lastFocusY = targetY;
                                tapToFocus(targetX, targetY);
                            }
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (listener != null) {
                            listener.onFaceDetectionFailed(e);
                        }
                        if (faceOverlay != null) {
                            faceOverlay.clearFaces();
                        }
                    })
                    .addOnCompleteListener(task -> imageProxy.close());
        } else {
            imageProxy.close();
        }
    }

    private void tapToFocus(float normalizedX, float normalizedY) {
        if (previewView == null || cameraControl == null) return;
        try {
            // Convert normalized coordinates (from image analysis) to preview view coordinates
            MeteringPointFactory factory = previewView.getMeteringPointFactory();
            MeteringPoint point = factory.createPoint(normalizedX * previewView.getWidth(), normalizedY * previewView.getHeight());
            FocusMeteringAction action = new FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE).build();
            cameraControl.startFocusAndMetering(action);
        } catch (Exception ignored) {}
    }

    public void stop() {
        faceDetector.close();
    }
}

