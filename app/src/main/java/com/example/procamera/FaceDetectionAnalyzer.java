package com.example.procamera;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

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
    private final FaceDetectionListener listener;
    private int frameSkipCounter = 0;

    public FaceDetectionAnalyzer(FaceDetectionListener listener) {
        this.listener = listener;
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.15f)
                .build();
        this.faceDetector = FaceDetection.getClient(options);
    }

    @Override
    @OptIn(markerClass = ExperimentalGetImage.class)
    public void analyze(@NonNull ImageProxy imageProxy) {
        frameSkipCounter++;
        if (frameSkipCounter % 5 != 0) {
            imageProxy.close();
            return;
        }

        android.media.Image mediaImage = imageProxy.getImage();
        if (mediaImage != null) {
            InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());
            faceDetector.process(image)
                    .addOnSuccessListener(faces -> {
                        if (listener != null) {
                            listener.onFacesDetected(faces, imageProxy.getWidth(), imageProxy.getHeight());
                        }
                    })
                    .addOnFailureListener(e -> {
                        if (listener != null) {
                            listener.onFaceDetectionFailed(e);
                        }
                    })
                    .addOnCompleteListener(task -> imageProxy.close());
        } else {
            imageProxy.close();
        }
    }

    public void stop() {
        faceDetector.close();
    }
}
