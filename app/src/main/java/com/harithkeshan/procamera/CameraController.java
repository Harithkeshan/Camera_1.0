package com.harithkeshan.procamera;

import android.content.Context;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.RggbChannelVector;
import android.util.Range;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.camera2.interop.Camera2CameraControl;
import androidx.camera.camera2.interop.Camera2Interop;
import androidx.camera.camera2.interop.CaptureRequestOptions;
import androidx.camera.camera2.interop.ExperimentalCamera2Interop;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraControl;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.MeteringPointFactory;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.VideoCapture;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.util.concurrent.ExecutorService;

public class CameraController {

    public interface Callbacks {
        void onCameraReady(CameraControl cameraControl, CameraInfo cameraInfo, VideoCapture<Recorder> videoCapture, ImageCapture imageCapture);
        void onCameraError(Exception e);
    }

    private final Context context;
    private final LifecycleOwner lifecycleOwner;
    private final PreviewView previewView;
    private final FaceDetectionAnalyzer faceDetectionAnalyzer;
    private final TimeLapseManager timeLapseManager;
    private final ExecutorService cameraExecutor;
    private final Callbacks callbacks;

    private CameraControl cameraControl;
    private CameraInfo cameraInfo;
    private ImageCapture imageCapture;

    private static final int TARGET_VIDEO_BITRATE = 35_000_000;
    public static final float MIN_ZOOM = 0.5f;
    public static final float MAX_ZOOM = 8.0f;
    
    private float currentZoom = 1.0f; // Default startup zoom still 1.0x

    public CameraController(Context context, LifecycleOwner lifecycleOwner, PreviewView previewView, 
                            FaceDetectionAnalyzer faceDetectionAnalyzer, TimeLapseManager timeLapseManager,
                            ExecutorService cameraExecutor, Callbacks callbacks) {
        this.context = context;
        this.lifecycleOwner = lifecycleOwner;
        this.previewView = previewView;
        this.faceDetectionAnalyzer = faceDetectionAnalyzer;
        this.timeLapseManager = timeLapseManager;
        this.cameraExecutor = cameraExecutor;
        this.callbacks = callbacks;
    }

    public Quality getQuality(int currentMode) {
        if (currentMode == 0) return Quality.UHD; // 4K 30fps
        return currentMode < 4 ? Quality.FHD : Quality.HD; // Modes 1, 2, 3 are 1080p, modes 4, 5, 6 are 720p
    }

    public int getFPS(int currentMode) {
        switch (currentMode) {
            case 2: return 24;  // 1080p 24
            case 3: case 5: return 60;  // 1080p 60 / 720p 60
            case 6: return 120; // 720p 120
            default: return 30; // 4K 30 / 1080p 30 / 720p 30
        }
    }

    @OptIn(markerClass = {ExperimentalCamera2Interop.class, ExperimentalGetImage.class})
    public void startCamera(boolean isFrontCamera, int currentMode, MainActivity.StabilizationMode currentStabMode, 
                            boolean autoFocus, boolean manualFocusActive, boolean flashOn,
                            int wbMode, boolean proPanelVisible, int currentISO, long currentShutterNs,
                            float focusDistance, int kelvinValue) {
        
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(context);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();

                // ── Preview Setup ──
                Preview.Builder previewBuilder = new Preview.Builder();
                Camera2Interop.Extender<Preview> previewExtender = new Camera2Interop.Extender<>(previewBuilder);
                applyCamera2Options(previewExtender);

                Preview preview = previewBuilder.build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                // ── Video Capture Setup ──
                int fps = getFPS(currentMode);
                Recorder.Builder recorderBuilder = new Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(getQuality(currentMode)))
                        .setTargetVideoEncodingBitRate(TARGET_VIDEO_BITRATE);

                VideoCapture.Builder<Recorder> videoCaptureBuilder =
                        new VideoCapture.Builder<>(recorderBuilder.build());

                if (currentStabMode != MainActivity.StabilizationMode.OFF) {
                    videoCaptureBuilder.setVideoStabilizationEnabled(true);
                }

                Camera2Interop.Extender<VideoCapture<Recorder>> videoExtender =
                        new Camera2Interop.Extender<>(videoCaptureBuilder);
                applyCamera2Options(videoExtender);

                Range<Integer> fpsRange = fps > 60
                        ? new Range<>(30, fps)
                        : new Range<>(fps, fps);
                videoExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange);

                VideoCapture<Recorder> videoCapture = videoCaptureBuilder.build();

                // ── Image Capture Setup (for Time-lapse & Photo captures) ──
                ImageCapture.Builder imageCaptureBuilder = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY);
                Camera2Interop.Extender<ImageCapture> imageExtender = new Camera2Interop.Extender<>(imageCaptureBuilder);
                applyCamera2Options(imageExtender);
                this.imageCapture = imageCaptureBuilder.build();

                // ── Image Analysis Setup ──
                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();

                faceDetectionAnalyzer.setUiComponents((FaceOverlayView) previewView.getRootView().findViewById(R.id.faceOverlay), previewView);
                faceDetectionAnalyzer.setAutoFocusEnabled(autoFocus);
                faceDetectionAnalyzer.setManualFocusActive(manualFocusActive);
                faceDetectionAnalyzer.setFrontCamera(isFrontCamera);

                imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    if (timeLapseManager != null) {
                        timeLapseManager.processImageForLuma(imageProxy);
                    }
                    faceDetectionAnalyzer.analyze(imageProxy);
                });

                CameraSelector cameraSelector = isFrontCamera
                        ? CameraSelector.DEFAULT_FRONT_CAMERA
                        : CameraSelector.DEFAULT_BACK_CAMERA;

                cameraProvider.unbindAll();
                Camera camera = cameraProvider.bindToLifecycle(
                        lifecycleOwner, cameraSelector, preview, videoCapture, imageAnalysis, this.imageCapture);
                
                this.cameraControl = camera.getCameraControl();
                this.cameraInfo = camera.getCameraInfo();
                
                faceDetectionAnalyzer.setCameraControl(cameraControl);
                cameraControl.enableTorch(flashOn);

                updateCameraDynamicOptions(wbMode, proPanelVisible, currentISO, currentShutterNs, focusDistance, kelvinValue);

                if (callbacks != null) {
                    callbacks.onCameraReady(cameraControl, cameraInfo, videoCapture, this.imageCapture);
                }

            } catch (Exception e) {
                if (callbacks != null) {
                    callbacks.onCameraError(e);
                }
            }
        }, ContextCompat.getMainExecutor(context));
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    private void applyCamera2Options(Camera2Interop.Extender<?> extender) {
        extender.setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF);
        extender.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL);
        extender.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY);
        extender.setCaptureRequestOption(CaptureRequest.SHADING_MODE, CaptureRequest.SHADING_MODE_HIGH_QUALITY);
        extender.setCaptureRequestOption(CaptureRequest.HOT_PIXEL_MODE, CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY);
        extender.setCaptureRequestOption(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_HIGH_QUALITY);
        applyStabilization(extender);
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    private void applyStabilization(Camera2Interop.Extender<?> extender) {
        // Handled by CameraX native API in startCamera()
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void updateCameraDynamicOptions(int wbMode, boolean proPanelVisible, int currentISO, long currentShutterNs, float focusDistance, int kelvinValue) {
        if (cameraControl == null) return;

        Camera2CameraControl camera2CameraControl = Camera2CameraControl.from(cameraControl);
        CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();

        // White Balance Kelvin vs Preset selection
        if (wbMode == 4) { // Custom Kelvin mode
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF);
            builder.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX);
            
            // Map Kelvin value (2000K to 8000K) to custom RGB channel gains
            float rGain = 1.0f + 1.5f * (1.0f - (kelvinValue - 2000) / 6000.0f);
            float bGain = 1.0f + 1.5f * ((kelvinValue - 2000) / 6000.0f);
            float gGain = 1.0f;
            
            RggbChannelVector gains = new RggbChannelVector(rGain, gGain, gGain, bGain);
            builder.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_GAINS, gains);
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, getWBMode(wbMode));
        }

        // Manual Exposure
        if (proPanelVisible) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, currentISO);
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, currentShutterNs);
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        }

        // Manual Focus Distance Slider
        if (focusDistance >= 0.0f) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
            builder.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance);
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        }

        camera2CameraControl.setCaptureRequestOptions(builder.build());
    }

    private int getWBMode(int mode) {
        switch (mode) {
            case 1: return CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT;
            case 2: return CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT;
            case 3: return CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT;
            default: return CaptureRequest.CONTROL_AWB_MODE_AUTO;
        }
    }

    public void tapToFocus(float x, float y) {
        if (cameraControl == null) return;
        MeteringPointFactory factory = previewView.getMeteringPointFactory();
        MeteringPoint point = factory.createPoint(x, y);
        FocusMeteringAction action = new FocusMeteringAction.Builder(point).build();
        cameraControl.startFocusAndMetering(action);
    }

    public void lockFocusAt(float x, float y) {
        if (cameraControl == null) return;
        MeteringPointFactory factory = previewView.getMeteringPointFactory();
        MeteringPoint point = factory.createPoint(x, y);
        FocusMeteringAction action = new FocusMeteringAction.Builder(point).disableAutoCancel().build();
        cameraControl.startFocusAndMetering(action);
    }

    public void takePicture(File file, ImageCapture.OnImageSavedCallback callback) {
        if (imageCapture == null) {
            callback.onError(new ImageCaptureException(ImageCapture.ERROR_CAMERA_CLOSED, "ImageCapture not bound", null));
            return;
        }
        ImageCapture.OutputFileOptions outputOptions = new ImageCapture.OutputFileOptions.Builder(file).build();
        imageCapture.takePicture(outputOptions, cameraExecutor, callback);
    }

    public float getCurrentZoom() {
        return currentZoom;
    }

    public void setCurrentZoom(float zoom) {
        this.currentZoom = zoom;
        if (cameraControl != null) {
            cameraControl.setZoomRatio(zoom);
        }
    }
}
