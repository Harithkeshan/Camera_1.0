package com.harithkeshan.procamera;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageProxy;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.segmentation.Segmentation;
import com.google.mlkit.vision.segmentation.SegmentationMask;
import com.google.mlkit.vision.segmentation.Segmenter;
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/**
 * Real-time AI Neural Segmentation and Optical Bokeh Processor for Cinema Mode.
 * Evaluates live video frames, generates artifact-free continuous depth-of-field blur,
 * and uses 2D spatial coordinate resampling to guarantee zero striping or stride mismatch.
 */
public class CinematicBokehProcessor {

    public enum Aperture {
        OFF("OFF", 0),
        F4_0("f/4.0", 3),   // Mild depth separation
        F2_8("f/2.8", 6),   // Classic 35mm cinema separation
        F2_0("f/2.0", 10),  // Fast 50mm prime look
        F1_4("f/1.4", 16);  // Ultra-fast 85mm prime creamy bokeh

        public final String label;
        public final int downscaleFactor;

        Aperture(String label, int downscaleFactor) {
            this.label = label;
            this.downscaleFactor = downscaleFactor;
        }
    }

    public static Aperture parseAperture(String value) {
        if (value == null) return Aperture.OFF;
        if (value.contains("1.4")) return Aperture.F1_4;
        if (value.contains("2.0")) return Aperture.F2_0;
        if (value.contains("2.8")) return Aperture.F2_8;
        if (value.contains("4.0")) return Aperture.F4_0;
        return Aperture.OFF;
    }

    public interface BokehCallback {
        void onBokehFrameReady(int[] pixels, int width, int height, boolean isFrontCamera);
    }

    private final Segmenter segmenter;
    private Aperture currentAperture = Aperture.OFF;
    private BokehCallback callback;
    private volatile boolean isProcessing = false;
    private boolean isFrontCamera = false;

    public CinematicBokehProcessor() {
        // Standard STREAM_MODE without rawSizeMask so ML Kit formats the mask cleanly
        SelfieSegmenterOptions options = new SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.STREAM_MODE)
                .build();
        this.segmenter = Segmentation.getClient(options);
    }

    private CinematicSurfaceProcessor surfaceProcessor;
    private ByteBuffer maskLuminanceBuffer;
    private float[] temporalMaskBuffer;

    public void setSurfaceProcessor(CinematicSurfaceProcessor surfaceProcessor) {
        this.surfaceProcessor = surfaceProcessor;
        if (this.surfaceProcessor != null) {
            this.surfaceProcessor.setAperture(this.currentAperture);
            this.surfaceProcessor.setFrontCamera(this.isFrontCamera);
        }
    }

    public synchronized void setAperture(Aperture aperture) {
        this.currentAperture = aperture != null ? aperture : Aperture.OFF;
        if (this.currentAperture == Aperture.OFF) {
            temporalMaskBuffer = null;
        }
        if (surfaceProcessor != null) {
            surfaceProcessor.setAperture(this.currentAperture);
        }
    }

    public synchronized Aperture getAperture() {
        return this.currentAperture;
    }

    public synchronized boolean isBokehActive() {
        return currentAperture != Aperture.OFF;
    }

    public void setCallback(BokehCallback callback) {
        this.callback = callback;
    }

    public void setFrontCamera(boolean frontCamera) {
        this.isFrontCamera = frontCamera;
        if (surfaceProcessor != null) {
            surfaceProcessor.setFrontCamera(frontCamera);
        }
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    public void processImage(ImageProxy imageProxy) {
        if (!isBokehActive() || isProcessing) {
            return;
        }

        isProcessing = true;

        try {
            int rotationDegrees = imageProxy.getImageInfo().getRotationDegrees();
            Bitmap fullBmp = imageProxy.toBitmap();
            if (fullBmp == null) {
                isProcessing = false;
                return;
            }

            // High-resolution 480px segmentation pass for 4x spatial edge detail
            int srcW = fullBmp.getWidth();
            int srcH = fullBmp.getHeight();
            float targetLongDim = 480.0f;
            float currentLongDim = Math.max(srcW, srcH);
            float scale = targetLongDim / currentLongDim;

            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            matrix.postScale(scale, scale);

            Bitmap smallUpright = Bitmap.createBitmap(fullBmp, 0, 0, srcW, srcH, matrix, true);
            if (smallUpright != fullBmp) {
                fullBmp.recycle();
            }

            final Aperture aperture = currentAperture;
            final boolean frontCam = isFrontCamera;

            InputImage inputImage = InputImage.fromBitmap(smallUpright, 0);
            segmenter.process(inputImage)
                    .addOnSuccessListener(mask -> {
                        if (!isBokehActive() || callback == null) {
                            smallUpright.recycle();
                            return;
                        }

                        try {
                            int bw = smallUpright.getWidth();
                            int bh = smallUpright.getHeight();
                            if (bw <= 0 || bh <= 0) {
                                smallUpright.recycle();
                                return;
                            }

                            // 1. Artifact-free continuous optical bokeh blur via multi-scale bilinear resampling
                            int factor = Math.max(2, aperture.downscaleFactor);
                            int blurW = Math.max(8, bw / factor);
                            int blurH = Math.max(8, bh / factor);

                            Bitmap tiny = Bitmap.createScaledBitmap(smallUpright, blurW, blurH, true);
                            Bitmap blurred = Bitmap.createScaledBitmap(tiny, bw, bh, true);
                            if (tiny != smallUpright && tiny != blurred) {
                                tiny.recycle();
                            }
                            smallUpright.recycle();

                            int total = bw * bh;
                            int[] pixels = new int[total];
                            blurred.getPixels(pixels, 0, bw, 0, 0, bw, bh);
                            blurred.recycle();

                            // 2. Temporal Exponential Moving Average (EMA) filter to kill edge jitter/buzzing
                            int maskW = mask.getWidth();
                            int maskH = mask.getHeight();
                            int maskTotal = maskW * maskH;
                            ByteBuffer byteBuf = mask.getBuffer();
                            byteBuf.rewind();
                            FloatBuffer floatBuf = byteBuf.asFloatBuffer();

                            if (temporalMaskBuffer == null || temporalMaskBuffer.length != maskTotal) {
                                temporalMaskBuffer = new float[maskTotal];
                                for (int i = 0; i < maskTotal; i++) {
                                    temporalMaskBuffer[i] = floatBuf.get(i);
                                }
                            } else {
                                final float EMA_ALPHA = 0.72f;
                                for (int i = 0; i < maskTotal; i++) {
                                    float rawConf = floatBuf.get(i);
                                    temporalMaskBuffer[i] = EMA_ALPHA * rawConf + (1.0f - EMA_ALPHA) * temporalMaskBuffer[i];
                                }
                            }

                            // 3. 2D Spatial Coordinate Resampling with Calibrated Anti-Halo Matting Curve
                            for (int y = 0; y < bh; y++) {
                                int maskY = Math.min(maskH - 1, y * maskH / bh);
                                int maskRow = maskY * maskW;
                                int pixRow = y * bw;

                                for (int x = 0; x < bw; x++) {
                                    int maskX = Math.min(maskW - 1, x * maskW / bw);
                                    float conf = temporalMaskBuffer[maskRow + maskX];

                                    // Calibrated matting curve: crisp subject boundary, no halo color bleed
                                    float norm = Math.max(0.0f, Math.min(1.0f, (conf - 0.22f) / 0.60f));
                                    float subjectWeight = norm * norm * (3.0f - 2.0f * norm);
                                    float bgWeight = 1.0f - subjectWeight;
                                    int alpha = (int) (bgWeight * 255.0f);

                                    int idx = pixRow + x;
                                    pixels[idx] = (alpha << 24) | (pixels[idx] & 0x00FFFFFF);
                                }
                            }

                            // 4. Stream stabilized mask to GPU OpenGL SurfaceProcessor for real-time video recording
                            if (surfaceProcessor != null && isBokehActive()) {
                                if (maskLuminanceBuffer == null || maskLuminanceBuffer.capacity() < maskTotal) {
                                    maskLuminanceBuffer = ByteBuffer.allocateDirect(maskTotal);
                                }
                                maskLuminanceBuffer.clear();
                                for (int i = 0; i < maskTotal; i++) {
                                    byte b = (byte) ((int) (temporalMaskBuffer[i] * 255.0f) & 0xFF);
                                    maskLuminanceBuffer.put(b);
                                }
                                maskLuminanceBuffer.flip();
                                surfaceProcessor.updateMask(maskLuminanceBuffer, maskW, maskH, frontCam);
                            }

                            callback.onBokehFrameReady(pixels, bw, bh, frontCam);
                        } catch (Exception ignored) {}
                    })
                    .addOnFailureListener(e -> {
                        try { smallUpright.recycle(); } catch (Exception ignored) {}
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
