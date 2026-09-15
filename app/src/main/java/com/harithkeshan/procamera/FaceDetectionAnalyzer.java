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
    private boolean trackingEnabled = true;

    public FaceDetectionAnalyzer() {
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.15f)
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

    @Override
    @OptIn(markerClass = ExperimentalGetImage.class)
    public void analyze(@NonNull ImageProxy imageProxy) {
        if (!trackingEnabled) {
            imageProxy.close();
            return;
        }

        frameSkipCounter++;
        // Skip 4 out of 5 frames to save CPU
        if (frameSkipCounter % 5 != 0) {
            imageProxy.close();
            return;
        }

        android.media.Image mediaImage = imageProxy.getImage();
        if (mediaImage != null) {
            InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());
            faceDetector.process(image)
                    .addOnSuccessListener(faces -> {
                        int width = imageProxy.getWidth();
                        int height = imageProxy.getHeight();

                        // 1. Notify listener if any
                        if (listener != null) {
                            listener.onFacesDetected(faces, width, height);
                        }

                        // 2. Update Overlay
                        if (faceOverlay != null) {
                            faceOverlay.setFaces(faces, width, height, isFrontCamera);
                        }

                        // 3. Handle Auto Focus on first face
                        if (!faces.isEmpty() && autoFocusEnabled && cameraControl != null && !manualFocusActive) {
                            Face firstFace = faces.get(0);
                            android.graphics.Rect bounds = firstFace.getBoundingBox();
                            // ML Kit applies rotation, so bounding box X/Y are in portrait space.
                            // But imageProxy width/height are raw sensor (landscape).
                            // Effective: width = imageHeight, height = imageWidth after 90° rotation.
                            float effectiveW = height; // imageHeight becomes portrait width
                            float effectiveH = width;  // imageWidth becomes portrait height
                            tapToFocus(
                                    bounds.centerX() / effectiveW,
                                    bounds.centerY() / effectiveH
                            );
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

