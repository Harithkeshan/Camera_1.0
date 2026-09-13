package com.harithkeshan.procamera;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageProxy;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.segmentation.Segmentation;
import com.google.mlkit.vision.segmentation.SegmentationMask;
import com.google.mlkit.vision.segmentation.Segmenter;
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions;

public class CinematicBokehProcessor {

    public enum Aperture {
        OFF("OFF", 0),
        F4_0("f/4.0", 8),
        F2_8("f/2.8", 16),
        F2_0("f/2.0", 25),
        F1_4("f/1.4", 40);

        public final String label;
        public final int blurRadius;

        Aperture(String label, int blurRadius) {
            this.label = label;
            this.blurRadius = blurRadius;
        }
    }

    public interface BokehCallback {
        void onMaskReady(SegmentationMask mask, int imageWidth, int imageHeight, int rotationDegrees, boolean isFrontCamera, Aperture aperture);
    }

    private final Segmenter segmenter;
    private Aperture currentAperture = Aperture.OFF;
    private BokehCallback callback;
    private boolean isProcessing = false;
    private boolean isFrontCamera = false;

    public CinematicBokehProcessor() {
        SelfieSegmenterOptions options = new SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.STREAM_MODE)
                .enableRawSizeMask()
                .build();
        this.segmenter = Segmentation.getClient(options);
    }

    public void setAperture(Aperture aperture) {
        this.currentAperture = aperture;
    }

    public Aperture getAperture() {
        return this.currentAperture;
    }

    public boolean isBokehActive() {
        return currentAperture != Aperture.OFF;
    }

    public void setCallback(BokehCallback callback) {
        this.callback = callback;
    }

    public void setFrontCamera(boolean frontCamera) {
        this.isFrontCamera = frontCamera;
    }

    public void processImage(android.media.Image mediaImage, int rotationDegrees, int width, int height) {
        if (currentAperture == Aperture.OFF || isProcessing) {
            return;
        }

        if (mediaImage == null) return;

        isProcessing = true;

        try {
            InputImage image = InputImage.fromMediaImage(mediaImage, rotationDegrees);
            segmenter.process(image)
                    .addOnSuccessListener(mask -> {
                        if (callback != null && currentAperture != Aperture.OFF) {
                            callback.onMaskReady(mask, width, height, rotationDegrees, isFrontCamera, currentAperture);
                        }
                    })
                    .addOnCompleteListener(task -> isProcessing = false);
        } catch (Exception e) {
            isProcessing = false;
        }
    }

    public void close() {
        if (segmenter != null) {
            segmenter.close();
        }
    }
}
