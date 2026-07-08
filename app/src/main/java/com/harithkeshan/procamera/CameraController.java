package com.harithkeshan.procamera;

import android.content.Context;
import android.hardware.camera2.CaptureRequest;
import android.util.Range;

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

    private static final int TARGET_VIDEO_BITRATE = 35_000_000;
    public static final float MIN_ZOOM = 1.0f;
    public static final float MAX_ZOOM = 8.0f;
    
    private float currentZoom = MIN_ZOOM;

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
        return currentMode < 3 ? Quality.FHD : Quality.HD;
    }

    public int getFPS(int currentMode) {
        switch (currentMode) {
            case 1: return 24;
            case 2: case 4: return 60;
            case 5: return 120;
            default: return 30;
        }
    }

    @OptIn(markerClass = {ExperimentalCamera2Interop.class, ExperimentalGetImage.class})
    public void startCamera(boolean isFrontCamera, int currentMode, MainActivity.StabilizationMode currentStabMode, 
                            boolean autoFocus, boolean manualFocusActive, boolean flashOn,
                            int wbMode, boolean proPanelVisible, int currentISO, long currentShutterNs) {
        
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

                // ── Image Capture Setup (for Time-lapse) ──
                ImageCapture.Builder imageCaptureBuilder = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY);
                Camera2Interop.Extender<ImageCapture> imageExtender = new Camera2Interop.Extender<>(imageCaptureBuilder);
                applyCamera2Options(imageExtender);
                ImageCapture imageCapture = imageCaptureBuilder.build();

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
                        lifecycleOwner, cameraSelector, preview, videoCapture, imageAnalysis, imageCapture);
                
                this.cameraControl = camera.getCameraControl();
                this.cameraInfo = camera.getCameraInfo();
                
                faceDetectionAnalyzer.setCameraControl(cameraControl);
                cameraControl.enableTorch(flashOn);

                updateCameraDynamicOptions(wbMode, proPanelVisible, currentISO, currentShutterNs);

                if (callbacks != null) {
                    callbacks.onCameraReady(cameraControl, cameraInfo, videoCapture, imageCapture);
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
    public void updateCameraDynamicOptions(int wbMode, boolean proPanelVisible, int currentISO, long currentShutterNs) {
        if (cameraControl == null) return;

        Camera2CameraControl camera2CameraControl = Camera2CameraControl.from(cameraControl);
        CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();

        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, getWBMode(wbMode));

        if (proPanelVisible) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, currentISO);
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, currentShutterNs);
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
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

