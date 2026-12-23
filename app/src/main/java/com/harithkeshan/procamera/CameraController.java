package com.harithkeshan.procamera;

import com.harithkeshan.procamera.R;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Surface;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.RggbChannelVector;
import android.util.Log;
import android.util.Pair;
import android.util.Range;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.camera2.interop.Camera2CameraControl;
import androidx.camera.camera2.interop.Camera2CameraInfo;
import androidx.camera.camera2.interop.Camera2Interop;
import androidx.camera.camera2.interop.CaptureRequestOptions;
import androidx.camera.camera2.interop.ExperimentalCamera2Interop;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraControl;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.DynamicRange;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.MeteringPoint;
import androidx.camera.core.MeteringPointFactory;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.FallbackStrategy;
import androidx.camera.core.ImageCaptureCapabilities;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.VideoCapture;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;

public class CameraController {

    public enum LensType {
        ULTRA_WIDE,
        MAIN,
        TELEPHOTO
    }

    public enum NoiseReductionMode {
        MINIMAL,
        FAST,
        HIGH_QUALITY
    }

    public enum EdgeMode {
        CINEMATIC_SOFT,
        NATURAL,
        SHARP
    }

    public enum AntibandingMode {
        AUTO,
        HZ_50,
        HZ_60,
        OFF
    }

    public enum StabilizationMode {
        OFF,
        OIS,
        EIS,
        STEADY,
        ULTRA
    }

    public enum VideoCodec {
        H264,   // AVC — maximum compatibility
        HEVC    // H.265 — better compression, required for 10-bit
    }

    public enum VideoBitratePreset {
        STANDARD(25_000_000),    // 25 Mbps
        HIGH(50_000_000),        // 50 Mbps
        CINEMA_PRO(100_000_000); // 100 Mbps

        public final int bitsPerSecond;
        VideoBitratePreset(int bps) { this.bitsPerSecond = bps; }
    }

    public enum PhotoFormat {
        JPEG,
        RAW,
        RAW_JPEG
    }

    public static class LensInfo {
        public final LensType type;
        public final String cameraId;
        public final CameraSelector cameraSelector;
        public final float focalLength;
        public final float baseZoom;

        public LensInfo(LensType type, String cameraId, CameraSelector cameraSelector, float focalLength, float baseZoom) {
            this.type = type;
            this.cameraId = cameraId;
            this.cameraSelector = cameraSelector;
            this.focalLength = focalLength;
            this.baseZoom = baseZoom;
        }
    }

    public interface Callbacks {
        void onCameraReady(CameraControl cameraControl, CameraInfo cameraInfo, VideoCapture<Recorder> videoCapture, ImageCapture imageCapture);
        void onCameraError(Exception e);
        default void onLensesDiscovered(List<LensInfo> lenses, boolean hasUltraWide, boolean hasTelephoto) {}
        default void onCapabilitiesUpdated(DeviceCapabilityManager capabilities) {}
    }

    private final Context context;
    private final LifecycleOwner lifecycleOwner;
    private final PreviewView previewView;
    private final FaceDetectionAnalyzer faceDetectionAnalyzer;
    private final TimeLapseManager timeLapseManager;
    private final ExecutorService cameraExecutor;
    private final Callbacks callbacks;
    private final DeviceCapabilityManager capabilityManager = new DeviceCapabilityManager();
    private CinematicBokehProcessor bokehProcessor;
    private final FocusPeakingProcessor focusPeakingProcessor = new FocusPeakingProcessor();
    private final ZebraStripesProcessor zebraStripesProcessor = new ZebraStripesProcessor();
    private final ExposureScopesProcessor exposureScopesProcessor = new ExposureScopesProcessor();

    private CameraControl cameraControl;
    private CameraInfo cameraInfo;
    private ImageCapture imageCapture;
    private VideoCapture<Recorder> currentVideoCapture;
    private ImageAnalysis currentImageAnalysis;
    private int currentTargetRotation = Surface.ROTATION_0;
    private int currentFlashMode = ImageCapture.FLASH_MODE_AUTO;
    private boolean isTorchActive = false;
    private boolean isFrontCamera = false;

    // Video Encoding Configuration (set from Deep Settings)
    private VideoCodec videoCodec = VideoCodec.H264;
    private VideoBitratePreset bitratePreset = VideoBitratePreset.STANDARD;
    private boolean isHdr10Bit = false;

    // Photo Format Configuration (JPEG, RAW, RAW_JPEG)
    private PhotoFormat photoFormat = PhotoFormat.JPEG;
    
    private final List<LensInfo> availableLenses = new ArrayList<>();
    private LensType currentLensType = LensType.MAIN;
    private boolean lensesDiscovered = false;
    private boolean logicalUltraWideSupported = false;
    private float minAllowedZoom = 0.5f;
    private float maxAllowedZoom = 8.0f;
    private float currentZoom = 1.0f; // User-facing zoom level (0.5x, 1.0x, 2.0x, etc.)

    // Pro Camera Dynamic Controls
    private boolean isIsoAuto = true;
    private int manualIso = 100;
    private boolean isShutterAuto = true;
    private long manualShutterNs = 20_000_000L; // 1/50s
    private boolean isWbAuto = true;
    private int manualKelvin = 5500;
    private boolean isFocusAuto = true;
    private float manualFocusDistance = 0.0f;
    private float maxFocusDistanceDiopters = 10.0f;
    private int exposureCompensationIndex = 0;

    public CameraController(Context context, LifecycleOwner lifecycleOwner, PreviewView previewView, 
                            FaceDetectionAnalyzer faceDetectionAnalyzer, TimeLapseManager timeLapseManager,
                            ExecutorService cameraExecutor, Callbacks callbacks) {
        this.context = context;
        this.lifecycleOwner = lifecycleOwner;
        this.previewView = previewView;
        if (this.previewView != null) {
            this.previewView.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        }
        this.faceDetectionAnalyzer = faceDetectionAnalyzer;
        this.timeLapseManager = timeLapseManager;
        this.cameraExecutor = cameraExecutor;
        this.callbacks = callbacks;
    }

    private boolean isCinemaMode = false;
    private CinematicSurfaceProcessor surfaceProcessor;
    private CinematicCameraEffect cinematicCameraEffect;

    public void setCinemaMode(boolean cinemaMode) {
        this.isCinemaMode = cinemaMode;
        if (cinemaMode) {
            initCinematicEffect();
        }
    }

    public boolean isCinemaMode() {
        return this.isCinemaMode;
    }

    private FilmSimulationProfile.ProfileType currentFilmProfile = FilmSimulationProfile.ProfileType.NATURAL;
    private float currentLutIntensity = 1.0f;

    private synchronized void initCinematicEffect() {
        if (surfaceProcessor == null) {
            surfaceProcessor = new CinematicSurfaceProcessor();
            cinematicCameraEffect = new CinematicCameraEffect(
                    androidx.camera.core.CameraEffect.PREVIEW | androidx.camera.core.CameraEffect.VIDEO_CAPTURE,
                    surfaceProcessor.getGlExecutor(),
                    surfaceProcessor,
                    throwable -> android.util.Log.e("CameraController", "CameraEffect Error: " + throwable.getMessage())
            );
            if (bokehProcessor != null) {
                bokehProcessor.setSurfaceProcessor(surfaceProcessor);
            }
            applyFilmProfileToSurfaceProcessor();
        }
    }

    public void setFilmProfile(FilmSimulationProfile.ProfileType profile, float intensity) {
        this.currentFilmProfile = (profile != null) ? profile : FilmSimulationProfile.ProfileType.NATURAL;
        this.currentLutIntensity = Math.max(0.0f, Math.min(1.0f, intensity));
        initCinematicEffect();
        applyFilmProfileToSurfaceProcessor();
    }

    public FilmSimulationProfile.ProfileType getFilmProfile() {
        return currentFilmProfile;
    }

    public float getLutIntensity() {
        return currentLutIntensity;
    }

    private void applyFilmProfileToSurfaceProcessor() {
        if (surfaceProcessor == null) return;
        if (currentFilmProfile == FilmSimulationProfile.ProfileType.NATURAL || currentLutIntensity <= 0.001f) {
            surfaceProcessor.setLut(null, 0.0f);
        } else {
            cameraExecutor.execute(() -> {
                LutCubeParser.LutData lutData = FilmSimulationProfile.getLutData(context, currentFilmProfile);
                if (lutData != null) {
                    surfaceProcessor.setLut(lutData, currentLutIntensity);
                    Log.d("CameraController", "Applied LUT to surface processor: " + currentFilmProfile + " (" + lutData.size + "^3)");
                } else {
                    Log.e("CameraController", "Failed to load LUT data for " + currentFilmProfile);
                }
            });
        }
    }

    public CinematicSurfaceProcessor getCinematicSurfaceProcessor() {
        return surfaceProcessor;
    }

    public void setBokehProcessor(CinematicBokehProcessor bokehProcessor) {
        this.bokehProcessor = bokehProcessor;
        if (this.bokehProcessor != null && this.surfaceProcessor != null) {
            this.bokehProcessor.setSurfaceProcessor(this.surfaceProcessor);
        }
    }

    public void setCinematicBokehProcessor(CinematicBokehProcessor bokehProcessor) {
        this.bokehProcessor = bokehProcessor;
        if (this.bokehProcessor != null && this.surfaceProcessor != null) {
            this.bokehProcessor.setSurfaceProcessor(this.surfaceProcessor);
        }
    }

    public void setFocusPeakingOverlay(FocusPeakingOverlayView overlay) {
        this.focusPeakingProcessor.setOverlayView(overlay);
    }

    public FocusPeakingProcessor getFocusPeakingProcessor() {
        return focusPeakingProcessor;
    }

    public void setZebraStripesOverlay(ZebraStripesOverlayView overlay) {
        this.zebraStripesProcessor.setOverlayView(overlay);
    }

    public ZebraStripesProcessor getZebraStripesProcessor() {
        return zebraStripesProcessor;
    }

    public ExposureScopesProcessor getExposureScopesProcessor() {
        return exposureScopesProcessor;
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    private void discoverBackCameras(ProcessCameraProvider cameraProvider) {
        if (lensesDiscovered) return;
        
        availableLenses.clear();
        List<CameraInfo> cameraInfos = cameraProvider.getAvailableCameraInfos();
        List<Pair<CameraInfo, Float>> backCameras = new ArrayList<>();

        for (CameraInfo info : cameraInfos) {
            try {
                Camera2CameraInfo c2Info = Camera2CameraInfo.from(info);
                Integer facing = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    float[] focalLengths = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                    float focal = (focalLengths != null && focalLengths.length > 0) ? focalLengths[0] : 4.5f;
                    backCameras.add(new Pair<>(info, focal));
                }
            } catch (Exception ignored) {}
        }

        // Sort cameras by focal length ascending
        Collections.sort(backCameras, (a, b) -> Float.compare(a.second, b.second));

        // Check if default back camera supports wide zoom (e.g. minZoom <= 0.6f)
        float defaultMinZoom = 1.0f;
        float defaultMaxZoom = 8.0f;
        try {
            for (CameraInfo info : cameraInfos) {
                if (CameraSelector.DEFAULT_BACK_CAMERA.filter(Collections.singletonList(info)).size() > 0) {
                    if (info.getZoomState().getValue() != null) {
                        defaultMinZoom = info.getZoomState().getValue().getMinZoomRatio();
                        defaultMaxZoom = info.getZoomState().getValue().getMaxZoomRatio();
                    }
                    break;
                }
            }
        } catch (Exception ignored) {}

        if (defaultMinZoom <= 0.6f) {
            logicalUltraWideSupported = true;
        }

        if (backCameras.size() >= 3) {
            // 0: ULTRA_WIDE, 1: MAIN, 2: TELEPHOTO
            String id0 = Camera2CameraInfo.from(backCameras.get(0).first).getCameraId();
            String id1 = Camera2CameraInfo.from(backCameras.get(1).first).getCameraId();
            String id2 = Camera2CameraInfo.from(backCameras.get(2).first).getCameraId();

            availableLenses.add(new LensInfo(LensType.ULTRA_WIDE, id0, createSelectorForCameraId(id0), backCameras.get(0).second, 0.5f));
            availableLenses.add(new LensInfo(LensType.MAIN, id1, createSelectorForCameraId(id1), backCameras.get(1).second, 1.0f));
            availableLenses.add(new LensInfo(LensType.TELEPHOTO, id2, createSelectorForCameraId(id2), backCameras.get(2).second, 2.0f));
            minAllowedZoom = 0.5f;
            maxAllowedZoom = Math.max(8.0f, defaultMaxZoom);
        } else if (backCameras.size() == 2) {
            float f0 = backCameras.get(0).second;
            float f1 = backCameras.get(1).second;
            String id0 = Camera2CameraInfo.from(backCameras.get(0).first).getCameraId();
            String id1 = Camera2CameraInfo.from(backCameras.get(1).first).getCameraId();

            if (f0 < 3.8f || (f1 / Math.max(0.1f, f0)) > 1.35f) {
                // First is Ultra-Wide, Second is Main
                availableLenses.add(new LensInfo(LensType.ULTRA_WIDE, id0, createSelectorForCameraId(id0), f0, 0.5f));
                availableLenses.add(new LensInfo(LensType.MAIN, id1, createSelectorForCameraId(id1), f1, 1.0f));
                minAllowedZoom = 0.5f;
            } else {
                // First is Main, Second is Telephoto
                availableLenses.add(new LensInfo(LensType.MAIN, id0, createSelectorForCameraId(id0), f0, 1.0f));
                availableLenses.add(new LensInfo(LensType.TELEPHOTO, id1, createSelectorForCameraId(id1), f1, 2.0f));
                minAllowedZoom = logicalUltraWideSupported ? 0.5f : 1.0f;
            }
            maxAllowedZoom = Math.max(8.0f, defaultMaxZoom);
        } else {
            // Single back camera or logical multi-camera
            String camId = !backCameras.isEmpty() ? Camera2CameraInfo.from(backCameras.get(0).first).getCameraId() : "0";
            float focal = !backCameras.isEmpty() ? backCameras.get(0).second : 4.5f;
            availableLenses.add(new LensInfo(LensType.MAIN, camId, CameraSelector.DEFAULT_BACK_CAMERA, focal, 1.0f));
            minAllowedZoom = (logicalUltraWideSupported || defaultMinZoom <= 0.6f) ? 0.5f : 1.0f;
            maxAllowedZoom = Math.max(8.0f, defaultMaxZoom);
        }

        lensesDiscovered = true;

        if (callbacks != null) {
            callbacks.onLensesDiscovered(availableLenses, hasUltraWide(), hasLens(LensType.TELEPHOTO));
        }
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    private CameraSelector createSelectorForCameraId(String targetCameraId) {
        return new CameraSelector.Builder()
                .addCameraFilter(cameraInfos -> {
                    List<CameraInfo> result = new ArrayList<>();
                    for (CameraInfo info : cameraInfos) {
                        try {
                            Camera2CameraInfo c2Info = Camera2CameraInfo.from(info);
                            if (targetCameraId.equals(c2Info.getCameraId())) {
                                result.add(info);
                            }
                        } catch (Exception ignored) {}
                    }
                    return result;
                })
                .build();
    }

    public LensInfo getLensInfo(LensType type) {
        for (LensInfo lens : availableLenses) {
            if (lens.type == type) return lens;
        }
        return null;
    }

    public boolean hasLens(LensType type) {
        return getLensInfo(type) != null;
    }

    public boolean hasUltraWide() {
        return hasLens(LensType.ULTRA_WIDE) || logicalUltraWideSupported;
    }

    public LensType getCurrentLensType() {
        return currentLensType;
    }

    public void setCurrentLensType(LensType type) {
        this.currentLensType = type;
    }

    public float getMinZoom() {
        return minAllowedZoom;
    }

    public float getMaxZoom() {
        return maxAllowedZoom;
    }

    public LensType mapUserZoomToLensType(float userZoom) {
        if (userZoom < 0.75f) {
            return hasLens(LensType.ULTRA_WIDE) ? LensType.ULTRA_WIDE : LensType.MAIN;
        } else if (userZoom >= 2.0f && hasLens(LensType.TELEPHOTO)) {
            return LensType.TELEPHOTO;
        } else {
            return LensType.MAIN;
        }
    }

    public float mapUserZoomToInternalZoom(float userZoom) {
        if (logicalUltraWideSupported) {
            return userZoom;
        }
        if (currentLensType == LensType.ULTRA_WIDE) {
            return Math.max(1.0f, userZoom / 0.5f);
        } else if (currentLensType == LensType.TELEPHOTO) {
            LensInfo tele = getLensInfo(LensType.TELEPHOTO);
            float base = (tele != null && tele.baseZoom > 0f) ? tele.baseZoom : 2.0f;
            return Math.max(1.0f, userZoom / base);
        } else {
            // MAIN lens
            return userZoom;
        }
    }

    public boolean isLogicalMultiCamera() {
        return logicalUltraWideSupported;
    }

    public boolean needsLensSwitch(float targetUserZoom) {
        // If device has a logical multi-camera (like Google Pixel, Samsung Galaxy),
        // zoom ratio 0.5x - 8.0x switches physical lenses automatically via hardware HAL
        // without needing to restart/rebind the camera pipeline.
        if (logicalUltraWideSupported) {
            return false;
        }
        LensType targetType = mapUserZoomToLensType(targetUserZoom);
        return targetType != currentLensType;
    }

    public float getCurrentLensMinUserZoom() {
        if (logicalUltraWideSupported) {
            return minAllowedZoom;
        }
        if (currentLensType == LensType.ULTRA_WIDE) {
            return 0.5f;
        } else if (currentLensType == LensType.TELEPHOTO) {
            LensInfo tele = getLensInfo(LensType.TELEPHOTO);
            return (tele != null) ? tele.baseZoom : 2.0f;
        } else {
            return 1.0f;
        }
    }

    public float getCurrentLensMaxUserZoom() {
        if (logicalUltraWideSupported) {
            return maxAllowedZoom;
        }
        if (currentLensType == LensType.ULTRA_WIDE) {
            return 0.99f;
        } else if (currentLensType == LensType.TELEPHOTO) {
            return maxAllowedZoom;
        } else {
            return hasLens(LensType.TELEPHOTO) ? 1.99f : maxAllowedZoom;
        }
    }

    @OptIn(markerClass = {ExperimentalCamera2Interop.class, ExperimentalGetImage.class})
    public void startCamera(boolean isFrontCamera, Quality targetQuality, int targetFps, boolean isPhotoMode, StabilizationMode currentStabMode, 
                            boolean autoFocus, boolean manualFocusActive, boolean flashOn,
                            int wbMode, boolean proPanelVisible, int currentISO, long currentShutterNs,
                            float focusDistance, int kelvinValue) {
        this.isFrontCamera = isFrontCamera;
        this.currentStabilizationMode = currentStabMode;
        
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(context);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();

                // Discover available back cameras if not done yet
                discoverBackCameras(cameraProvider);

                // ── Common Target FPS & Camera Selector ──
                int fps = targetFps > 0 ? targetFps : 30;

                CameraSelector cameraSelector;
                if (isFrontCamera) {
                    cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA;
                } else if (logicalUltraWideSupported) {
                    cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;
                } else {
                    LensInfo activeLens = getLensInfo(currentLensType);
                    if (activeLens != null && activeLens.cameraSelector != null) {
                        cameraSelector = activeLens.cameraSelector;
                    } else {
                        cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;
                    }
                }

                Range<Integer> targetFpsRange = (!isFrontCamera)
                        ? getBestFpsRange(cameraProvider, cameraSelector, fps)
                        : null;

                // ── Preview Setup ──
                Preview.Builder previewBuilder = new Preview.Builder();
                if (previewView != null && previewView.getDisplay() != null) {
                    try {
                        previewBuilder.setTargetRotation(previewView.getDisplay().getRotation());
                    } catch (Exception ignored) {}
                }
                Camera2Interop.Extender<Preview> previewExtender = new Camera2Interop.Extender<>(previewBuilder);
                applyCamera2Options(previewExtender);

                if (currentStabMode != StabilizationMode.OFF) {
                    try {
                        if (currentStabMode == StabilizationMode.OIS) {
                            previewExtender.setCaptureRequestOption(
                                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                            );
                            if (!isFrontCamera && capabilityManager != null && capabilityManager.supportsOIS()) {
                                previewExtender.setCaptureRequestOption(
                                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                                );
                            }
                        } else if (currentStabMode == StabilizationMode.EIS) {
                            int eisMode = (capabilityManager != null && capabilityManager.supportsPreviewEIS())
                                    ? (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                            ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                                            : 2)
                                    : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON;
                            if (capabilityManager == null || capabilityManager.supportsEIS()) {
                                previewExtender.setCaptureRequestOption(
                                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                        eisMode
                                );
                            }
                            previewExtender.setCaptureRequestOption(
                                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                            );
                        } else {
                            int eisMode = (capabilityManager != null && capabilityManager.supportsPreviewEIS())
                                    ? (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                            ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                                            : 2)
                                    : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON;
                            if (capabilityManager == null || capabilityManager.supportsEIS()) {
                                previewExtender.setCaptureRequestOption(
                                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                        eisMode
                                );
                            }
                            if (!isFrontCamera && capabilityManager != null && capabilityManager.supportsOIS()) {
                                previewExtender.setCaptureRequestOption(
                                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                                );
                            }
                        }
                    } catch (Exception ignored) {}
                }

                if (!isFrontCamera && targetFpsRange != null) {
                    try {
                        previewExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, targetFpsRange);
                    } catch (Exception ignored) {}
                }

                Preview preview = previewBuilder.build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                // ── Video Capture Setup ──
                Quality baseQuality = (targetQuality != null) ? targetQuality : Quality.FHD;
                QualitySelector qualitySelector = QualitySelector.from(baseQuality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD));

                Recorder.Builder recorderBuilder = new Recorder.Builder()
                        .setQualitySelector(qualitySelector)
                        .setTargetVideoEncodingBitRate(bitratePreset.bitsPerSecond);

                VideoCapture.Builder<Recorder> videoCaptureBuilder =
                        new VideoCapture.Builder<>(recorderBuilder.build());

                // Apply HDR / 10-bit Dynamic Range (forces HEVC encoder on supported devices)
                if (isHdr10Bit && !isFrontCamera) {
                    try {
                        videoCaptureBuilder.setDynamicRange(DynamicRange.HLG_10_BIT);
                        Log.d("CameraController", "10-bit HLG HDR enabled (HEVC)");
                        // ImageAnalysis always provides 8-bit YUV, but in 10-bit mode the capture
                        // session is configured for a 10-bit pipeline.  Some HALs do still deliver
                        // 8-bit analysis frames, but others silently drop them or provide garbage.
                        // We surface a clear message so the user understands the limitation.
                        exposureScopesProcessor.setUnavailable("Not available\nin 10-bit mode");
                    } catch (Exception e) {
                        Log.w("CameraController", "HLG 10-bit not supported, falling back to SDR", e);
                        this.isHdr10Bit = false;
                        exposureScopesProcessor.clearUnavailable();
                    }
                } else if (videoCodec == VideoCodec.HEVC && !isHdr10Bit) {
                    try {
                        videoCaptureBuilder.setDynamicRange(DynamicRange.SDR);
                    } catch (Exception ignored) {}
                    exposureScopesProcessor.clearUnavailable();
                } else {
                    exposureScopesProcessor.clearUnavailable();
                }

                if (currentStabMode != StabilizationMode.OFF && currentStabMode != StabilizationMode.OIS) {
                    try {
                        if (capabilityManager == null || capabilityManager.supportsEIS()) {
                            videoCaptureBuilder.setVideoStabilizationEnabled(true);
                        }
                    } catch (Exception ignored) {}
                }

                Camera2Interop.Extender<VideoCapture<Recorder>> videoExtender =
                        new Camera2Interop.Extender<>(videoCaptureBuilder);
                applyCamera2Options(videoExtender);

                if (currentStabMode != StabilizationMode.OFF) {
                    try {
                        if (currentStabMode == StabilizationMode.OIS) {
                            videoExtender.setCaptureRequestOption(
                                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                            );
                            if (!isFrontCamera && capabilityManager != null && capabilityManager.supportsOIS()) {
                                videoExtender.setCaptureRequestOption(
                                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                                );
                            }
                        } else if (currentStabMode == StabilizationMode.EIS) {
                            int eisMode = (capabilityManager != null && capabilityManager.supportsPreviewEIS())
                                    ? (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                            ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                                            : 2)
                                    : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON;
                            if (capabilityManager == null || capabilityManager.supportsEIS()) {
                                videoExtender.setCaptureRequestOption(
                                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                        eisMode
                                );
                            }
                            videoExtender.setCaptureRequestOption(
                                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                            );
                        } else {
                            int eisMode = (capabilityManager != null && capabilityManager.supportsPreviewEIS())
                                    ? (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                            ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                                            : 2)
                                    : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON;
                            if (capabilityManager == null || capabilityManager.supportsEIS()) {
                                videoExtender.setCaptureRequestOption(
                                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                                        eisMode
                                );
                            }
                            if (!isFrontCamera && capabilityManager != null && capabilityManager.supportsOIS()) {
                                videoExtender.setCaptureRequestOption(
                                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                                );
                            }
                        }
                    } catch (Exception ignored) {}
                }

                if (!isFrontCamera && targetFpsRange != null) {
                    try {
                        videoExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, targetFpsRange);
                    } catch (Exception ignored) {}
                }

                if (videoCodec == VideoCodec.HEVC && !isHdr10Bit && !isFrontCamera) {
                    try {
                        videoExtender.setCaptureRequestOption(
                                CaptureRequest.CONTROL_CAPTURE_INTENT,
                                CaptureRequest.CONTROL_CAPTURE_INTENT_VIDEO_RECORD
                        );
                    } catch (Exception ignored) {}
                }

                videoCaptureBuilder.setTargetRotation(currentTargetRotation);
                VideoCapture<Recorder> videoCapture = videoCaptureBuilder.build();
                this.currentVideoCapture = videoCapture;

                // ── Image Capture Setup (for Time-lapse & Photo captures) ──
                ImageCapture.Builder imageCaptureBuilder = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .setTargetRotation(currentTargetRotation)
                        .setFlashMode(currentFlashMode);

                if (isPhotoMode && !isFrontCamera) {
                    try {
                        CameraInfo selInfo = cameraProvider.getCameraInfo(cameraSelector);
                        ImageCaptureCapabilities caps = ImageCapture.getImageCaptureCapabilities(selInfo);
                        Set<Integer> supportedFormats = caps.getSupportedOutputFormats();
                        if (photoFormat == PhotoFormat.RAW && supportedFormats.contains(ImageCapture.OUTPUT_FORMAT_RAW)) {
                            imageCaptureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW);
                            Log.d("CameraController", "Configured ImageCapture with OUTPUT_FORMAT_RAW");
                        } else if (photoFormat == PhotoFormat.RAW_JPEG && supportedFormats.contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)) {
                            imageCaptureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW_JPEG);
                            Log.d("CameraController", "Configured ImageCapture with OUTPUT_FORMAT_RAW_JPEG");
                        } else {
                            imageCaptureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_JPEG);
                        }
                    } catch (Exception e) {
                        Log.w("CameraController", "Could not query ImageCaptureCapabilities, fallback to JPEG: " + e.getMessage());
                        imageCaptureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_JPEG);
                    }
                }

                Camera2Interop.Extender<ImageCapture> imageExtender = new Camera2Interop.Extender<>(imageCaptureBuilder);
                applyCamera2Options(imageExtender);
                this.imageCapture = imageCaptureBuilder.build();

                // ── Image Analysis Setup ──
                ImageAnalysis.Builder imageAnalysisBuilder = new ImageAnalysis.Builder()
                        .setTargetResolution(new android.util.Size(640, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setTargetRotation(currentTargetRotation);
                ImageAnalysis imageAnalysis = imageAnalysisBuilder.build();
                this.currentImageAnalysis = imageAnalysis;

                if (bokehProcessor != null) {
                    bokehProcessor.setFrontCamera(isFrontCamera);
                }
                if (focusPeakingProcessor != null) {
                    focusPeakingProcessor.setFrontCamera(isFrontCamera);
                }
                if (zebraStripesProcessor != null) {
                    zebraStripesProcessor.setFrontCamera(isFrontCamera);
                }
                if (faceDetectionAnalyzer != null) {
                    faceDetectionAnalyzer.setFrontCamera(isFrontCamera);
                }
                if (surfaceProcessor != null) {
                    surfaceProcessor.setFrontCamera(isFrontCamera);
                }

                if (fps <= 60) {
                    imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
                        if (timeLapseManager != null) {
                            timeLapseManager.processImageForLuma(imageProxy);
                        }
                        if (bokehProcessor != null && bokehProcessor.isBokehActive()) {
                            bokehProcessor.processImage(imageProxy);
                        }
                        if (focusPeakingProcessor != null && focusPeakingProcessor.isPeakingActive()) {
                            focusPeakingProcessor.processImage(imageProxy);
                        }
                        if (zebraStripesProcessor != null && zebraStripesProcessor.isZebraActive()) {
                            zebraStripesProcessor.processImage(imageProxy);
                        }
                        if (exposureScopesProcessor != null && exposureScopesProcessor.isScopeActive()) {
                            exposureScopesProcessor.processImage(imageProxy);
                        }
                        faceDetectionAnalyzer.analyze(imageProxy);
                    });
                }

                boolean shouldUseEffect = (fps <= 60);
                if (shouldUseEffect) {
                    initCinematicEffect();
                }

                cameraProvider.unbindAll();
                Camera camera = null;
                try {
                    if (fps > 60) {
                        // High-speed / Slo-Mo mode: Camera2 HALs restrict high-framerate sessions to 2 streams (preview + video).
                        // Running CPU imageAnalysis at 120/240 FPS causes severe lag and session creation rejection.
                        camera = cameraProvider.bindToLifecycle(
                                lifecycleOwner, cameraSelector, preview, videoCapture);
                    } else {
                        androidx.camera.core.UseCaseGroup.Builder groupBuilder = new androidx.camera.core.UseCaseGroup.Builder()
                                .addUseCase(preview);
                        if (isPhotoMode) {
                            groupBuilder.addUseCase(this.imageCapture);
                        } else {
                            groupBuilder.addUseCase(videoCapture);
                        }
                        groupBuilder.addUseCase(imageAnalysis);
                        if (shouldUseEffect && cinematicCameraEffect != null) {
                            groupBuilder.addEffect(cinematicCameraEffect);
                        }
                        camera = cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, groupBuilder.build());
                    }
                } catch (Exception bindEx) {
                    Log.w("CameraController", "Tier 1 bind failed (3-stream / effect): " + bindEx.getMessage());
                    cameraProvider.unbindAll();
                    try {
                        if (fps > 60) {
                            camera = cameraProvider.bindToLifecycle(
                                    lifecycleOwner, cameraSelector, preview, videoCapture);
                        } else {
                            androidx.camera.core.UseCaseGroup.Builder groupBuilder = new androidx.camera.core.UseCaseGroup.Builder()
                                    .addUseCase(preview);
                            if (isPhotoMode) {
                                groupBuilder.addUseCase(this.imageCapture);
                            } else {
                                groupBuilder.addUseCase(videoCapture);
                            }
                            if (shouldUseEffect && cinematicCameraEffect != null) {
                                groupBuilder.addEffect(cinematicCameraEffect);
                            }
                            camera = cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, groupBuilder.build());
                        }
                    } catch (Exception t2Ex) {
                        Log.w("CameraController", "Tier 2 bind failed, falling back to pure native streams without effect: " + t2Ex.getMessage());
                        cameraProvider.unbindAll();
                        try {
                            if (isPhotoMode) {
                                camera = cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, this.imageCapture);
                            } else {
                                camera = cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, videoCapture);
                            }
                        } catch (Exception t3Ex) {
                            Log.w("CameraController", "Tier 3 bind failed, falling back to Preview baseline: " + t3Ex.getMessage());
                            cameraProvider.unbindAll();
                            camera = cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview);
                        }
                    }
                }
                
                if (camera == null) {
                    throw new IllegalStateException("Camera could not be bound");
                }
                this.cameraControl = camera.getCameraControl();
                this.cameraInfo = camera.getCameraInfo();
                
                // Observe actual zoom capabilities to detect logical ultra-wide dynamically
                if (!isFrontCamera) {
                    this.cameraInfo.getZoomState().observe(lifecycleOwner, zoomState -> {
                        if (zoomState != null) {
                            float actualMinZoom = zoomState.getMinZoomRatio();
                            float actualMaxZoom = zoomState.getMaxZoomRatio();
                            if (actualMinZoom <= 0.7f && !logicalUltraWideSupported) {
                                logicalUltraWideSupported = true;
                                minAllowedZoom = actualMinZoom;
                                maxAllowedZoom = Math.max(8.0f, actualMaxZoom);
                                if (callbacks != null) {
                                    callbacks.onLensesDiscovered(availableLenses, true, hasLens(LensType.TELEPHOTO));
                                }
                            }
                            maxAllowedZoom = Math.max(maxAllowedZoom, actualMaxZoom);
                        }
                    });
                }

                faceDetectionAnalyzer.setCameraControl(cameraControl);
                
                // Safely handle flash/torch
                if (!isFrontCamera && cameraInfo != null && cameraInfo.hasFlashUnit()) {
                    try {
                        cameraControl.enableTorch(isTorchActive || flashOn);
                    } catch (Exception ignored) {}
                }

                // Apply zoom ratio for the current lens safely clamped to supported bounds
                if (isFrontCamera) {
                    currentZoom = Math.max(1.0f, currentZoom);
                }
                float internalZoom = (logicalUltraWideSupported || isFrontCamera) ? currentZoom : mapUserZoomToInternalZoom(currentZoom);
                if (cameraInfo != null && cameraInfo.getZoomState().getValue() != null) {
                    float minZ = cameraInfo.getZoomState().getValue().getMinZoomRatio();
                    float maxZ = cameraInfo.getZoomState().getValue().getMaxZoomRatio();
                    internalZoom = Math.max(minZ, Math.min(internalZoom, maxZ));
                }
                try {
                    cameraControl.setZoomRatio(internalZoom);
                } catch (Exception ignored) {}

                setHdrMode(currentHdrMode);

                capabilityManager.updateCapabilities(this.cameraInfo, isFrontCamera, hasUltraWide(), hasLens(LensType.TELEPHOTO));
                float mfd = capabilityManager.getMinimumFocusDistance();
                if (mfd > 0.0f) {
                    maxFocusDistanceDiopters = mfd;
                } else {
                    try {
                        Camera2CameraInfo c2 = Camera2CameraInfo.from(this.cameraInfo);
                        Float mfdChar = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
                        if (mfdChar != null && mfdChar > 0.0f) {
                            maxFocusDistanceDiopters = mfdChar;
                        }
                    } catch (Exception ignored) {}
                }
                if (callbacks != null) {
                    callbacks.onCapabilitiesUpdated(capabilityManager);
                    callbacks.onCameraReady(cameraControl, cameraInfo, videoCapture, this.imageCapture);
                }
                applyProCameraSettings();

            } catch (Exception e) {
                if (callbacks != null) {
                    callbacks.onCameraError(e);
                }
            }
        }, ContextCompat.getMainExecutor(context));
    }

    public DeviceCapabilityManager getCapabilityManager() {
        return capabilityManager;
    }

    public void setTargetRotation(int rotation) {
        this.currentTargetRotation = rotation;
        if (this.imageCapture != null) {
            try {
                this.imageCapture.setTargetRotation(rotation);
            } catch (Exception ignored) {}
        }
        if (this.currentVideoCapture != null) {
            try {
                this.currentVideoCapture.setTargetRotation(rotation);
            } catch (Exception ignored) {}
        }
        if (this.currentImageAnalysis != null) {
            try {
                this.currentImageAnalysis.setTargetRotation(rotation);
            } catch (Exception ignored) {}
        }
    }

    public int getTargetRotation() {
        return currentTargetRotation;
    }

    public void setVideoCodec(VideoCodec codec) {
        this.videoCodec = codec;
    }

    public void setBitratePreset(VideoBitratePreset preset) {
        this.bitratePreset = preset;
    }

    public void setHdr10Bit(boolean enabled) {
        this.isHdr10Bit = enabled;
    }

    public VideoCodec getVideoCodec() { return videoCodec; }
    public VideoBitratePreset getBitratePreset() { return bitratePreset; }
    public boolean isHdr10Bit() { return isHdr10Bit; }

    public void setPhotoFormat(PhotoFormat format) {
        this.photoFormat = (format != null) ? format : PhotoFormat.JPEG;
    }

    public PhotoFormat getPhotoFormat() {
        return this.photoFormat;
    }

    private NoiseReductionMode noiseReductionMode = NoiseReductionMode.FAST;

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void setNoiseReductionMode(NoiseReductionMode mode) {
        this.noiseReductionMode = mode;
        if (cameraControl != null) {
            Camera2CameraControl camera2CameraControl = Camera2CameraControl.from(cameraControl);
            CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();
            int nrMode = CaptureRequest.NOISE_REDUCTION_MODE_FAST;
            if (noiseReductionMode == NoiseReductionMode.MINIMAL) {
                nrMode = CaptureRequest.NOISE_REDUCTION_MODE_OFF;
            } else if (noiseReductionMode == NoiseReductionMode.HIGH_QUALITY) {
                nrMode = CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY;
            }
            builder.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, nrMode);
            camera2CameraControl.addCaptureRequestOptions(builder.build());
        }
    }

    public NoiseReductionMode getNoiseReductionMode() {
        return this.noiseReductionMode;
    }

    private EdgeMode edgeMode = EdgeMode.CINEMATIC_SOFT;

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void setEdgeMode(EdgeMode mode) {
        this.edgeMode = mode;
        if (cameraControl != null) {
            Camera2CameraControl camera2CameraControl = Camera2CameraControl.from(cameraControl);
            CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();
            int em = CaptureRequest.EDGE_MODE_FAST;
            if (edgeMode == EdgeMode.CINEMATIC_SOFT) {
                em = CaptureRequest.EDGE_MODE_OFF;
            } else if (edgeMode == EdgeMode.SHARP) {
                em = CaptureRequest.EDGE_MODE_HIGH_QUALITY;
            }
            builder.setCaptureRequestOption(CaptureRequest.EDGE_MODE, em);
            camera2CameraControl.addCaptureRequestOptions(builder.build());
        }
    }

    public EdgeMode getEdgeMode() {
        return this.edgeMode;
    }

    private AntibandingMode antibandingMode = AntibandingMode.AUTO;

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void setAntibandingMode(AntibandingMode mode) {
        this.antibandingMode = mode;
        if (cameraControl != null) {
            Camera2CameraControl camera2CameraControl = Camera2CameraControl.from(cameraControl);
            CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();
            int ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO;
            if (antibandingMode == AntibandingMode.HZ_50) {
                ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ;
            } else if (antibandingMode == AntibandingMode.HZ_60) {
                ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ;
            } else if (antibandingMode == AntibandingMode.OFF) {
                ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_OFF;
            }
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, ab);
            camera2CameraControl.addCaptureRequestOptions(builder.build());
        }
    }

    public AntibandingMode getAntibandingMode() {
        return this.antibandingMode;
    }

    private StabilizationMode currentStabilizationMode = StabilizationMode.OFF;

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void setStabilizationMode(StabilizationMode mode) {
        this.currentStabilizationMode = mode;
        if (cameraControl != null) {
            Camera2CameraControl camera2CameraControl = Camera2CameraControl.from(cameraControl);
            CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();
            if (mode == StabilizationMode.OFF) {
                builder.setCaptureRequestOption(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                );
                builder.setCaptureRequestOption(
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                );
            } else if (mode == StabilizationMode.OIS) {
                builder.setCaptureRequestOption(
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                        CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                );
                if (!isFrontCamera && capabilityManager != null && capabilityManager.supportsOIS()) {
                    builder.setCaptureRequestOption(
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                    );
                } else {
                    builder.setCaptureRequestOption(
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                    );
                }
            } else if (mode == StabilizationMode.EIS) {
                int eisMode = (capabilityManager != null && capabilityManager.supportsPreviewEIS())
                        ? (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                                : 2)
                        : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON;
                if (capabilityManager == null || capabilityManager.supportsEIS()) {
                    builder.setCaptureRequestOption(
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                            eisMode
                    );
                }
                builder.setCaptureRequestOption(
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                        CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                );
            } else {
                int eisMode = (capabilityManager != null && capabilityManager.supportsPreviewEIS())
                        ? (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                                ? CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                                : 2)
                        : CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON;
                if (capabilityManager == null || capabilityManager.supportsEIS()) {
                    builder.setCaptureRequestOption(
                            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                            eisMode
                    );
                }
                if (!isFrontCamera && capabilityManager != null && capabilityManager.supportsOIS()) {
                    builder.setCaptureRequestOption(
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                            CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                    );
                }
            }
            camera2CameraControl.addCaptureRequestOptions(builder.build());
        }
    }

    public StabilizationMode getStabilizationMode() {
        return this.currentStabilizationMode;
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    private Range<Integer> getBestFpsRange(ProcessCameraProvider cameraProvider, CameraSelector cameraSelector, int targetFps) {
        if (targetFps <= 0) targetFps = 30;
        try {
            List<CameraInfo> infos = cameraSelector.filter(cameraProvider.getAvailableCameraInfos());
            if (!infos.isEmpty()) {
                Camera2CameraInfo c2Info = Camera2CameraInfo.from(infos.get(0));

                Range<Integer>[] ranges = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
                if (ranges != null && ranges.length > 0) {
                    Range<Integer> exactFixedMatch = null;
                    Range<Integer> exactUpperMatch = null;
                    Range<Integer> closestMatch = null;

                    for (Range<Integer> r : ranges) {
                        if (r.getUpper() == targetFps) {
                            if (r.getLower() == targetFps) {
                                exactFixedMatch = r;
                                break;
                            }
                            if (exactUpperMatch == null || r.getLower() > exactUpperMatch.getLower()) {
                                exactUpperMatch = r;
                            }
                        }
                        if (closestMatch == null || Math.abs(r.getUpper() - targetFps) < Math.abs(closestMatch.getUpper() - targetFps)) {
                            closestMatch = r;
                        }
                    }
                    if (exactFixedMatch != null) return exactFixedMatch;
                    if (exactUpperMatch != null) return exactUpperMatch;
                    if (closestMatch != null) return closestMatch;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void applyCamera2Options(Camera2Interop.Extender<?> extender) {
        int nrMode = CaptureRequest.NOISE_REDUCTION_MODE_FAST;
        if (noiseReductionMode == NoiseReductionMode.MINIMAL) {
            nrMode = CaptureRequest.NOISE_REDUCTION_MODE_OFF;
        } else if (noiseReductionMode == NoiseReductionMode.HIGH_QUALITY) {
            nrMode = CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY;
        }
        extender.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, nrMode);

        int em = CaptureRequest.EDGE_MODE_FAST;
        if (edgeMode == EdgeMode.CINEMATIC_SOFT) {
            em = CaptureRequest.EDGE_MODE_OFF;
        } else if (edgeMode == EdgeMode.SHARP) {
            em = CaptureRequest.EDGE_MODE_HIGH_QUALITY;
        }
        extender.setCaptureRequestOption(CaptureRequest.EDGE_MODE, em);

        int ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO;
        if (antibandingMode == AntibandingMode.HZ_50) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ;
        } else if (antibandingMode == AntibandingMode.HZ_60) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ;
        } else if (antibandingMode == AntibandingMode.OFF) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_OFF;
        }
        extender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, ab);

        extender.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY);
        extender.setCaptureRequestOption(CaptureRequest.SHADING_MODE, CaptureRequest.SHADING_MODE_HIGH_QUALITY);
        extender.setCaptureRequestOption(CaptureRequest.HOT_PIXEL_MODE, CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY);
        extender.setCaptureRequestOption(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_HIGH_QUALITY);
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void updateCameraDynamicOptions(int wbMode, boolean proPanelVisible, int currentISO, long currentShutterNs, float focusDistance, int kelvinValue) {
        if (cameraControl == null) return;

        Camera2CameraControl camera2CameraControl = Camera2CameraControl.from(cameraControl);
        CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();

        // Noise Reduction Mode
        int nrMode = CaptureRequest.NOISE_REDUCTION_MODE_FAST;
        if (noiseReductionMode == NoiseReductionMode.MINIMAL) {
            nrMode = CaptureRequest.NOISE_REDUCTION_MODE_OFF;
        } else if (noiseReductionMode == NoiseReductionMode.HIGH_QUALITY) {
            nrMode = CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY;
        }
        builder.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, nrMode);

        // Edge Sharpening & Anti-Moiré
        int em = CaptureRequest.EDGE_MODE_FAST;
        if (edgeMode == EdgeMode.CINEMATIC_SOFT) {
            em = CaptureRequest.EDGE_MODE_OFF;
        } else if (edgeMode == EdgeMode.SHARP) {
            em = CaptureRequest.EDGE_MODE_HIGH_QUALITY;
        }
        builder.setCaptureRequestOption(CaptureRequest.EDGE_MODE, em);

        // Anti-Banding
        int ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO;
        if (antibandingMode == AntibandingMode.HZ_50) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ;
        } else if (antibandingMode == AntibandingMode.HZ_60) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ;
        } else if (antibandingMode == AntibandingMode.OFF) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_OFF;
        }
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, ab);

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
        }

        camera2CameraControl.setCaptureRequestOptions(builder.build());
    }

    public void setIso(boolean auto, int iso) {
        this.isIsoAuto = auto;
        if (!auto) this.manualIso = iso;
        applyProCameraSettings();
    }

    public void setShutter(boolean auto, long shutterNs) {
        this.isShutterAuto = auto;
        if (!auto) this.manualShutterNs = shutterNs;
        applyProCameraSettings();
    }

    public void setWbKelvin(boolean auto, int kelvin) {
        this.isWbAuto = auto;
        if (!auto) this.manualKelvin = kelvin;
        applyProCameraSettings();
    }

    public void setFocusDistance(boolean auto, float normalizedDistance) {
        this.isFocusAuto = auto;
        if (!auto) {
            float clamped = Math.max(0.0f, Math.min(1.0f, normalizedDistance));
            this.manualFocusDistance = clamped * maxFocusDistanceDiopters;
        } else {
            // When returning to Auto Focus, cancel any lingering manual metering and restore continuous AF
            if (cameraControl != null) {
                try {
                    cameraControl.cancelFocusAndMetering();
                } catch (Exception ignored) {}
            }
        }
        if (faceDetectionAnalyzer != null) {
            faceDetectionAnalyzer.setManualFocusActive(!auto);
        }
        if (focusPeakingProcessor != null) {
            focusPeakingProcessor.setManualFocusActive(!auto);
        }
        applyProCameraSettings();
    }

    public void setExposureCompensation(int index) {
        this.exposureCompensationIndex = index;
        if (cameraControl != null && isIsoAuto && isShutterAuto) {
            try {
                cameraControl.setExposureCompensationIndex(index);
            } catch (Exception ignored) {}
        }
    }

    public boolean isIsoAuto() { return isIsoAuto; }
    public boolean isShutterAuto() { return isShutterAuto; }
    public boolean isWbAuto() { return isWbAuto; }
    public boolean isFocusAuto() { return isFocusAuto; }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void applyProCameraSettings() {
        if (cameraControl == null) return;
        Camera2CameraControl camera2CameraControl = Camera2CameraControl.from(cameraControl);
        CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();

        // 1. Noise Reduction
        int nrMode = CaptureRequest.NOISE_REDUCTION_MODE_FAST;
        if (noiseReductionMode == NoiseReductionMode.MINIMAL) {
            nrMode = CaptureRequest.NOISE_REDUCTION_MODE_OFF;
        } else if (noiseReductionMode == NoiseReductionMode.HIGH_QUALITY) {
            nrMode = CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY;
        }
        builder.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, nrMode);

        // Edge Sharpening & Anti-Moiré
        int em = CaptureRequest.EDGE_MODE_FAST;
        if (edgeMode == EdgeMode.CINEMATIC_SOFT) {
            em = CaptureRequest.EDGE_MODE_OFF;
        } else if (edgeMode == EdgeMode.SHARP) {
            em = CaptureRequest.EDGE_MODE_HIGH_QUALITY;
        }
        builder.setCaptureRequestOption(CaptureRequest.EDGE_MODE, em);

        // Anti-Banding
        int ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO;
        if (antibandingMode == AntibandingMode.HZ_50) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ;
        } else if (antibandingMode == AntibandingMode.HZ_60) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ;
        } else if (antibandingMode == AntibandingMode.OFF) {
            ab = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_OFF;
        }
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, ab);

        // 2. White Balance
        if (isWbAuto) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO);
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF);
            builder.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX);
            float rGain = 1.0f + 1.5f * (1.0f - (manualKelvin - 2500) / 5500.0f);
            float bGain = 1.0f + 1.5f * ((manualKelvin - 2500) / 5500.0f);
            float gGain = 1.0f;
            builder.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_GAINS, new RggbChannelVector(rGain, gGain, gGain, bGain));
        }

        // 3. Exposure Triangle Interlock (ISO & Shutter vs EV)
        if (isIsoAuto && isShutterAuto) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            try {
                cameraControl.setExposureCompensationIndex(exposureCompensationIndex);
            } catch (Exception ignored) {}
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
            if (!isIsoAuto) {
                builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, manualIso);
            }
            if (!isShutterAuto) {
                builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, manualShutterNs);
            }
        }

        // 4. Focus
        if (isFocusAuto) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
            builder.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, manualFocusDistance);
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

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void tapToFocus(float x, float y) {
        if (cameraControl == null || !isFocusAuto) return;
        unlockAe();
        MeteringPointFactory factory = previewView.getMeteringPointFactory();
        MeteringPoint point = factory.createPoint(x, y);
        FocusMeteringAction action = new FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE).build();
        cameraControl.startFocusAndMetering(action);
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void lockFocusAt(float x, float y) {
        if (cameraControl == null || !isFocusAuto) return;
        unlockAe();
        MeteringPointFactory factory = previewView.getMeteringPointFactory();
        MeteringPoint point = factory.createPoint(x, y);
        FocusMeteringAction action = new FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF | FocusMeteringAction.FLAG_AE)
                .disableAutoCancel()
                .build();
        com.google.common.util.concurrent.ListenableFuture<androidx.camera.core.FocusMeteringResult> future = cameraControl.startFocusAndMetering(action);
        future.addListener(() -> {
            lockAe();
        }, androidx.core.content.ContextCompat.getMainExecutor(context));
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void lockAe() {
        if (cameraControl == null) return;
        try {
            Camera2CameraControl camera2Control = Camera2CameraControl.from(cameraControl);
            CaptureRequestOptions options = new CaptureRequestOptions.Builder()
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true)
                    .build();
            camera2Control.addCaptureRequestOptions(options);
        } catch (Exception ignored) {}
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void unlockAe() {
        if (cameraControl == null) return;
        try {
            Camera2CameraControl camera2Control = Camera2CameraControl.from(cameraControl);
            CaptureRequestOptions options = new CaptureRequestOptions.Builder()
                    .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, false)
                    .build();
            camera2Control.addCaptureRequestOptions(options);
        } catch (Exception ignored) {}
    }

    private String currentHdrMode = "Auto HDR";

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void setHdrMode(String hdrMode) {
        this.currentHdrMode = hdrMode;
        if (cameraControl == null) return;
        try {
            Camera2CameraControl camera2Control = Camera2CameraControl.from(cameraControl);
            CaptureRequestOptions.Builder builder = new CaptureRequestOptions.Builder();
            if ("HDR ON".equalsIgnoreCase(hdrMode) || "Auto HDR".equalsIgnoreCase(hdrMode)) {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE);
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_HDR);
            } else {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_DISABLED);
            }
            camera2Control.addCaptureRequestOptions(builder.build());
            Log.d("CameraController", "Applied HDR Mode: " + hdrMode);
        } catch (Exception e) {
            Log.e("CameraController", "Error setting HDR mode", e);
        }
    }

    public String getHdrMode() {
        return currentHdrMode;
    }

    public void takePicture(File file, ImageCapture.OnImageSavedCallback callback) {
        if (imageCapture == null) {
            callback.onError(new ImageCaptureException(ImageCapture.ERROR_CAMERA_CLOSED, "ImageCapture not bound", null));
            return;
        }
        ImageCapture.OutputFileOptions outputOptions = new ImageCapture.OutputFileOptions.Builder(file).build();
        imageCapture.takePicture(outputOptions, cameraExecutor, callback);
    }

    public ImageCapture getImageCapture() {
        return this.imageCapture;
    }

    public CameraControl getCameraControl() {
        return this.cameraControl;
    }

    public CameraInfo getCameraInfo() {
        return this.cameraInfo;
    }

    public void setZoom(float zoom) {
        setCurrentZoom(zoom);
    }

    public interface PhotoCaptureCallback {
        void onSuccess(List<File> savedFiles);
        void onError(Exception exception);
    }

    public void capturePhoto(File rawFile, File jpegFile, PhotoCaptureCallback callback) {
        if (imageCapture == null) {
            if (callback != null) callback.onError(new IllegalStateException("ImageCapture not bound"));
            return;
        }

        if (photoFormat == PhotoFormat.RAW_JPEG && rawFile != null && jpegFile != null) {
            ImageCapture.OutputFileOptions rawOptions = new ImageCapture.OutputFileOptions.Builder(rawFile).build();
            ImageCapture.OutputFileOptions jpegOptions = new ImageCapture.OutputFileOptions.Builder(jpegFile).build();

            imageCapture.takePicture(rawOptions, jpegOptions, cameraExecutor, new ImageCapture.OnImageSavedCallback() {
                @Override
                public void onImageSaved(@NonNull ImageCapture.OutputFileResults outputFileResults) {
                    applyLutToSavedJpeg(jpegFile);
                    List<File> files = new ArrayList<>();
                    if (rawFile.exists()) files.add(rawFile);
                    if (jpegFile.exists()) files.add(jpegFile);
                    if (callback != null) callback.onSuccess(files);
                }

                @Override
                public void onError(@NonNull ImageCaptureException exception) {
                    if (callback != null) callback.onError(exception);
                }
            });
        } else {
            File targetFile = (photoFormat == PhotoFormat.RAW && rawFile != null) ? rawFile : jpegFile;
            if (targetFile == null) targetFile = (rawFile != null) ? rawFile : jpegFile;
            final File finalTarget = targetFile;
            ImageCapture.OutputFileOptions outputOptions = new ImageCapture.OutputFileOptions.Builder(targetFile).build();
            imageCapture.takePicture(outputOptions, cameraExecutor, new ImageCapture.OnImageSavedCallback() {
                @Override
                public void onImageSaved(@NonNull ImageCapture.OutputFileResults outputFileResults) {
                    if (photoFormat != PhotoFormat.RAW) {
                        applyLutToSavedJpeg(finalTarget);
                    }
                    List<File> files = new ArrayList<>();
                    if (finalTarget != null && finalTarget.exists()) files.add(finalTarget);
                    if (callback != null) callback.onSuccess(files);
                }

                @Override
                public void onError(@NonNull ImageCaptureException exception) {
                    if (callback != null) callback.onError(exception);
                }
            });
        }
    }

    private void applyLutToSavedJpeg(File jpegFile) {
        if (jpegFile == null || !jpegFile.exists()) return;
        if (currentFilmProfile == FilmSimulationProfile.ProfileType.NATURAL || currentLutIntensity <= 0.001f) {
            return;
        }
        try {
            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
            opts.inMutable = true;
            Bitmap bitmap = android.graphics.BitmapFactory.decodeFile(jpegFile.getAbsolutePath(), opts);
            if (bitmap != null) {
                FilmSimulationProfile.applyToBitmap(context, bitmap, currentFilmProfile, currentLutIntensity);
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(jpegFile)) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos);
                    fos.flush();
                }
                bitmap.recycle();
                Log.d("CameraController", "Baked 3D LUT " + currentFilmProfile + " into captured JPEG: " + jpegFile.getName());
            }
        } catch (Exception e) {
            Log.e("CameraController", "Failed to apply 3D LUT to JPEG: " + e.getMessage());
        }
    }

    public void takePhoto(File file, ImageCapture.OnImageSavedCallback callback) {
        takePicture(file, callback);
    }

    public float getCurrentZoom() {
        return currentZoom;
    }

    public void setCurrentZoom(float zoom) {
        this.currentZoom = zoom;
        if (cameraControl != null) {
            float internalZoom = mapUserZoomToInternalZoom(zoom);
            try {
                cameraControl.setZoomRatio(internalZoom);
            } catch (Exception ignored) {}
        }
    }

    public void setFlashMode(int flashMode) {
        this.currentFlashMode = flashMode;
        if (this.imageCapture != null) {
            this.imageCapture.setFlashMode(flashMode);
        }
    }

    public int getFlashMode() {
        return this.currentFlashMode;
    }

    public void setTorchEnabled(boolean enabled) {
        this.isTorchActive = enabled;
        if (!isFrontCamera && cameraControl != null && cameraInfo != null && cameraInfo.hasFlashUnit()) {
            try {
                cameraControl.enableTorch(enabled);
            } catch (Exception ignored) {}
        }
    }

    public boolean isTorchActive() {
        return this.isTorchActive;
    }

    public void resetZoomToDefault() {
        this.currentLensType = LensType.MAIN;
        this.currentZoom = 1.0f;
    }
}
