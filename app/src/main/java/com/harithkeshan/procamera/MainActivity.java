package com.harithkeshan.procamera;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraControl;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.video.Recorder;
import androidx.camera.video.VideoCapture;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.imageview.ShapeableImageView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements RecordingController.Callbacks {

    private ActivityResultLauncher<String[]> customLutPickerLauncher;
    private PreviewView previewView;
    private FaceOverlayView faceOverlay;
    private CinematicBokehOverlayView bokehOverlay;
    private GuidelinesOverlayView guidelinesOverlay;
    private FocusPeakingOverlayView focusPeakingOverlay;
    private ZebraStripesOverlayView zebraStripesOverlay;
    private FocusIndicatorView focusIndicatorView;

    // Top Status / Telemetry Views
    private TextView chipResFps, tvTimer, tvBatteryStorage;
    private ImageButton btnSettings;

    // Bottom Action Controls
    private ImageView btnRecord;
    private ImageButton btnFlip;
    private ShapeableImageView btnGallery;

    // Zoom Buttons & Smooth Fast Zoom Transition
    private LinearLayout zoomButtons;
    private TextView btnZoom05, btnZoom1, btnZoom2, btnZoom3;
    private ValueAnimator zoomAnimator;
    private ScaleGestureDetector scaleGestureDetector;

    // Mode Carousel & Fn
    private ImageButton btnFn;
    private TextView tvModePhoto, tvModeVideo, tvModePro, tvModeCinema, tvModeSlowMo, tvModeLapse;
    // Pro Mode Ribbon & Wheel Controls
    private View proControlsRibbon;
    private View modeSwitcherBar;
    private View proWheelBar;
    private TextView btnAutoToggle;
    private ProWheelView proWheelView;

    private View chipWB, chipFocus, chipShutter, chipISO, chipEV, chipLens;
    private TextView tvWbTitle, tvWbValue;
    private TextView tvFocusTitle, tvFocusValue;
    private TextView tvShutterTitle, tvShutterValue;
    private TextView tvIsoTitle, tvIsoValue;
    private TextView tvEvTitle, tvEvValue;
    private TextView tvLensTitle, tvLensValue;

    private enum ProSetting {
        NONE, WB, FOCUS, SHUTTER, ISO, EV, LENS
    }
    private ProSetting activeProSetting = ProSetting.NONE;

    // Q-Menu Container & Controller
    private View qmenuView;
    private QMenuController qMenuController;
    private UiPanelController uiPanelController;

    private View dimOverlay;

    // Timelapse AMOLED Blackout / Screen Dim
    private View timelapseBlackoutOverlay;
    private TextView tvBlackoutStatus;
    private final Handler screenDimHandler = new Handler(Looper.getMainLooper());
    private Runnable screenDimRunnable;
    private String currentScreenDimSetting = "After 10s";
    private boolean isDisplayDimmed = false;

    // Recording & Camera State
    private QMenuController.Mode currentAppMode = QMenuController.Mode.VIDEO;
    private boolean isFrontCamera = false;
    private int currentFps = 60;
    private String currentResolution = "4K UHD";
    private String currentPhotoFormat = "JPEG";
    private String currentPhotoRatio = "4:3";
    private String currentVolumeKeyAction = "Shutter / Record";
    private CameraController.StabilizationMode currentStabilizationMode = CameraController.StabilizationMode.STEADY;
    private boolean isSwitchingCamera = false;
    private int secondsElapsed = 0;
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private Runnable timerRunnable;

    // Self-Timer State
    private TextView tvSelfTimerCountdown;
    private int selfTimerSeconds = 0;
    private int countdownRemaining = 0;
    private final Handler countdownHandler = new Handler(Looper.getMainLooper());
    private Runnable countdownRunnable;
    private boolean isCountingDown = false;

    // Controllers
    private CameraController cameraController;
    private RecordingController recordingController;
    private SensorController sensorController;
    private FaceDetectionAnalyzer faceDetectionAnalyzer;
    private CinematicBokehProcessor cinematicBokehProcessor;
    private TimeLapseManager timeLapseManager;
    private Uri latestSavedUri;
    private AudioDeviceManager audioDeviceManager;
    private ExecutorService cameraExecutor;
    private SurfaceView slomoSurfaceView;
    private HighSpeedSlowMoManager highSpeedSlowMoManager;
    private boolean isHighSpeedModeActive = false;
    private boolean isHighSpeedSupportedOnDevice = true;
    private AudioVuMeterView audioVuMeterView;
    private AudioLevelMonitor audioLevelMonitor;
    private ExposureScopesView exposureScopesView;
    private DeviceOrientationManager deviceOrientationManager;
    private float currentUiRotation = 0f;
    private View statusBar;
    private View modeOrWheelContainer;
    private View bottomDeck;

    private static final int PERMISSION_REQUEST_CODE = 100;
    private static final int BLUETOOTH_PERMISSION_REQUEST_CODE = 101;
    private static final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        customLutPickerLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri != null) {
                        handleCustomLutPicked(uri);
                    }
                }
        );

        initViews();
        FilmSimulationProfile.preloadLuts(this);

        cameraExecutor = Executors.newSingleThreadExecutor();
        faceDetectionAnalyzer = new FaceDetectionAnalyzer();
        if (faceOverlay != null) {
            faceDetectionAnalyzer.setUiComponents(faceOverlay, previewView);
            faceDetectionAnalyzer.setTrackingEnabled(false);
            faceOverlay.setVisibility(View.GONE);
        }
        timeLapseManager = new TimeLapseManager(this);
        timeLapseManager.setCallback(new TimeLapseManager.Callback() {
            @Override
            public void onFrameCaptured(int frameCount) {
                runOnUiThread(() -> {
                    updateBlackoutStatus(frameCount);
                    updateTimelapseHudTimer(frameCount);
                });
            }

            @Override
            public void onStitchingStarted() {
                runOnUiThread(() -> {
                    restoreTimelapseDisplay();
                    btnRecord.setImageResource(R.drawable.ic_rec_idle);
                    Toast.makeText(MainActivity.this, "Stitching Time-Lapse video...", Toast.LENGTH_SHORT).show();
                });
            }

            @Override
            public void onComplete(Uri savedUri) {
                runOnUiThread(() -> {
                    restoreTimelapseDisplay();
                    btnRecord.setImageResource(R.drawable.ic_rec_idle);
                    latestSavedUri = savedUri;
                    updateGalleryThumbnail(savedUri);
                    Toast.makeText(MainActivity.this, "Time-Lapse saved to Gallery!", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    restoreTimelapseDisplay();
                    btnRecord.setImageResource(R.drawable.ic_rec_idle);
                    Toast.makeText(MainActivity.this, "Time-Lapse error: " + message, Toast.LENGTH_SHORT).show();
                });
            }
        });
        cinematicBokehProcessor = new CinematicBokehProcessor();
        cinematicBokehProcessor.setCallback((pixels, w, h, isFront) -> {
            runOnUiThread(() -> {
                if (bokehOverlay != null) {
                    bokehOverlay.updateBokeh(pixels, w, h, isFront);
                }
            });
        });

        initControllers();
        setupListeners();
        setupModeCarousel();
        setupProControls();
        updateGalleryThumbnail();

        // Handle Back Press
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (proWheelBar != null && proWheelBar.getVisibility() == View.VISIBLE) {
                    dismissProWheel();
                    return;
                }
                if (qMenuController != null && qMenuController.isVisible()) {
                    qMenuController.hide();
                    return;
                }
                if (timeLapseManager != null && timeLapseManager.isRecording()) {
                    timeLapseManager.stop();
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        });

        if (allPermissionsGranted()) {
            startCameraSource();
            checkBluetoothPermission();
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, PERMISSION_REQUEST_CODE);
        }
    }

    private void initViews() {
        previewView = findViewById(R.id.previewView);
        faceOverlay = findViewById(R.id.faceOverlay);
        bokehOverlay = findViewById(R.id.bokehOverlay);
        guidelinesOverlay = findViewById(R.id.guidelinesOverlay);
        focusPeakingOverlay = findViewById(R.id.focusPeakingOverlay);
        zebraStripesOverlay = findViewById(R.id.zebraStripesOverlay);
        focusIndicatorView = findViewById(R.id.focusIndicatorView);
        tvSelfTimerCountdown = findViewById(R.id.tvSelfTimerCountdown);
        slomoSurfaceView = findViewById(R.id.slomoSurfaceView);

        chipResFps = findViewById(R.id.chipResFps);
        if (chipResFps != null) {
            chipResFps.setOnClickListener(v -> {
                if (qMenuController != null) {
                    qMenuController.toggle();
                }
            });
        }
        tvTimer = findViewById(R.id.tvTimer);
        tvBatteryStorage = findViewById(R.id.tvBatteryStorage);
        updateStorageDisplay();
        btnSettings = findViewById(R.id.btnSettings);

        btnRecord = findViewById(R.id.btnRecord);
        btnFlip = findViewById(R.id.btnFlip);
        btnGallery = findViewById(R.id.btnGallery);

        zoomButtons = findViewById(R.id.zoomButtons);
        btnZoom05 = findViewById(R.id.btnZoom05);
        btnZoom1 = findViewById(R.id.btnZoom1);
        btnZoom2 = findViewById(R.id.btnZoom2);
        btnZoom3 = findViewById(R.id.btnZoom3);

        btnFn = findViewById(R.id.btnFn);
        tvModePhoto = findViewById(R.id.tvModePhoto);
        tvModeVideo = findViewById(R.id.tvModeVideo);
        tvModePro = findViewById(R.id.tvModePro);
        tvModeCinema = findViewById(R.id.tvModeCinema);
        tvModeSlowMo = findViewById(R.id.tvModeSlowMo);
        tvModeLapse = findViewById(R.id.tvModeLapse);

        modeSwitcherBar = findViewById(R.id.modeSwitcherBar);
        proWheelBar = findViewById(R.id.proWheelBar);
        btnAutoToggle = findViewById(R.id.btnAutoToggle);
        proWheelView = findViewById(R.id.proWheelView);

        proControlsRibbon = findViewById(R.id.proControlsRibbon);
        chipWB = findViewById(R.id.chipWB);
        tvWbTitle = findViewById(R.id.tvWbTitle);
        tvWbValue = findViewById(R.id.tvWbValue);

        chipFocus = findViewById(R.id.chipFocus);
        tvFocusTitle = findViewById(R.id.tvFocusTitle);
        tvFocusValue = findViewById(R.id.tvFocusValue);

        chipShutter = findViewById(R.id.chipShutter);
        tvShutterTitle = findViewById(R.id.tvShutterTitle);
        tvShutterValue = findViewById(R.id.tvShutterValue);

        chipISO = findViewById(R.id.chipISO);
        tvIsoTitle = findViewById(R.id.tvIsoTitle);
        tvIsoValue = findViewById(R.id.tvIsoValue);

        chipEV = findViewById(R.id.chipEV);
        tvEvTitle = findViewById(R.id.tvEvTitle);
        tvEvValue = findViewById(R.id.tvEvValue);

        chipLens = findViewById(R.id.chipLens);
        tvLensTitle = findViewById(R.id.tvLensTitle);
        tvLensValue = findViewById(R.id.tvLensValue);

        qmenuView = findViewById(R.id.qmenuView);
        dimOverlay = findViewById(R.id.dimOverlay);
        timelapseBlackoutOverlay = findViewById(R.id.timelapseBlackoutOverlay);
        tvBlackoutStatus = findViewById(R.id.tvBlackoutStatus);
        if (timelapseBlackoutOverlay != null) {
            timelapseBlackoutOverlay.setOnClickListener(v -> wakeDisplayTemporarily());
        }
        audioVuMeterView = findViewById(R.id.audioVuMeterView);
        exposureScopesView = findViewById(R.id.exposureScopesView);
        if (exposureScopesView != null) {
            exposureScopesView.setOnScopeModeChangedListener((newMode, modeLabel) -> {
                if (cameraController != null && cameraController.getExposureScopesProcessor() != null) {
                    cameraController.getExposureScopesProcessor().setScopeMode(newMode);
                }
                if (qMenuController != null) {
                    qMenuController.updateTileValue(currentAppMode, "scope", modeLabel);
                }
            });
        }
        statusBar = findViewById(R.id.statusBar);
        modeOrWheelContainer = findViewById(R.id.modeOrWheelContainer);
        bottomDeck = findViewById(R.id.bottomDeck);
    }

    private void initControllers() {
        recordingController = new RecordingController(this, this);

        audioLevelMonitor = new AudioLevelMonitor(this, (levelL, levelR, db) -> {
            if (audioVuMeterView != null && audioVuMeterView.getVisibility() == View.VISIBLE) {
                audioVuMeterView.setLevels(levelL, levelR, db);
            }
        });

        recordingController.setAudioLevelListener((levelL, levelR, db) -> {
            if (audioVuMeterView != null && audioVuMeterView.getVisibility() == View.VISIBLE) {
                audioVuMeterView.setLevels(levelL, levelR, db);
            }
        });

        highSpeedSlowMoManager = new HighSpeedSlowMoManager(this, new HighSpeedSlowMoManager.Callback() {
            @Override
            public void onSessionReady() {
                runOnUiThread(() -> {
                    if (btnRecord != null) btnRecord.setEnabled(true);
                });
            }

            @Override
            public void onRecordingStarted() {
                runOnUiThread(() -> {
                    btnRecord.setImageResource(R.drawable.ic_rec_stop);
                    btnGallery.setImageResource(R.drawable.ic_rec_pause);
                    // Keep tvBatteryStorage visible
                    if (tvBatteryStorage != null) tvBatteryStorage.setVisibility(View.VISIBLE);
                    tvTimer.setVisibility(View.VISIBLE);
                    startTimer();
                });
            }

            @Override
            public void onRecordingStopped(Uri savedUri) {
                runOnUiThread(() -> {
                    btnRecord.setImageResource(R.drawable.ic_rec_idle);
                    btnGallery.setImageResource(R.drawable.ic_rec_pause);
                    stopTimer();
                    tvTimer.setVisibility(View.GONE);
                    if (tvBatteryStorage != null) tvBatteryStorage.setVisibility(View.VISIBLE);
                    if (savedUri != null) {
                        latestSavedUri = savedUri;
                        updateGalleryThumbnail(savedUri);
                        Toast.makeText(MainActivity.this, "Hardware Slow Motion saved!", Toast.LENGTH_SHORT).show();
                    }
                });
            }

            @Override
            public void onError(String message) {
                runOnUiThread(() -> {
                    Log.w("MainActivity", "HighSpeed error: " + message);
                    isHighSpeedSupportedOnDevice = false;
                    isHighSpeedModeActive = false;
                    if (highSpeedSlowMoManager != null) {
                        highSpeedSlowMoManager.stop();
                    }
                    if (slomoSurfaceView != null) slomoSurfaceView.setVisibility(View.GONE);
                    if (previewView != null) previewView.setVisibility(View.VISIBLE);
                    startCameraSource();
                    Toast.makeText(MainActivity.this, "Xiaomi HAL restricts sensor high-speed. Using cinematic slow-motion mode.", Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onCameraClosed() {
                // High speed camera completely released
            }
        });

        uiPanelController = new UiPanelController(this, dimOverlay, btnSettings, new UiPanelController.OnDeepSettingsListener() {
            @Override
            public void onCodecChanged(String codec) {
                if (cameraController != null) {
                    CameraController.VideoCodec newCodec = (codec.contains("H.265") || codec.contains("HEVC"))
                            ? CameraController.VideoCodec.HEVC
                            : CameraController.VideoCodec.H264;
                    cameraController.setVideoCodec(newCodec);
                    if (recordingController != null && !recordingController.isRecording()) {
                        startCameraSource();
                    } else if (recordingController != null && recordingController.isRecording()) {
                        Toast.makeText(MainActivity.this, "Codec change will apply on next recording", Toast.LENGTH_SHORT).show();
                    }
                }
                updateHudChip();
                Toast.makeText(MainActivity.this, "Codec: " + codec, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onBitrateChanged(String bitrate) {
                if (cameraController != null) {
                    CameraController.VideoBitratePreset preset;
                    if (bitrate.contains("100") || bitrate.contains("Cinema")) {
                        preset = CameraController.VideoBitratePreset.CINEMA_PRO;
                    } else if (bitrate.contains("50") || bitrate.contains("High")) {
                        preset = CameraController.VideoBitratePreset.HIGH;
                    } else {
                        preset = CameraController.VideoBitratePreset.STANDARD;
                    }
                    cameraController.setBitratePreset(preset);
                    if (recordingController != null && !recordingController.isRecording()) {
                        startCameraSource();
                    } else if (recordingController != null && recordingController.isRecording()) {
                        Toast.makeText(MainActivity.this, "Bitrate change will apply on next recording", Toast.LENGTH_SHORT).show();
                    }
                }
                Toast.makeText(MainActivity.this, "Bitrate: " + bitrate, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onColorDepthChanged(String depth, boolean is10Bit) {
                if (cameraController != null) {
                    cameraController.setHdr10Bit(is10Bit);
                    if (is10Bit) {
                        cameraController.setVideoCodec(CameraController.VideoCodec.HEVC);
                    }
                    if (recordingController != null && !recordingController.isRecording()) {
                        startCameraSource();
                    } else if (recordingController != null && recordingController.isRecording()) {
                        Toast.makeText(MainActivity.this, "Color depth change will apply on next recording", Toast.LENGTH_SHORT).show();
                    }
                }
                updateHudChip();
                Toast.makeText(MainActivity.this, "Color: " + depth, Toast.LENGTH_SHORT).show();
            }



            @Override
            public void onNoiseReductionChanged(CameraController.NoiseReductionMode mode, String modeName) {
                if (cameraController != null) {
                    cameraController.setNoiseReductionMode(mode);
                }
                Toast.makeText(MainActivity.this, "Noise Reduction: " + modeName, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onEdgeModeChanged(CameraController.EdgeMode mode, String modeName) {
                if (cameraController != null) {
                    cameraController.setEdgeMode(mode);
                }
                Toast.makeText(MainActivity.this, "Edge Mode: " + modeName, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onAntibandingModeChanged(CameraController.AntibandingMode mode, String modeName) {
                if (cameraController != null) {
                    cameraController.setAntibandingMode(mode);
                }
                Toast.makeText(MainActivity.this, "Anti-Banding: " + modeName, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onFrameLineColorChanged(int color, String name) {
                if (guidelinesOverlay != null) guidelinesOverlay.setFrameLineColor(color);
                Toast.makeText(MainActivity.this, "Frame Color: " + name, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onLookAroundDimChanged(float dim, String name) {
                if (guidelinesOverlay != null) guidelinesOverlay.setOuterDimOpacity(dim);
                Toast.makeText(MainActivity.this, "Shading: " + name, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onHapticsChanged(String hapticsMode) {
                Toast.makeText(MainActivity.this, "Haptics: " + hapticsMode, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onVolumeKeyActionChanged(String action) {
                currentVolumeKeyAction = action;
                Toast.makeText(MainActivity.this, "Volume Key: " + action, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onImportCustomLutRequested() {
                if (customLutPickerLauncher != null) {
                    customLutPickerLauncher.launch(new String[]{"*/*"});
                }
            }

            @Override
            public void onClearCustomLutRequested() {
                FilmSimulationProfile.clearCustomLut();
                if (cameraController != null) {
                    cameraController.setFilmProfile(FilmSimulationProfile.ProfileType.NATURAL, 1.0f);
                }
                if (qMenuController != null) {
                    qMenuController.updateTileValue(currentAppMode, "lut", "Natural");
                }
                Toast.makeText(MainActivity.this, "Custom LUT Cleared (Factory Bundled)", Toast.LENGTH_SHORT).show();
            }
        });

        audioDeviceManager = new AudioDeviceManager(this);
        audioDeviceManager.setOnAudioDeviceChangeListener(() -> {
            runOnUiThread(() -> {
                if (qMenuController != null) {
                    qMenuController.updateMode(currentAppMode);
                }
            });
        });

        qMenuController = new QMenuController(this, qmenuView, (mode, settingId, newValue) -> {
            applyQMenuSetting(settingId, newValue);
        });
        qMenuController.setAudioDeviceManager(audioDeviceManager);

        sensorController = new SensorController(this, guidelinesOverlay);
        deviceOrientationManager = new DeviceOrientationManager(this);
        deviceOrientationManager.setListener((surfaceRotation, uiRotationDegrees) -> {
            rotateUiElements(surfaceRotation, uiRotationDegrees);
        });
        deviceOrientationManager.enable();

        // Apply Initial / Saved Settings
        if (uiPanelController != null) {
            currentVolumeKeyAction = uiPanelController.getCurrentVolumeAction();
        }

        // Set Default Frame Line and Shading on Preview
        if (guidelinesOverlay != null) {
            guidelinesOverlay.setFrameLineRatio(currentAppMode == QMenuController.Mode.PHOTO
                    ? GuidelinesOverlayView.FrameLineRatio.RATIO_4_3
                    : GuidelinesOverlayView.FrameLineRatio.RATIO_16_9);
            guidelinesOverlay.setGridType(GuidelinesOverlayView.GridType.RULE_OF_THIRDS);
            guidelinesOverlay.setShowStraighten(true);
            guidelinesOverlay.setShowCenterMark(false);
            if (uiPanelController != null) {
                guidelinesOverlay.setFrameLineColor(uiPanelController.getCurrentFrameColor());
                guidelinesOverlay.setOuterDimOpacity(uiPanelController.getCurrentDim());
            }
        }
        
        syncAllQMenuSettings(currentAppMode);
    }

    private void setupListeners() {
        // Settings Dialog Toggle
        if (btnSettings != null) {
            btnSettings.setOnClickListener(v -> {
                HapticFeedbackManager.getInstance(this).performDialTick(v);
                if (cameraController != null && cameraController.getCapabilityManager() != null) {
                    uiPanelController.setCapabilityManager(cameraController.getCapabilityManager());
                }
                uiPanelController.showDeepSettingsDialog();
            });
        }

        // Fn Quick Menu Toggle
        btnFn.setOnClickListener(v -> {
            HapticFeedbackManager.getInstance(this).performDialTick(v);
            if (qMenuController != null) qMenuController.toggle();
        });

        // Gallery & Pause/Resume Dynamic Morphing Click
        btnGallery.setOnClickListener(v -> {
            HapticFeedbackManager.getInstance(this).performDialTick(v);
            if (recordingController.isRecording()) {
                if (recordingController.isPaused()) {
                    recordingController.resumeRecording();
                    btnGallery.setImageResource(R.drawable.ic_rec_pause);
                    startTimer();
                } else {
                    recordingController.pauseRecording();
                    btnGallery.setImageResource(R.drawable.ic_rec_resume);
                    pauseTimer();
                }
            } else {
                openLatestMedia();
            }
        });

        // Shutter / Record Button
        btnRecord.setOnClickListener(v -> {
            HapticFeedbackManager.getInstance(this).performShutterClick(v);
            handleRecordClick();
        });

        // Flip Camera
        btnFlip.setOnClickListener(v -> {
            HapticFeedbackManager.getInstance(this).performLensSwitch(v);
            toggleCamera();
        });

        // Zoom Listeners
        btnZoom05.setOnClickListener(v -> setZoom(0.6f, btnZoom05));
        btnZoom1.setOnClickListener(v -> setZoom(1.0f, btnZoom1));
        btnZoom2.setOnClickListener(v -> setZoom(2.0f, btnZoom2));
        btnZoom3.setOnClickListener(v -> setZoom(3.0f, btnZoom3));

        // Tap-to-Focus & AE/AF Lock Touch Gestures
        GestureDetector gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                float x = e.getX();
                float y = e.getY();

                // Check if user tapped a face while Tracking AF is active
                if (faceDetectionAnalyzer != null && faceDetectionAnalyzer.isTrackingEnabled() && faceOverlay != null) {
                    com.google.mlkit.vision.face.Face tappedFace = faceOverlay.getFaceAt(x, y);
                    if (tappedFace != null) {
                        Integer trackingId = tappedFace.getTrackingId();
                        if (trackingId != null) {
                            if (trackingId.equals(faceDetectionAnalyzer.getTargetedTrackingId())) {
                                // Tapping the already locked face unlocks it back to general tracking
                                faceDetectionAnalyzer.clearTargetedTrackingId();
                                faceOverlay.setLockedTrackingId(null);
                                Toast.makeText(MainActivity.this, "Face Lock Cleared (Auto Tracking)", Toast.LENGTH_SHORT).show();
                            } else {
                                // Lock onto this specific person
                                faceDetectionAnalyzer.setTargetedTrackingId(trackingId);
                                faceOverlay.setLockedTrackingId(trackingId);
                                Toast.makeText(MainActivity.this, "Locked Focus on Subject", Toast.LENGTH_SHORT).show();
                            }
                            HapticFeedbackManager.getInstance(MainActivity.this).performLensSwitch(previewView);
                            return true;
                        }
                    } else if (faceDetectionAnalyzer.getTargetedTrackingId() != null) {
                        // Tapped empty space while a face was locked -> clear lock
                        faceDetectionAnalyzer.clearTargetedTrackingId();
                        faceOverlay.setLockedTrackingId(null);
                        Toast.makeText(MainActivity.this, "Face Lock Cleared", Toast.LENGTH_SHORT).show();
                    }
                }

                // Dismiss Pro Wheel if active
                if (proWheelBar != null && proWheelBar.getVisibility() == View.VISIBLE) {
                    dismissProWheel();
                    return true;
                }

                if (cameraController != null) {
                    cameraController.tapToFocus(x, y);
                }
                if (focusIndicatorView != null) {
                    focusIndicatorView.showTapFocus(x, y);
                }
                HapticFeedbackManager.getInstance(MainActivity.this).performDialTick(previewView);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                float x = e.getX();
                float y = e.getY();
                if (cameraController != null) {
                    cameraController.lockFocusAt(x, y);
                }
                if (focusIndicatorView != null) {
                    focusIndicatorView.showLockFocus(x, y);
                }
                HapticFeedbackManager.getInstance(MainActivity.this).performDialTick(previewView);
            }
        });

        // Pinch-to-Zoom Gesture Detector
        scaleGestureDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(@NonNull ScaleGestureDetector detector) {
                if (cameraController == null) return false;
                if (zoomAnimator != null && zoomAnimator.isRunning()) {
                    zoomAnimator.cancel();
                }
                float currentZoom = cameraController.getCurrentZoom();
                float scaleFactor = detector.getScaleFactor();
                float targetZoom = currentZoom * scaleFactor;
                float minZ = cameraController.getMinZoom();
                float maxZ = cameraController.getMaxZoom();
                targetZoom = Math.max(minZ, Math.min(targetZoom, maxZ));
                cameraController.setZoom(targetZoom);
                updateZoomButtonHighlightForRatio(targetZoom);
                updateLensHud(targetZoom);
                return true;
            }
        });

        previewView.setOnTouchListener((v, event) -> {
            scaleGestureDetector.onTouchEvent(event);
            if (!scaleGestureDetector.isInProgress()) {
                gestureDetector.onTouchEvent(event);
            }
            return true;
        });
    }

    private void setZoom(float zoomRatio, TextView selectedBtn) {
        setZoom(zoomRatio, selectedBtn, true);
    }

    private void setZoom(float zoomRatio, TextView selectedBtn, boolean animate) {
        if (selectedBtn != null) {
            HapticFeedbackManager.getInstance(this).performLensSwitch(selectedBtn);
            // Google Pixel signature tactile micro-bounce on zoom button
            selectedBtn.animate().cancel();
            selectedBtn.setScaleX(0.85f);
            selectedBtn.setScaleY(0.85f);
            selectedBtn.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(220)
                    .setInterpolator(new OvershootInterpolator(1.2f))
                    .start();
        }

        updateZoomButtonHighlight(selectedBtn);
        updateLensHud(zoomRatio);

        if (currentAppMode == QMenuController.Mode.SLO_MO && isHighSpeedModeActive && highSpeedSlowMoManager != null) {
            highSpeedSlowMoManager.setZoomRatio(zoomRatio);
            return;
        }

        if (cameraController == null) return;

        if (zoomAnimator != null && zoomAnimator.isRunning()) {
            zoomAnimator.cancel();
        }

        float currentZoom = cameraController.getCurrentZoom();
        if (!animate || Math.abs(currentZoom - zoomRatio) < 0.02f) {
            cameraController.setZoom(zoomRatio);
            return;
        }

        // Fast Zoom transition curve like Google Pixel (swift acceleration with smooth, buttery deceleration)
        float diff = Math.abs(zoomRatio - currentZoom);
        long duration = Math.min(240L, Math.max(160L, (long) (160L + diff * 35L)));

        zoomAnimator = ValueAnimator.ofFloat(currentZoom, zoomRatio);
        zoomAnimator.setDuration(duration);
        zoomAnimator.setInterpolator(new DecelerateInterpolator(1.8f));
        zoomAnimator.addUpdateListener(animation -> {
            if (cameraController != null) {
                float animatedZoom = (float) animation.getAnimatedValue();
                cameraController.setZoom(animatedZoom);
            }
        });
        zoomAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (cameraController != null) {
                    cameraController.setZoom(zoomRatio);
                }
            }
        });
        zoomAnimator.start();
    }

    private void updateZoomButtonHighlight(TextView selectedBtn) {
        if (btnZoom05 != null) btnZoom05.setTextColor(Color.WHITE);
        if (btnZoom1 != null) btnZoom1.setTextColor(Color.WHITE);
        if (btnZoom2 != null) btnZoom2.setTextColor(Color.WHITE);
        if (btnZoom3 != null) btnZoom3.setTextColor(Color.WHITE);
        if (selectedBtn != null) {
            selectedBtn.setTextColor(ContextCompat.getColor(this, R.color.brand_amber));
        }
    }

    private void updateZoomButtonHighlightForRatio(float zoomRatio) {
        if (btnZoom05 != null) btnZoom05.setTextColor(Color.WHITE);
        if (btnZoom1 != null) btnZoom1.setTextColor(Color.WHITE);
        if (btnZoom2 != null) btnZoom2.setTextColor(Color.WHITE);
        if (btnZoom3 != null) btnZoom3.setTextColor(Color.WHITE);

        if (zoomRatio < 0.8f && btnZoom05 != null) {
            btnZoom05.setTextColor(ContextCompat.getColor(this, R.color.brand_amber));
        } else if (zoomRatio >= 0.8f && zoomRatio < 1.6f && btnZoom1 != null) {
            btnZoom1.setTextColor(ContextCompat.getColor(this, R.color.brand_amber));
        } else if (zoomRatio >= 1.6f && zoomRatio < 2.6f && btnZoom2 != null) {
            btnZoom2.setTextColor(ContextCompat.getColor(this, R.color.brand_amber));
        } else if (zoomRatio >= 2.6f && btnZoom3 != null) {
            btnZoom3.setTextColor(ContextCompat.getColor(this, R.color.brand_amber));
        }
    }

    private void updateLensHud(float zoomRatio) {
        if (tvLensValue != null) {
            if (zoomRatio < 0.9f) tvLensValue.setText("UW");
            else if (zoomRatio <= 1.5f) tvLensValue.setText("WIDE");
            else if (zoomRatio <= 2.5f) tvLensValue.setText("TELE");
            else tvLensValue.setText("TELE 3x");
        }
    }

    private void setupModeCarousel() {
        tvModePhoto.setOnClickListener(v -> selectMode(QMenuController.Mode.PHOTO, tvModePhoto));
        tvModeVideo.setOnClickListener(v -> selectMode(QMenuController.Mode.VIDEO, tvModeVideo));
        tvModePro.setOnClickListener(v -> selectMode(QMenuController.Mode.PRO, tvModePro));
        tvModeCinema.setOnClickListener(v -> selectMode(QMenuController.Mode.CINEMA, tvModeCinema));
        tvModeSlowMo.setOnClickListener(v -> selectMode(QMenuController.Mode.SLO_MO, tvModeSlowMo));
        tvModeLapse.setOnClickListener(v -> selectMode(QMenuController.Mode.TIMELAPSE, tvModeLapse));
    }

    private void selectMode(QMenuController.Mode mode, TextView selectedTab) {
        if (recordingController != null && recordingController.isRecording()) {
            Toast.makeText(this, "Please stop recording before switching modes", Toast.LENGTH_SHORT).show();
            return;
        }
        if (timeLapseManager != null && timeLapseManager.isRecording()) {
            Toast.makeText(this, "Please stop timelapse before switching modes", Toast.LENGTH_SHORT).show();
            return;
        }
        cancelSelfTimer();
        HapticFeedbackManager.getInstance(this).performModeChange(selectedTab);
        this.currentAppMode = mode;
        if (qMenuController != null) {
            qMenuController.updateMode(mode);
            syncAllQMenuSettings(mode);
            QMenuController.TileConfig faceAfConfig = qMenuController.getTile(mode, "face_af");
            if (faceAfConfig != null && faceDetectionAnalyzer != null && faceOverlay != null) {
                if (faceAfConfig.currentValue.contains("OFF") || faceAfConfig.currentValue.contains("Center")) {
                    faceDetectionAnalyzer.setTrackingEnabled(false);
                    faceDetectionAnalyzer.clearTargetedTrackingId();
                    faceOverlay.clearFaces();
                    faceOverlay.setVisibility(View.GONE);
                } else {
                    faceDetectionAnalyzer.setTrackingEnabled(true);
                    faceOverlay.setVisibility(View.VISIBLE);
                }
            } else if (faceDetectionAnalyzer != null && faceOverlay != null) {
                faceDetectionAnalyzer.setTrackingEnabled(false);
                faceDetectionAnalyzer.clearTargetedTrackingId();
                faceOverlay.clearFaces();
                faceOverlay.setVisibility(View.GONE);
            }
        }

        // Reset text colors
        tvModePhoto.setTextColor(Color.parseColor("#80FFFFFF"));
        tvModeVideo.setTextColor(Color.parseColor("#80FFFFFF"));
        tvModePro.setTextColor(Color.parseColor("#80FFFFFF"));
        tvModeCinema.setTextColor(Color.parseColor("#80FFFFFF"));
        tvModeSlowMo.setTextColor(Color.parseColor("#80FFFFFF"));
        tvModeLapse.setTextColor(Color.parseColor("#80FFFFFF"));

        // Highlight selected tab in signature amber/orange color
        if (selectedTab != null) {
            selectedTab.setTextColor(ContextCompat.getColor(this, R.color.brand_amber));
        }
        boolean isEnteringPro = (mode == QMenuController.Mode.PRO);
        boolean wasPro = (proControlsRibbon.getVisibility() == View.VISIBLE);

        if (isEnteringPro != wasPro) {
            if (zoomButtons != null && zoomButtons.getParent() instanceof android.view.ViewGroup) {
                android.transition.TransitionSet transition = new android.transition.TransitionSet();
                transition.addTransition(new android.transition.ChangeBounds().setDuration(240).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)));
                transition.addTransition(new android.transition.Fade().setDuration(200));
                android.transition.TransitionManager.beginDelayedTransition((android.view.ViewGroup) zoomButtons.getParent(), transition);
            }

            if (isEnteringPro) {
                proControlsRibbon.setVisibility(View.VISIBLE);
                if (zoomButtons != null) {
                    zoomButtons.setVisibility(View.GONE);
                }
                updateProChipsHighlight();
                if (qMenuController != null && cameraController != null) {
                    if (cameraController.getFocusPeakingProcessor() != null) {
                        QMenuController.TileConfig peakTile = qMenuController.getTile(QMenuController.Mode.PRO, "peaking");
                        if (peakTile != null) {
                            cameraController.getFocusPeakingProcessor().setPeakingMode(peakTile.currentValue);
                        }
                    }
                    if (cameraController.getZebraStripesProcessor() != null) {
                        QMenuController.TileConfig zebraTile = qMenuController.getTile(QMenuController.Mode.PRO, "zebra");
                        if (zebraTile != null) {
                            cameraController.getZebraStripesProcessor().setZebraMode(zebraTile.currentValue);
                        }
                    }
                }
            } else {
                proControlsRibbon.setVisibility(View.GONE);
                if (zoomButtons != null) {
                    zoomButtons.setVisibility(View.VISIBLE);
                }
                dismissProWheel();
                if (cameraController != null) {
                    if (cameraController.getFocusPeakingProcessor() != null) {
                        cameraController.getFocusPeakingProcessor().setPeakingMode("OFF");
                    }
                    if (cameraController.getZebraStripesProcessor() != null) {
                        cameraController.getZebraStripesProcessor().setZebraMode("OFF");
                    }
                }
                if (focusPeakingOverlay != null) {
                    focusPeakingOverlay.clear();
                }
                if (zebraStripesOverlay != null) {
                    zebraStripesOverlay.clear();
                }
            }
        }

        if (currentAppMode == QMenuController.Mode.TIMELAPSE && mode != QMenuController.Mode.TIMELAPSE) {
            if (timeLapseManager != null && timeLapseManager.isRecording()) {
                timeLapseManager.stop();
                restoreTimelapseDisplay();
            }
        }

        // Update default frame line ratio for mode
        if (guidelinesOverlay != null) {
            if (mode == QMenuController.Mode.PHOTO) {
                guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_4_3);
            } else if (mode == QMenuController.Mode.CINEMA) {
                guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_239_1);
            } else {
                guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_16_9);
            }
        }

        // Update Shutter button icon and Top Quick Chip per mode
        if (recordingController != null) {
            recordingController.setSlowMotion(mode == QMenuController.Mode.SLO_MO);
        }

        // Audio VU Meter: Active only in video production modes (VIDEO, PRO, CINEMA)
        boolean isAudioMode = (mode == QMenuController.Mode.VIDEO
                || mode == QMenuController.Mode.PRO
                || mode == QMenuController.Mode.CINEMA);

        boolean isVuTileOn = true;
        if (qMenuController != null && isAudioMode) {
            QMenuController.TileConfig vuTile = qMenuController.getTile(mode, "vu_meter");
            if (vuTile != null) {
                isVuTileOn = vuTile.currentValue.contains("ON");
            }
        }

        if (audioVuMeterView != null) {
            audioVuMeterView.setVisibility((isAudioMode && isVuTileOn) ? View.VISIBLE : View.GONE);
            if (qMenuController != null && isAudioMode) {
                QMenuController.TileConfig audioTile = qMenuController.getTile(mode, "audio");
                if (audioTile != null) {
                    boolean isMute = audioTile.currentValue.contains("Mute");
                    audioVuMeterView.setMuted(isMute);
                    if (audioLevelMonitor != null) audioLevelMonitor.setMuted(isMute);
                    if (recordingController != null) recordingController.setMuted(isMute);
                }
            }
        }

        if (isAudioMode && isVuTileOn) {
            if (audioLevelMonitor != null && (recordingController == null || !recordingController.isRecording())) {
                audioLevelMonitor.start();
            }
        } else {
            if (audioLevelMonitor != null) {
                audioLevelMonitor.stop();
            }
        }

        // Exposure Scopes (RGB Histogram / Waveform): apply setting for newly selected mode
        if (qMenuController != null) {
            QMenuController.TileConfig scopeTile = qMenuController.getTile(mode, "scope");
            if (scopeTile != null) {
                if (cameraController != null && cameraController.getExposureScopesProcessor() != null) {
                    cameraController.getExposureScopesProcessor().setScopeModeByString(scopeTile.currentValue);
                }
                if (exposureScopesView != null) {
                    exposureScopesView.setScopeMode(scopeTile.currentValue);
                }
            }
        }

        if (mode == QMenuController.Mode.PHOTO) {
            btnRecord.setImageResource(R.drawable.ic_shutter_photo);
            currentFps = 30;
            updatePhotoHudChip();
        } else if (mode == QMenuController.Mode.CINEMA) {
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            if (qMenuController != null) {
                QMenuController.TileConfig resTile = qMenuController.getTile(QMenuController.Mode.CINEMA, "res_fps");
                if (resTile != null) {
                    if (resTile.currentValue.contains("4K")) currentResolution = "4K UHD";
                    else if (resTile.currentValue.contains("720")) currentResolution = "720p HD";
                    else currentResolution = "1080p FHD";

                    if (resTile.currentValue.contains("120")) currentFps = 120;
                    else if (resTile.currentValue.contains("60")) currentFps = 60;
                    else if (resTile.currentValue.contains("30")) currentFps = 30;
                    else currentFps = 24;
                } else {
                    currentResolution = "4K UHD";
                    currentFps = 24;
                }
                QMenuController.TileConfig lutTile = qMenuController.getTile(QMenuController.Mode.CINEMA, "lut");
                if (lutTile != null) {
                    applyQMenuSetting("lut", lutTile.currentValue);
                }
            } else {
                currentResolution = "4K UHD";
                currentFps = 24;
            }
            String cleanRes = currentResolution.replace(" UHD", "").replace(" FHD", "").replace(" HD", "");
            chipResFps.setText(cleanRes + " " + currentFps);
            if (cameraController != null) {
                cameraController.setCinemaMode(true);
            }
            if (qMenuController != null && cinematicBokehProcessor != null) {
                QMenuController.TileConfig apTile = qMenuController.getTile(QMenuController.Mode.CINEMA, "aperture");
                if (apTile != null) {
                    cinematicBokehProcessor.setAperture(CinematicBokehProcessor.parseAperture(apTile.currentValue));
                } else {
                    cinematicBokehProcessor.setAperture(CinematicBokehProcessor.Aperture.F1_4);
                }
            }
        } else if (mode == QMenuController.Mode.SLO_MO) {
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            if (qMenuController != null) {
                QMenuController.TileConfig resTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "res");
                if (resTile != null) {
                    currentResolution = resTile.currentValue;
                } else {
                    currentResolution = "720p HD";
                }
                QMenuController.TileConfig speedTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "speed");
                if (speedTile != null) {
                    if (speedTile.currentValue.contains("240")) currentFps = 240;
                    else if (speedTile.currentValue.contains("120")) currentFps = 120;
                    else currentFps = 60;
                } else {
                    currentFps = 120;
                }
                if (cameraController != null && cameraController.getCapabilityManager() != null) {
                    DeviceCapabilityManager caps = cameraController.getCapabilityManager();
                    if (!caps.isFpsSupportedForResolution(currentResolution, currentFps + " FPS")) {
                        String fallback = caps.getFallbackFpsForResolution(currentResolution, currentFps + " FPS");
                        if (fallback.contains("120")) currentFps = 120;
                        else if (fallback.contains("60")) currentFps = 60;
                        else currentFps = 30;
                    }
                }
                QMenuController.TileConfig guideTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "guide");
                if (guideTile != null) {
                    applyQMenuSetting("guide", guideTile.currentValue);
                }
                QMenuController.TileConfig gridTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "grid");
                if (gridTile != null) {
                    applyQMenuSetting("grid", gridTile.currentValue);
                }
                QMenuController.TileConfig levelTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "level");
                if (levelTile != null) {
                    applyQMenuSetting("level", levelTile.currentValue);
                }
                QMenuController.TileConfig centerTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "center_mark");
                if (centerTile != null) {
                    applyQMenuSetting("center_mark", centerTile.currentValue);
                }
                QMenuController.TileConfig oisTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "ois");
                if (oisTile != null) {
                    applyQMenuSetting("ois", oisTile.currentValue);
                }
                QMenuController.TileConfig torchTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "torch");
                if (torchTile != null) {
                    applyQMenuSetting("torch", torchTile.currentValue);
                }
            } else {
                currentResolution = "720p HD";
                currentFps = 120;
            }
            int multiplier = Math.max(1, currentFps / 30);
            chipResFps.setText(currentResolution + " " + currentFps + "fps (" + multiplier + "x)");
        } else if (mode == QMenuController.Mode.TIMELAPSE) {
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            QMenuController.TileConfig resTile = qMenuController != null ? qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "res") : null;
            if (resTile != null) {
                currentResolution = resTile.currentValue;
            } else {
                currentResolution = "4K UHD";
            }
            if (timeLapseManager != null) {
                timeLapseManager.setResolution(currentResolution);
            }
            QMenuController.TileConfig speedTile = qMenuController != null ? qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "speed") : null;
            String speedVal = speedTile != null ? speedTile.currentValue : "3s (90x)";
            int intervalSec = 3;
            if (speedVal.contains("1s")) intervalSec = 1;
            else if (speedVal.contains("5s")) intervalSec = 5;
            else if (speedVal.contains("10s")) intervalSec = 10;
            else if (speedVal.contains("30s")) intervalSec = 30;
            if (timeLapseManager != null) {
                timeLapseManager.setIntervalSeconds(intervalSec);
            }
            int mult = intervalSec * 30;
            String cleanRes = currentResolution.replace(" UHD", "").replace(" FHD", "").replace(" HD", "");
            chipResFps.setText(cleanRes + " " + intervalSec + "s (" + mult + "x)");

            // Sync other tiles for Timelapse
            if (qMenuController != null) {
                QMenuController.TileConfig durationTile = qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "duration");
                if (durationTile != null) applyQMenuSetting("duration", durationTile.currentValue);

                QMenuController.TileConfig aeTile = qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "ae_smooth");
                if (aeTile != null) applyQMenuSetting("ae_smooth", aeTile.currentValue);

                QMenuController.TileConfig guideTile = qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "guide");
                if (guideTile != null) applyQMenuSetting("guide", guideTile.currentValue);

                QMenuController.TileConfig gridTile = qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "grid");
                if (gridTile != null) applyQMenuSetting("grid", gridTile.currentValue);

                QMenuController.TileConfig levelTile = qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "level");
                if (levelTile != null) applyQMenuSetting("level", levelTile.currentValue);

                QMenuController.TileConfig centerTile = qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "center_mark");
                if (centerTile != null) applyQMenuSetting("center_mark", centerTile.currentValue);

                QMenuController.TileConfig dimTile = qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "screen_dim");
                if (dimTile != null) applyQMenuSetting("screen_dim", dimTile.currentValue);

                QMenuController.TileConfig torchTile = qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "torch");
                if (torchTile != null) applyQMenuSetting("torch", torchTile.currentValue);
            }
            if (cameraController != null && cameraController.getImageCapture() != null && timeLapseManager != null) {
                timeLapseManager.bind(cameraController.getCameraControl(), cameraController.getCameraInfo(), cameraController.getImageCapture());
            }
        } else if (mode == QMenuController.Mode.PRO) {
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            if (qMenuController != null) {
                QMenuController.TileConfig rfTile = qMenuController.getTile(QMenuController.Mode.PRO, "res_fps");
                if (rfTile != null) {
                    String val = rfTile.currentValue;
                    if (val.contains("4K")) currentResolution = "4K UHD";
                    else if (val.contains("720")) currentResolution = "720p HD";
                    else currentResolution = "1080p FHD";

                    if (val.contains("120")) currentFps = 120;
                    else if (val.contains("60")) currentFps = 60;
                    else if (val.contains("30")) currentFps = 30;
                    else currentFps = 24;
                } else {
                    currentResolution = "4K UHD";
                    currentFps = 60;
                }
                QMenuController.TileConfig lutTile = qMenuController.getTile(QMenuController.Mode.PRO, "lut");
                if (lutTile != null) {
                    applyQMenuSetting("lut", lutTile.currentValue);
                }
            } else {
                currentResolution = "4K UHD";
                currentFps = 60;
            }
            String cleanRes = currentResolution.replace(" UHD", "").replace(" FHD", "").replace(" HD", "");
            chipResFps.setText(cleanRes + " " + currentFps + "fps");
        } else {
            // Mode.VIDEO
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            if (qMenuController != null) {
                QMenuController.TileConfig resTile = qMenuController.getTile(QMenuController.Mode.VIDEO, "res");
                if (resTile != null) {
                    currentResolution = resTile.currentValue;
                } else {
                    currentResolution = "4K UHD";
                }
                QMenuController.TileConfig fpsTile = qMenuController.getTile(QMenuController.Mode.VIDEO, "fps");
                if (fpsTile != null) {
                    String val = fpsTile.currentValue;
                    if (val.contains("60")) currentFps = 60;
                    else if (val.contains("30")) currentFps = 30;
                    else if (val.contains("24")) currentFps = 24;
                    else currentFps = 30;
                } else {
                    currentFps = 60;
                }
                QMenuController.TileConfig lutTile = qMenuController.getTile(QMenuController.Mode.VIDEO, "lut");
                if (lutTile != null) {
                    applyQMenuSetting("lut", lutTile.currentValue);
                }
            } else {
                currentResolution = "4K UHD";
                currentFps = 60;
            }
            chipResFps.setText(currentResolution + " " + currentFps + "fps");
        }

        if (mode != QMenuController.Mode.CINEMA) {
            if (cameraController != null) {
                cameraController.setCinemaMode(false);
            }
            if (cinematicBokehProcessor != null) {
                cinematicBokehProcessor.setAperture(CinematicBokehProcessor.Aperture.OFF);
            }
            if (bokehOverlay != null) {
                bokehOverlay.clear();
            }
        }

        if (recordingController != null && !recordingController.isRecording()
                && (timeLapseManager == null || !timeLapseManager.isRecording())) {
            updateGalleryThumbnail();
        }

        if (mode == QMenuController.Mode.SLO_MO) {
            if (isHighSpeedSupportedOnDevice) {
                isHighSpeedModeActive = true;
                try {
                    androidx.camera.lifecycle.ProcessCameraProvider.getInstance(this).get().unbindAll();
                } catch (Exception ignored) {}
                if (previewView != null) previewView.setVisibility(View.GONE);
                if (slomoSurfaceView != null) slomoSurfaceView.setVisibility(View.VISIBLE);

                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (currentAppMode == QMenuController.Mode.SLO_MO && isHighSpeedModeActive && highSpeedSlowMoManager != null && slomoSurfaceView != null) {
                        highSpeedSlowMoManager.start(slomoSurfaceView, currentResolution, currentFps);
                    }
                }, 250);
            } else {
                isHighSpeedModeActive = false;
                if (slomoSurfaceView != null) slomoSurfaceView.setVisibility(View.GONE);
                if (previewView != null) previewView.setVisibility(View.VISIBLE);
                startCameraSource();
            }
        } else {
            if (isHighSpeedModeActive && highSpeedSlowMoManager != null) {
                isHighSpeedModeActive = false;
                highSpeedSlowMoManager.stop();
            }
            if (slomoSurfaceView != null) slomoSurfaceView.setVisibility(View.GONE);
            if (previewView != null) previewView.setVisibility(View.VISIBLE);
            startCameraSource();
        }
    }

    private void updatePhotoHudChip() {
        if (chipResFps != null) {
            chipResFps.setText(currentPhotoRatio + " " + currentPhotoFormat);
        }
    }

    private void handleCustomLutPicked(Uri uri) {
        String displayName = "Custom.cube";
        try (android.database.Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (nameIndex != -1) {
                    displayName = cursor.getString(nameIndex);
                }
            }
        } catch (Exception ignored) {}

        boolean success = FilmSimulationProfile.loadCustomLut(this, uri, displayName);
        if (success) {
            String lutName = FilmSimulationProfile.getCustomLutName();
            if (cameraController != null) {
                cameraController.setFilmProfile(FilmSimulationProfile.ProfileType.CUSTOM, 1.0f);
            }
            if (uiPanelController != null) {
                uiPanelController.updateCustomLutDisplay(lutName);
            }
            if (qMenuController != null) {
                qMenuController.updateTileValue(currentAppMode, "lut", "Custom LUT");
            }
            Toast.makeText(this, "Loaded 3D LUT: " + lutName, Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Failed to parse .cube file", Toast.LENGTH_SHORT).show();
        }
    }

    private void applyQMenuSetting(String settingId, String newValue) {
        switch (settingId) {
            case "format":
                if (newValue.contains("RAW + JPEG")) {
                    currentPhotoFormat = "RAW+JPG";
                } else if (newValue.contains("RAW")) {
                    currentPhotoFormat = "RAW";
                } else {
                    currentPhotoFormat = "JPEG";
                }

                if (isFrontCamera && !"JPEG".equals(currentPhotoFormat)) {
                    Toast.makeText(this, "Front camera does not support RAW capture", Toast.LENGTH_SHORT).show();
                    currentPhotoFormat = "JPEG";
                    if (qMenuController != null) {
                        qMenuController.updateTileValue(QMenuController.Mode.PHOTO, "format", "JPEG");
                    }
                }

                if (cameraController != null) {
                    if ("RAW+JPG".equals(currentPhotoFormat)) {
                        cameraController.setPhotoFormat(CameraController.PhotoFormat.RAW_JPEG);
                    } else if ("RAW".equals(currentPhotoFormat)) {
                        cameraController.setPhotoFormat(CameraController.PhotoFormat.RAW);
                    } else {
                        cameraController.setPhotoFormat(CameraController.PhotoFormat.JPEG);
                    }
                }

                if (currentAppMode == QMenuController.Mode.PHOTO) {
                    updatePhotoHudChip();
                    startCameraSource();
                }
                break;
            case "res":
                currentResolution = newValue;
                if (currentAppMode == QMenuController.Mode.TIMELAPSE) {
                    if (timeLapseManager != null) {
                        timeLapseManager.setResolution(currentResolution);
                    }
                    QMenuController.TileConfig speedTile = qMenuController != null ? qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "speed") : null;
                    String speedVal = speedTile != null ? speedTile.currentValue : "3s (90x)";
                    int intervalSec = 3;
                    if (speedVal.contains("1s")) intervalSec = 1;
                    else if (speedVal.contains("5s")) intervalSec = 5;
                    else if (speedVal.contains("10s")) intervalSec = 10;
                    else if (speedVal.contains("30s")) intervalSec = 30;
                    int mult = intervalSec * 30;
                    String cleanRes = currentResolution.replace(" UHD", "").replace(" FHD", "").replace(" HD", "");
                    chipResFps.setText(cleanRes + " " + intervalSec + "s (" + mult + "x)");
                    if (qMenuController != null) {
                        qMenuController.setSelectedResolution(currentResolution);
                    }
                    startCameraSource();
                    break;
                }

                if (cameraController != null && cameraController.getCapabilityManager() != null) {
                    DeviceCapabilityManager caps = cameraController.getCapabilityManager();
                    if (!caps.isFpsSupportedForResolution(currentResolution, currentFps + " FPS")) {
                        String fallback = caps.getFallbackFpsForResolution(currentResolution, currentFps + " FPS");
                        if (fallback.contains("120")) currentFps = 120;
                        else if (fallback.contains("60")) currentFps = 60;
                        else if (fallback.contains("30")) currentFps = 30;
                        else if (fallback.contains("24")) currentFps = 24;
                    }
                }
                if (qMenuController != null) {
                    qMenuController.setSelectedResolution(currentResolution);
                }
                if (currentAppMode == QMenuController.Mode.SLO_MO) {
                    int factor = Math.max(1, currentFps / 30);
                    chipResFps.setText(currentResolution + " " + currentFps + "fps (" + factor + "x)");
                    if (isHighSpeedModeActive && highSpeedSlowMoManager != null && slomoSurfaceView != null) {
                        highSpeedSlowMoManager.start(slomoSurfaceView, currentResolution, currentFps);
                    }
                } else {
                    chipResFps.setText(currentResolution + " " + currentFps);
                    startCameraSource();
                }
                break;
            case "fps":
                if (newValue.contains("120")) currentFps = 120;
                else if (newValue.contains("60")) currentFps = 60;
                else if (newValue.contains("24")) currentFps = 24;
                else currentFps = 30;
                chipResFps.setText(currentResolution + " " + currentFps);
                startCameraSource();
                break;
            case "speed":
                if (currentAppMode == QMenuController.Mode.SLO_MO) {
                    if (newValue.contains("240")) currentFps = 240;
                    else if (newValue.contains("120")) currentFps = 120;
                    else currentFps = 60;
                    int factor = Math.max(1, currentFps / 30);
                    chipResFps.setText(currentResolution + " " + currentFps + "fps (" + factor + "x)");
                    if (isHighSpeedModeActive && highSpeedSlowMoManager != null && slomoSurfaceView != null) {
                        highSpeedSlowMoManager.start(slomoSurfaceView, currentResolution, currentFps);
                    } else {
                        startCameraSource();
                    }
                } else if (currentAppMode == QMenuController.Mode.TIMELAPSE) {
                    int intervalSec = 3;
                    if (newValue.contains("1s")) intervalSec = 1;
                    else if (newValue.contains("3s")) intervalSec = 3;
                    else if (newValue.contains("5s")) intervalSec = 5;
                    else if (newValue.contains("10s")) intervalSec = 10;
                    else if (newValue.contains("30s")) intervalSec = 30;
                    if (timeLapseManager != null) {
                        timeLapseManager.setIntervalSeconds(intervalSec);
                    }
                    int mult = intervalSec * 30;
                    String cleanRes = currentResolution.replace(" UHD", "").replace(" FHD", "").replace(" HD", "");
                    chipResFps.setText(cleanRes + " " + intervalSec + "s (" + mult + "x)");
                }
                break;
            case "res_fps":
                if (newValue.contains("4K")) {
                    currentResolution = "4K UHD";
                } else if (newValue.contains("720p") || newValue.contains("HD")) {
                    currentResolution = "720p HD";
                } else {
                    currentResolution = "1080p FHD";
                }

                if (newValue.contains("120")) {
                    currentFps = 120;
                } else if (newValue.contains("60")) {
                    currentFps = 60;
                } else if (newValue.contains("24")) {
                    currentFps = 24;
                } else {
                    currentFps = 30;
                }

                if (cameraController != null && cameraController.getCapabilityManager() != null) {
                    DeviceCapabilityManager caps = cameraController.getCapabilityManager();
                    if (!caps.isFpsSupportedForResolution(currentResolution, currentFps + " FPS")) {
                        String fallback = caps.getFallbackFpsForResolution(currentResolution, currentFps + " FPS");
                        if (fallback.contains("60")) currentFps = 60;
                        else if (fallback.contains("30")) currentFps = 30;
                        else if (fallback.contains("24")) currentFps = 24;
                        else if (fallback.contains("120")) currentFps = 120;
                    }
                }

                if (qMenuController != null) {
                    qMenuController.setSelectedResolution(currentResolution);
                }

                String cleanResStr = currentResolution.replace(" UHD", "").replace(" FHD", "").replace(" HD", "");
                chipResFps.setText(cleanResStr + " " + currentFps + "fps");
                startCameraSource();
                break;
            case "guide":
            case "ratio":
                if (newValue.contains("16:9")) currentPhotoRatio = "16:9";
                else if (newValue.contains("2.39:1") || newValue.contains("Anamorphic")) currentPhotoRatio = "2.39:1";
                else if (newValue.contains("9:16") || newValue.contains("Reel")) currentPhotoRatio = "9:16";
                else if (newValue.contains("1:1") || newValue.contains("Square")) currentPhotoRatio = "1:1";
                else if (newValue.contains("3:2")) currentPhotoRatio = "3:2";
                else if (newValue.contains("4:3") || newValue.contains("Full")) currentPhotoRatio = "4:3";

                if (currentAppMode == QMenuController.Mode.PHOTO) {
                    updatePhotoHudChip();
                }

                if (guidelinesOverlay != null) {
                    if (newValue.contains("16:9")) guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_16_9);
                    else if (newValue.contains("2.39:1") || newValue.contains("Anamorphic")) guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_239_1);
                    else if (newValue.contains("9:16") || newValue.contains("Reel")) guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_9_16);
                    else if (newValue.contains("1:1") || newValue.contains("Square")) guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_1_1);
                    else if (newValue.contains("3:2")) guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_3_2);
                    else if (newValue.contains("4:3") || newValue.contains("Full") || newValue.contains("3:4")) guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.RATIO_4_3);
                    else guidelinesOverlay.setFrameLineRatio(GuidelinesOverlayView.FrameLineRatio.NONE);
                }
                break;
            case "grid":
                if (guidelinesOverlay != null) {
                    if (newValue.contains("Rule of 3rds")) guidelinesOverlay.setGridType(GuidelinesOverlayView.GridType.RULE_OF_THIRDS);
                    else if (newValue.contains("Phi Grid")) guidelinesOverlay.setGridType(GuidelinesOverlayView.GridType.PHI_GRID);
                    else if (newValue.contains("Fibonacci")) guidelinesOverlay.setGridType(GuidelinesOverlayView.GridType.FIBONACCI_SPIRAL);
                    else if (newValue.contains("Golden Triangle")) guidelinesOverlay.setGridType(GuidelinesOverlayView.GridType.GOLDEN_TRIANGLE);
                    else if (newValue.contains("Diagonal Phi")) guidelinesOverlay.setGridType(GuidelinesOverlayView.GridType.DIAGONAL_PHI);
                    else {
                        guidelinesOverlay.setGridType(GuidelinesOverlayView.GridType.NONE);
                    }
                }
                break;
            case "duration":
                if (timeLapseManager != null) {
                    int clipSec = 0;
                    if (newValue.contains("10s")) clipSec = 10;
                    else if (newValue.contains("30s")) clipSec = 30;
                    else if (newValue.contains("60s")) clipSec = 60;
                    timeLapseManager.setTargetClipLengthSeconds(clipSec);
                }
                break;
            case "ae_smooth":
                if (timeLapseManager != null) {
                    if (newValue.contains("Lock")) {
                        timeLapseManager.setAeMode(TimeLapseManager.AeMode.FIXED_LOCK);
                    } else if (newValue.contains("Auto")) {
                        timeLapseManager.setAeMode(TimeLapseManager.AeMode.AUTO);
                    } else {
                        timeLapseManager.setAeMode(TimeLapseManager.AeMode.ANTI_FLICKER);
                    }
                }
                break;
            case "screen_dim":
                currentScreenDimSetting = newValue;
                break;
            case "level":
                if (guidelinesOverlay != null) {
                    boolean enableLevel = newValue.contains("ON") || newValue.contains("Leveler");
                    guidelinesOverlay.setShowStraighten(enableLevel);
                }
                break;
            case "center_mark":
                if (guidelinesOverlay != null) {
                    boolean enableCenter = newValue.contains("ON") || newValue.contains("Center");
                    guidelinesOverlay.setShowCenterMark(enableCenter);
                }
                break;
            case "audio":
                boolean isMute = newValue.contains("Mute");
                if (audioVuMeterView != null) {
                    audioVuMeterView.setMuted(isMute);
                }
                if (audioLevelMonitor != null) {
                    audioLevelMonitor.setMuted(isMute);
                }
                if (audioDeviceManager != null && recordingController != null) {
                    if (isMute) {
                        audioDeviceManager.setAudioMode(AudioDeviceManager.AudioInputMode.MUTE);
                        recordingController.setMuted(true);
                        Toast.makeText(this, "Audio Muted (Silent Video)", Toast.LENGTH_SHORT).show();
                    } else if (newValue.contains("External") || newValue.contains("BT")) {
                        audioDeviceManager.setAudioMode(AudioDeviceManager.AudioInputMode.EXTERNAL_BT);
                        recordingController.setMuted(false);
                        String desc = audioDeviceManager.getConnectedMicDescription();
                        Toast.makeText(this, "Audio Input: " + desc, Toast.LENGTH_SHORT).show();
                    } else {
                        audioDeviceManager.setAudioMode(AudioDeviceManager.AudioInputMode.INTERNAL);
                        recordingController.setMuted(false);
                        Toast.makeText(this, "Audio Input: Stereo Internal", Toast.LENGTH_SHORT).show();
                    }
                }
                break;
            case "vu_meter":
                boolean showVu = newValue.contains("ON");
                if (audioVuMeterView != null) {
                    audioVuMeterView.setVisibility(showVu ? View.VISIBLE : View.GONE);
                }
                if (showVu) {
                    if (audioLevelMonitor != null && (recordingController == null || !recordingController.isRecording())) {
                        audioLevelMonitor.start();
                    }
                    Toast.makeText(this, "Audio VU Meter ON", Toast.LENGTH_SHORT).show();
                } else {
                    if (audioLevelMonitor != null) {
                        audioLevelMonitor.stop();
                    }
                    Toast.makeText(this, "Audio VU Meter OFF", Toast.LENGTH_SHORT).show();
                }
                break;
            case "lut":
                FilmSimulationProfile.ProfileType chosenProfile;
                if (newValue.contains("Kodak")) chosenProfile = FilmSimulationProfile.ProfileType.KODAK_2383;
                else if (newValue.contains("Teal")) chosenProfile = FilmSimulationProfile.ProfileType.TEAL_AND_ORANGE;
                else if (newValue.contains("Fuji")) chosenProfile = FilmSimulationProfile.ProfileType.FUJI_ETERNA;
                else if (newValue.contains("Log")) chosenProfile = FilmSimulationProfile.ProfileType.CINE_LOG;
                else if (newValue.contains("Noir") || newValue.contains("Mono")) chosenProfile = FilmSimulationProfile.ProfileType.MONOCHROME_NOIR;
                else if (newValue.contains("Custom") && FilmSimulationProfile.hasCustomLut()) chosenProfile = FilmSimulationProfile.ProfileType.CUSTOM;
                else chosenProfile = FilmSimulationProfile.ProfileType.NATURAL;

                if (cameraController != null) {
                    cameraController.setFilmProfile(chosenProfile, 1.0f);
                }
                break;
            case "aperture":
                if (cinematicBokehProcessor != null) {
                    CinematicBokehProcessor.Aperture ap = CinematicBokehProcessor.parseAperture(newValue);
                    cinematicBokehProcessor.setAperture(ap);
                    if (ap == CinematicBokehProcessor.Aperture.OFF && bokehOverlay != null) {
                        bokehOverlay.clear();
                    }
                }
                break;
            case "timer":
                if (newValue.contains("3s")) selfTimerSeconds = 3;
                else if (newValue.contains("5s")) selfTimerSeconds = 5;
                else if (newValue.contains("10s")) selfTimerSeconds = 10;
                else selfTimerSeconds = 0;
                cancelSelfTimer();
                break;
            case "flash":
                if (cameraController != null) {
                    if (newValue.contains("Always ON") || newValue.contains("Torch")) {
                        cameraController.setTorchEnabled(true);
                        cameraController.setFlashMode(ImageCapture.FLASH_MODE_OFF);
                    } else if (newValue.contains("Flash ON")) {
                        cameraController.setTorchEnabled(false);
                        cameraController.setFlashMode(ImageCapture.FLASH_MODE_ON);
                    } else if (newValue.contains("Flash OFF")) {
                        cameraController.setTorchEnabled(false);
                        cameraController.setFlashMode(ImageCapture.FLASH_MODE_OFF);
                    } else { // "Auto"
                        cameraController.setTorchEnabled(false);
                        cameraController.setFlashMode(ImageCapture.FLASH_MODE_AUTO);
                    }
                }
                break;
            case "hdr":
                if (cameraController != null) {
                    cameraController.setHdrMode(newValue);
                }
                break;
            case "torch":
                boolean enableTorch = newValue.contains("ON") || newValue.contains("Boost");
                if (currentAppMode == QMenuController.Mode.SLO_MO && isHighSpeedModeActive && highSpeedSlowMoManager != null) {
                    highSpeedSlowMoManager.setTorch(enableTorch);
                } else if (cameraController != null) {
                    cameraController.setTorchEnabled(enableTorch);
                }
                break;
            case "face_af":
                if (faceDetectionAnalyzer != null && faceOverlay != null) {
                    if (newValue.contains("OFF")) {
                        faceDetectionAnalyzer.setTrackingEnabled(false);
                        faceDetectionAnalyzer.clearTargetedTrackingId();
                        faceOverlay.clearFaces();
                        faceOverlay.setVisibility(View.GONE);
                    } else if (newValue.contains("Center Point")) {
                        faceDetectionAnalyzer.setTrackingEnabled(false);
                        faceDetectionAnalyzer.clearTargetedTrackingId();
                        faceOverlay.clearFaces();
                        faceOverlay.setVisibility(View.GONE);
                        if (cameraController != null && previewView != null) {
                            cameraController.tapToFocus(previewView.getWidth() / 2f, previewView.getHeight() / 2f);
                            if (focusIndicatorView != null) {
                                focusIndicatorView.showTapFocus(previewView.getWidth() / 2f, previewView.getHeight() / 2f);
                            }
                        }
                    } else { // "Face Track ON" / "Eye-AF Lock"
                        faceDetectionAnalyzer.setTrackingEnabled(true);
                        faceOverlay.setVisibility(View.VISIBLE);
                    }
                }
                break;
            case "peaking":
                if (cameraController != null && cameraController.getFocusPeakingProcessor() != null) {
                    cameraController.getFocusPeakingProcessor().setPeakingMode(newValue);
                    if (cameraController.isFocusAuto() && !newValue.contains("OFF")) {
                        Toast.makeText(this, "Focus Peaking active (visible when Focus is in Manual)", Toast.LENGTH_SHORT).show();
                    }
                }
                break;
            case "zebra":
                if (cameraController != null && cameraController.getZebraStripesProcessor() != null) {
                    cameraController.getZebraStripesProcessor().setZebraMode(newValue);
                }
                break;
            case "ois":
                DeviceCapabilityManager caps = (cameraController != null) ? cameraController.getCapabilityManager() : null;
                if (newValue.contains("OFF")) {
                    currentStabilizationMode = CameraController.StabilizationMode.OFF;
                    Toast.makeText(this, "Stabilization: OFF (Full Sensor FOV)", Toast.LENGTH_SHORT).show();
                } else if (newValue.contains("OIS")) {
                    currentStabilizationMode = CameraController.StabilizationMode.OIS;
                    Toast.makeText(this, "Optical OIS Active (Hardware Lens Stabilized, 0% Crop)", Toast.LENGTH_SHORT).show();
                } else if (newValue.contains("EIS")) {
                    currentStabilizationMode = CameraController.StabilizationMode.EIS;
                    boolean hasPreviewEis = (caps != null && caps.supportsPreviewEIS());
                    if (hasPreviewEis) {
                        Toast.makeText(this, "EIS Active: Live Preview & Recording Stabilized (10-15% Crop)", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "EIS Active: Recorded Video Stabilized (Live Preview Crop not supported by sensor)", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    currentStabilizationMode = CameraController.StabilizationMode.STEADY;
                    Toast.makeText(this, "Stabilization: " + newValue, Toast.LENGTH_SHORT).show();
                }
                if (cameraController != null) {
                    cameraController.setStabilizationMode(currentStabilizationMode);
                }
                break;
            case "scope":
                if (cameraController != null && cameraController.getExposureScopesProcessor() != null) {
                    cameraController.getExposureScopesProcessor().setScopeModeByString(newValue);
                }
                if (exposureScopesView != null) {
                    exposureScopesView.setScopeMode(newValue);
                }
                break;
        }
    }

    private void syncAllQMenuSettings(QMenuController.Mode mode) {
        if (qMenuController != null) {
            java.util.List<QMenuController.TileConfig> tiles = qMenuController.getTilesForMode(mode);
            if (tiles != null) {
                for (QMenuController.TileConfig tile : tiles) {
                    applyQMenuSetting(tile.id, tile.currentValue);
                }
            }
        }
    }

    private void handleRecordClick() {
        if (currentAppMode == QMenuController.Mode.PHOTO) {
            if (selfTimerSeconds > 0) {
                if (isCountingDown) {
                    cancelSelfTimer();
                } else {
                    startSelfTimerCountdown();
                }
            } else {
                takePhoto();
            }
        } else if (currentAppMode == QMenuController.Mode.TIMELAPSE) {
            if (timeLapseManager.isRecording()) {
                timeLapseManager.stop();
                btnRecord.setImageResource(R.drawable.ic_rec_idle);
                restoreTimelapseDisplay();
            } else {
                if (cameraController != null && cameraController.getImageCapture() != null) {
                    timeLapseManager.bind(cameraController.getCameraControl(), cameraController.getCameraInfo(), cameraController.getImageCapture());
                }
                timeLapseManager.start();
                btnRecord.setImageResource(R.drawable.ic_rec_stop);
                startTimelapseTimer();
                scheduleTimelapseScreenDim();
            }
        } else if (currentAppMode == QMenuController.Mode.SLO_MO && isHighSpeedModeActive && highSpeedSlowMoManager != null) {
            if (highSpeedSlowMoManager.isRecording()) {
                highSpeedSlowMoManager.stopRecording();
            } else {
                highSpeedSlowMoManager.startRecording();
            }
        } else {
            if (isSwitchingCamera) {
                isSwitchingCamera = false;
                if (btnFlip != null) btnFlip.setEnabled(true);
                Toast.makeText(this, "Stopping recording...", Toast.LENGTH_SHORT).show();
                recordingController.finishSessionImmediately(currentFps);
                return;
            }
            if (recordingController.isRecording()) {
                recordingController.stopRecording(currentFps);
            } else {
                recordingController.startRecording();
            }
        }
    }

    private void startSelfTimerCountdown() {
        if (isCountingDown) return;
        isCountingDown = true;
        countdownRemaining = selfTimerSeconds;

        if (tvSelfTimerCountdown != null) {
            tvSelfTimerCountdown.setText(String.valueOf(countdownRemaining));
            tvSelfTimerCountdown.setVisibility(View.VISIBLE);
            animateCountdownTick();
        }

        countdownRunnable = new Runnable() {
            @Override
            public void run() {
                countdownRemaining--;
                if (countdownRemaining > 0) {
                    if (tvSelfTimerCountdown != null) {
                        tvSelfTimerCountdown.setText(String.valueOf(countdownRemaining));
                        animateCountdownTick();
                    }
                    countdownHandler.postDelayed(this, 1000);
                } else {
                    // Countdown complete -> capture photo
                    isCountingDown = false;
                    if (tvSelfTimerCountdown != null) {
                        tvSelfTimerCountdown.setVisibility(View.GONE);
                    }
                    takePhoto();
                }
            }
        };

        countdownHandler.postDelayed(countdownRunnable, 1000);
    }

    private void animateCountdownTick() {
        if (tvSelfTimerCountdown == null) return;
        HapticFeedbackManager.getInstance(this).performDialTick(tvSelfTimerCountdown);
        tvSelfTimerCountdown.setScaleX(1.35f);
        tvSelfTimerCountdown.setScaleY(1.35f);
        tvSelfTimerCountdown.setAlpha(0.6f);
        tvSelfTimerCountdown.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .alpha(1.0f)
                .setDuration(300)
                .start();
    }

    private void cancelSelfTimer() {
        if (isCountingDown) {
            isCountingDown = false;
            if (countdownRunnable != null) {
                countdownHandler.removeCallbacks(countdownRunnable);
            }
            if (tvSelfTimerCountdown != null) {
                tvSelfTimerCountdown.setVisibility(View.GONE);
            }
        }
    }

    private void takePhoto() {
        if (cameraController == null) return;
        long timestamp = System.currentTimeMillis();
        CameraController.PhotoFormat format = cameraController.getPhotoFormat();

        File rawFile = null;
        File jpegFile = null;
        if (format == CameraController.PhotoFormat.RAW_JPEG) {
            rawFile = new File(getExternalFilesDir(null), "IMG_" + timestamp + ".dng");
            jpegFile = new File(getExternalFilesDir(null), "IMG_" + timestamp + ".jpg");
        } else if (format == CameraController.PhotoFormat.RAW) {
            rawFile = new File(getExternalFilesDir(null), "IMG_" + timestamp + ".dng");
        } else {
            jpegFile = new File(getExternalFilesDir(null), "IMG_" + timestamp + ".jpg");
        }

        cameraController.capturePhoto(rawFile, jpegFile, new CameraController.PhotoCaptureCallback() {
            @Override
            public void onSuccess(List<File> savedFiles) {
                recordingController.savePhotosToGallery(savedFiles, new RecordingController.MultiPhotoCallback() {
                    @Override
                    public void onSuccess(List<Uri> uris) {
                        runOnUiThread(() -> {
                            String message = "Photo Saved!";
                            if (format == CameraController.PhotoFormat.RAW_JPEG) {
                                message = "RAW + JPEG Saved!";
                            } else if (format == CameraController.PhotoFormat.RAW) {
                                message = "RAW (DNG) Saved!";
                            }
                            Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();

                            Uri thumbUri = (uris != null && !uris.isEmpty()) ? uris.get(uris.size() - 1) : null;
                            if (thumbUri != null) {
                                latestSavedUri = thumbUri;
                                updateGalleryThumbnail(thumbUri);
                            }
                        });
                    }

                    @Override
                    public void onError(String error) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Error: " + error, Toast.LENGTH_SHORT).show());
                    }
                });
            }

            @Override
            public void onError(Exception exception) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "Capture failed: " + exception.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private void toggleCamera() {
        if (timeLapseManager != null && timeLapseManager.isRecording()) {
            Toast.makeText(this, "Stop time-lapse before flipping camera", Toast.LENGTH_SHORT).show();
            return;
        }

        if (isSwitchingCamera) {
            return;
        }

        if (recordingController != null && recordingController.isRecording()) {
            if (currentAppMode == QMenuController.Mode.SLO_MO) {
                recordingController.stopRecording(currentFps);
                performCameraSwitch();
                return;
            }
            isSwitchingCamera = true;
            if (btnFlip != null) btnFlip.setEnabled(false);
            Toast.makeText(this, "Switching camera...", Toast.LENGTH_SHORT).show();
            recordingController.stopCurrentSegment(currentFps, false);
            return;
        }

        performCameraSwitch();
    }

    private void performCameraSwitch() {
        isFrontCamera = !isFrontCamera;
        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setFrontCamera(isFrontCamera);
        if (cinematicBokehProcessor != null) cinematicBokehProcessor.setFrontCamera(isFrontCamera);

        if (isFrontCamera) {
            if (btnZoom05 != null) btnZoom05.setVisibility(View.GONE);
            if (btnZoom1 != null) setZoom(1.0f, btnZoom1, false);
            if (!"JPEG".equals(currentPhotoFormat)) {
                currentPhotoFormat = "JPEG";
                if (qMenuController != null) {
                    qMenuController.updateTileValue(QMenuController.Mode.PHOTO, "format", "JPEG");
                }
                updatePhotoHudChip();
            }
        } else {
            if (btnZoom05 != null) btnZoom05.setVisibility(View.VISIBLE);
        }

        startCameraSource();
    }

    private void startCameraSource() {
        androidx.camera.video.Quality quality = androidx.camera.video.Quality.FHD;
        if (currentResolution.contains("4K")) quality = androidx.camera.video.Quality.UHD;
        else if (currentResolution.contains("720")) quality = androidx.camera.video.Quality.HD;

        cameraController = new CameraController(this, this, previewView, faceDetectionAnalyzer, timeLapseManager, cameraExecutor, new CameraController.Callbacks() {
            @Override
            public void onCameraReady(CameraControl control, CameraInfo info, VideoCapture<Recorder> videoCapture, ImageCapture imageCapture) {
                recordingController.setVideoCapture(videoCapture);
                if (imageCapture != null && timeLapseManager != null) {
                    timeLapseManager.bind(control, info, imageCapture);
                }
                if (isSwitchingCamera) {
                    isSwitchingCamera = false;
                    runOnUiThread(() -> {
                        if (btnFlip != null) btnFlip.setEnabled(true);
                    });
                    recordingController.startRecording();
                }
                runOnUiThread(MainActivity.this::updateHudChip);
            }

            @Override
            public void onCapabilitiesUpdated(DeviceCapabilityManager capabilities) {
                runOnUiThread(() -> {
                    if (qMenuController != null) {
                        qMenuController.setSelectedResolution(currentResolution);
                        qMenuController.setCapabilityManager(capabilities);
                        QMenuController.TileConfig oisTile = qMenuController.getTile(currentAppMode, "ois");
                        if (oisTile != null) {
                            applyQMenuSetting("ois", oisTile.currentValue);
                        }
                    }
                    if (uiPanelController != null) {
                        uiPanelController.setCapabilityManager(capabilities);
                    }

                    // Adapt Zoom Pills dynamically
                    if (btnZoom05 != null) {
                        btnZoom05.setVisibility(capabilities.hasUltraWide() ? View.VISIBLE : View.GONE);
                    }
                    if (btnZoom2 != null) {
                        btnZoom2.setVisibility(capabilities.hasTelephoto() || capabilities.getMaxZoomRatio() >= 2.0f ? View.VISIBLE : View.GONE);
                    }
                    if (btnZoom3 != null) {
                        btnZoom3.setVisibility(capabilities.getMaxZoomRatio() >= 3.0f ? View.VISIBLE : View.GONE);
                    }

                    // Fallback resolution if selected resolution is unsupported by current sensor
                    if (currentResolution.contains("4K") && !capabilities.is4kSupported()) {
                        currentResolution = capabilities.is1080pSupported() ? "1080p FHD" : "720p HD";
                    } else if (currentResolution.contains("1080") && !capabilities.is1080pSupported()) {
                        currentResolution = "720p HD";
                    }
                    updateHudChip();
                });
            }

            @Override
            public void onCameraError(Exception e) {
                Log.e("MainActivity", "Camera Error: ", e);
                runOnUiThread(() -> {
                    String msg = e.getMessage();
                    if (msg == null || msg.contains("CameraUseCaseAdapter") || msg.contains("CameraException") || msg.contains("surface combination")) {
                        msg = "Camera stream adjusted for current lens";
                    }
                    Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                    if (isSwitchingCamera) {
                        isSwitchingCamera = false;
                        if (btnFlip != null) btnFlip.setEnabled(true);
                        if (recordingController != null && recordingController.hasClips()) {
                            recordingController.finishSessionImmediately(currentFps);
                        }
                    }
                });
            }
        });
        cameraController.setCinematicBokehProcessor(cinematicBokehProcessor);
        cameraController.setFocusPeakingOverlay(focusPeakingOverlay);
        cameraController.setZebraStripesOverlay(zebraStripesOverlay);
        if (qMenuController != null && currentAppMode == QMenuController.Mode.PRO) {
            QMenuController.TileConfig peakTile = qMenuController.getTile(QMenuController.Mode.PRO, "peaking");
            if (peakTile != null && cameraController.getFocusPeakingProcessor() != null) {
                cameraController.getFocusPeakingProcessor().setPeakingMode(peakTile.currentValue);
            }
            QMenuController.TileConfig zebraTile = qMenuController.getTile(QMenuController.Mode.PRO, "zebra");
            if (zebraTile != null && cameraController.getZebraStripesProcessor() != null) {
                cameraController.getZebraStripesProcessor().setZebraMode(zebraTile.currentValue);
            }
        } else if (qMenuController != null && currentAppMode == QMenuController.Mode.CINEMA && cinematicBokehProcessor != null) {
            QMenuController.TileConfig apTile = qMenuController.getTile(QMenuController.Mode.CINEMA, "aperture");
            if (apTile != null) {
                cinematicBokehProcessor.setAperture(CinematicBokehProcessor.parseAperture(apTile.currentValue));
            } else {
                cinematicBokehProcessor.setAperture(CinematicBokehProcessor.Aperture.F1_4);
            }
        }

        // Live Scopes (RGB Histogram / Waveform Monitor) Engine
        if (cameraController.getExposureScopesProcessor() != null) {
            cameraController.getExposureScopesProcessor().setListener(data -> {
                if (exposureScopesView != null) {
                    exposureScopesView.setScopeData(data);
                }
            });
            if (qMenuController != null) {
                QMenuController.TileConfig scopeTile = qMenuController.getTile(currentAppMode, "scope");
                if (scopeTile != null) {
                    cameraController.getExposureScopesProcessor().setScopeModeByString(scopeTile.currentValue);
                    if (exposureScopesView != null) {
                        exposureScopesView.setScopeMode(scopeTile.currentValue);
                    }
                }
            }
        }
        if (uiPanelController != null) {
            cameraController.setNoiseReductionMode(uiPanelController.getNoiseReductionMode());
            cameraController.setEdgeMode(uiPanelController.getEdgeMode());
            cameraController.setAntibandingMode(uiPanelController.getAntibandingMode());
            cameraController.setVideoCodec(uiPanelController.getVideoCodec());
            cameraController.setBitratePreset(uiPanelController.getVideoBitratePreset());
            cameraController.setHdr10Bit(uiPanelController.isColorDepth10Bit());
        }
        cameraController.setCinemaMode(currentAppMode == QMenuController.Mode.CINEMA);
        if (deviceOrientationManager != null) {
            cameraController.setTargetRotation(deviceOrientationManager.getCurrentSurfaceRotation());
        }
        if ("RAW+JPG".equals(currentPhotoFormat)) {
            cameraController.setPhotoFormat(CameraController.PhotoFormat.RAW_JPEG);
        } else if ("RAW".equals(currentPhotoFormat)) {
            cameraController.setPhotoFormat(CameraController.PhotoFormat.RAW);
        } else {
            cameraController.setPhotoFormat(CameraController.PhotoFormat.JPEG);
        }
        boolean isPhotoMode = (currentAppMode == QMenuController.Mode.PHOTO || currentAppMode == QMenuController.Mode.TIMELAPSE);
        cameraController.startCamera(isFrontCamera, quality, currentFps, isPhotoMode, currentStabilizationMode, true, false, false, 0, false, 100, 33333333L, -1.0f, 5500);
    }

    private void rotateUiElements(int surfaceRotation, float uiRotationDegrees) {
        this.currentUiRotation = uiRotationDegrees;
        boolean isLandscape = (uiRotationDegrees == 90f || uiRotationDegrees == -90f);

        // 1. Sync CameraX Use Cases (ImageCapture, VideoCapture, ImageAnalysis)
        if (cameraController != null) {
            cameraController.setTargetRotation(surfaceRotation);
        }

        // 2. Sync Guidelines Overlay / Horizon level
        if (guidelinesOverlay != null) {
            guidelinesOverlay.setUiRotation(uiRotationDegrees);
        }

        // 3. Sync QMenu tiles & orientation adaptation
        if (qMenuController != null) {
            // Q-Menu rotation has been fully removed as requested by the user.
        }

        // 4. Sync Settings Dialog rotation
        if (uiPanelController != null) {
            uiPanelController.setUiRotation(uiRotationDegrees);
        }

        // 5. Dynamic Container Resizing
        // Status bar: 52dp (portrait) -> 68dp (landscape)
        if (statusBar != null) {
            animateHeight(statusBar, isLandscape ? dpToPx(68) : dpToPx(52));
        }

        // Mode bar container: 48dp -> 72dp in landscape, top margin 8dp -> 0dp
        if (modeOrWheelContainer != null) {
            animateHeight(modeOrWheelContainer, isLandscape ? dpToPx(72) : dpToPx(48));
            if (modeOrWheelContainer.getLayoutParams() instanceof androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) {
                androidx.constraintlayout.widget.ConstraintLayout.LayoutParams lp =
                        (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) modeOrWheelContainer.getLayoutParams();
                int targetMargin = isLandscape ? 0 : dpToPx(8);
                if (lp.topMargin != targetMargin) {
                    lp.topMargin = targetMargin;
                    modeOrWheelContainer.setLayoutParams(lp);
                }
            }
        }

        // Pro Ribbon: 48dp -> 64dp in landscape
        if (proControlsRibbon != null) {
            animateHeight(proControlsRibbon, isLandscape ? dpToPx(64) : dpToPx(48));
        }

        // Bottom Deck: tighten gap in landscape
        if (bottomDeck != null) {
            int padBottom = isLandscape ? dpToPx(8) : dpToPx(0);
            bottomDeck.setPadding(bottomDeck.getPaddingLeft(), bottomDeck.getPaddingTop(), bottomDeck.getPaddingRight(), padBottom);
        }

        // 6. Animate Top Status Bar
        animateRotation(chipResFps, uiRotationDegrees);
        animateRotation(tvTimer, uiRotationDegrees);
        animateRotation(tvBatteryStorage, uiRotationDegrees);
        animateRotation(btnSettings, uiRotationDegrees);

        // 7. Animate Scopes & Audio VU meter
        if (exposureScopesView != null && exposureScopesView.getLayoutParams() instanceof androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) {
            androidx.constraintlayout.widget.ConstraintLayout.LayoutParams scopeParams =
                    (androidx.constraintlayout.widget.ConstraintLayout.LayoutParams) exposureScopesView.getLayoutParams();
            if (isLandscape) {
                scopeParams.topMargin = dpToPx(28); // to compensate for 120x64 rotation pivot
                scopeParams.leftMargin = dpToPx(28);
            } else {
                scopeParams.topMargin = dpToPx(8);
                scopeParams.leftMargin = dpToPx(8);
            }
            exposureScopesView.setLayoutParams(scopeParams);
        }
        animateRotation(exposureScopesView, uiRotationDegrees);
        animateRotation(tvSelfTimerCountdown, uiRotationDegrees);

        // 8. Animate Zoom Buttons
        animateRotation(btnZoom05, uiRotationDegrees);
        animateRotation(btnZoom1, uiRotationDegrees);
        animateRotation(btnZoom2, uiRotationDegrees);
        animateRotation(btnZoom3, uiRotationDegrees);

        // 9. Animate Pro Ribbon Chips
        animateRotation(chipWB, uiRotationDegrees);
        animateRotation(chipFocus, uiRotationDegrees);
        animateRotation(chipShutter, uiRotationDegrees);
        animateRotation(chipISO, uiRotationDegrees);
        animateRotation(chipEV, uiRotationDegrees);
        animateRotation(chipLens, uiRotationDegrees);

        // 10. Animate Pro Wheel Bar
        animateRotation(btnAutoToggle, uiRotationDegrees);

        // 11. Animate Action Cluster Buttons
        animateRotation(btnFn, uiRotationDegrees);
        animateRotation(btnFlip, uiRotationDegrees);
        animateRotation(btnGallery, uiRotationDegrees);

        // 12. Animate Mode Carousel labels
        animateRotation(tvModePhoto, uiRotationDegrees);
        animateRotation(tvModeVideo, uiRotationDegrees);
        animateRotation(tvModePro, uiRotationDegrees);
        animateRotation(tvModeCinema, uiRotationDegrees);
        animateRotation(tvModeSlowMo, uiRotationDegrees);
        animateRotation(tvModeLapse, uiRotationDegrees);
        
        // Audio meter: Keep the bars vertical physically, but rotate the text L and R.
        if (audioVuMeterView != null) {
            audioVuMeterView.setHorizontal(false); 
            audioVuMeterView.setTextRotation(uiRotationDegrees);
        }
    }

    private void animateRotation(View view, float targetRotation) {
        if (view != null) {
            view.animate()
                    .rotation(targetRotation)
                    .setDuration(240)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f))
                    .start();
        }
    }

    private void animateHeight(View view, int targetHeight) {
        if (view == null) return;
        int currentHeight = view.getHeight();
        if (currentHeight == targetHeight || currentHeight <= 0) {
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params != null) {
                params.height = targetHeight;
                view.setLayoutParams(params);
            }
            return;
        }
        android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofInt(currentHeight, targetHeight);
        anim.setDuration(240);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
        anim.addUpdateListener(animation -> {
            ViewGroup.LayoutParams params = view.getLayoutParams();
            if (params != null) {
                params.height = (int) animation.getAnimatedValue();
                view.setLayoutParams(params);
            }
        });
        anim.start();
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onRecordingStarted() {
        if (audioLevelMonitor != null) {
            audioLevelMonitor.pause();
        }
        runOnUiThread(() -> {
            btnRecord.setImageResource(R.drawable.ic_rec_stop);
            btnGallery.setImageResource(R.drawable.ic_rec_pause);
            // Keep tvBatteryStorage visible
            tvTimer.setVisibility(View.VISIBLE);
            startTimer();
        });
    }

    @Override
    public void onRecordingStopped() {
        boolean isAudioMode = (currentAppMode == QMenuController.Mode.VIDEO
                || currentAppMode == QMenuController.Mode.PRO
                || currentAppMode == QMenuController.Mode.CINEMA);
        if (isAudioMode && audioLevelMonitor != null) {
            audioLevelMonitor.resume();
        }
        runOnUiThread(() -> {
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            updateGalleryThumbnail();
            tvTimer.setVisibility(View.GONE);
            if (tvBatteryStorage != null) {
                updateStorageDisplay();
                tvBatteryStorage.setVisibility(View.VISIBLE);
            }
            stopTimer();
        });
    }

    private void updateStorageDisplay() {
        if (tvBatteryStorage == null) return;
        try {
            android.os.StatFs stat = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
            long availableBytes = stat.getAvailableBlocksLong() * stat.getBlockSizeLong();
            long availableGb = availableBytes / (1024L * 1024L * 1024L);
            tvBatteryStorage.setText(availableGb + " GB FREE");
        } catch (Exception e) {
            tvBatteryStorage.setText("STORAGE OK");
        }
    }

    private void updateHudChip() {
        if (chipResFps == null) return;
        if (currentAppMode == QMenuController.Mode.PHOTO) {
            updatePhotoHudChip();
            return;
        } else if (currentAppMode == QMenuController.Mode.SLO_MO) {
            int multiplier = Math.max(1, currentFps / 30);
            chipResFps.setText(currentResolution + " " + currentFps + "fps (" + multiplier + "x)");
            return;
        } else if (currentAppMode == QMenuController.Mode.TIMELAPSE) {
            QMenuController.TileConfig speedTile = qMenuController != null ? qMenuController.getTile(QMenuController.Mode.TIMELAPSE, "speed") : null;
            String speedVal = speedTile != null ? speedTile.currentValue : "3s (90x)";
            int intervalSec = 3;
            if (speedVal.contains("1s")) intervalSec = 1;
            else if (speedVal.contains("5s")) intervalSec = 5;
            else if (speedVal.contains("10s")) intervalSec = 10;
            else if (speedVal.contains("30s")) intervalSec = 30;
            int mult = intervalSec * 30;
            String cleanRes = currentResolution.replace(" UHD", "").replace(" FHD", "").replace(" HD", "");
            chipResFps.setText(cleanRes + " " + intervalSec + "s (" + mult + "x)");
            return;
        }

        String codecTag = "";
        if (cameraController != null) {
            if (cameraController.isHdr10Bit()) {
                codecTag = " · 10-bit";
            } else if (cameraController.getVideoCodec() == CameraController.VideoCodec.HEVC) {
                codecTag = " · H.265";
            }
        }
        chipResFps.setText(currentResolution + " " + currentFps + codecTag);
    }

    @Override
    public void onSavingStarted() {
        runOnUiThread(() -> Toast.makeText(this, "Saving video...", Toast.LENGTH_SHORT).show());
    }

    @Override
    public void onSaveComplete(Uri uri, int fps) {
        runOnUiThread(() -> {
            Toast.makeText(this, "Video Saved to Gallery!", Toast.LENGTH_SHORT).show();
            latestSavedUri = uri;
            updateGalleryThumbnail(uri);
        });
    }

    @Override
    public void onMergeComplete(Uri uri, int fps) {
        runOnUiThread(() -> {
            Toast.makeText(this, "Merged Video Saved!", Toast.LENGTH_SHORT).show();
            latestSavedUri = uri;
            updateGalleryThumbnail(uri);
        });
    }

    @Override
    public void onError(String message) {
        runOnUiThread(() -> Toast.makeText(this, "Error: " + message, Toast.LENGTH_SHORT).show());
    }

    @Override
    public void onSegmentFinalized(int totalClips, boolean isFinalStop) {
        runOnUiThread(() -> {
            if (!isFinalStop && isSwitchingCamera) {
                performCameraSwitch();
            }
        });
    }

    private void updateBatteryStatus() {
        IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent batteryStatus = registerReceiver(null, ifilter);
        if (batteryStatus != null && tvBatteryStorage != null) {
            int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            float batteryPct = level * 100 / (float) scale;
            tvBatteryStorage.setText((int) batteryPct + "%");
        }
    }

    private void startTimer() {
        secondsElapsed = 0;
        timerRunnable = new Runnable() {
            @Override
            public void run() {
                secondsElapsed++;
                int minutes = secondsElapsed / 60;
                int seconds = secondsElapsed % 60;
                tvTimer.setText(String.format("%02d:%02d", minutes, seconds));
                timerHandler.postDelayed(this, 1000);
            }
        };
        timerHandler.postDelayed(timerRunnable, 1000);
    }

    private void pauseTimer() {
        timerHandler.removeCallbacks(timerRunnable);
    }

    private void resumeTimer() {
        timerHandler.postDelayed(timerRunnable, 1000);
    }

    private void stopTimer() {
        pauseTimer();
        secondsElapsed = 0;
    }

    private void startTimelapseTimer() {
        secondsElapsed = 0;
        // Keep tvBatteryStorage visible
        if (tvTimer != null) {
            tvTimer.setVisibility(View.VISIBLE);
            updateTimelapseHudTimer(0);
        }
        timerRunnable = new Runnable() {
            @Override
            public void run() {
                secondsElapsed++;
                int frames = (timeLapseManager != null) ? timeLapseManager.getFrameCount() : 0;
                updateTimelapseHudTimer(frames);
                timerHandler.postDelayed(this, 1000);
            }
        };
        timerHandler.postDelayed(timerRunnable, 1000);
    }

    private void updateTimelapseHudTimer(int frameCount) {
        if (tvTimer == null) return;
        int hrs = secondsElapsed / 3600;
        int mins = (secondsElapsed % 3600) / 60;
        int secs = secondsElapsed % 60;
        String elapsedStr;
        if (hrs > 0) {
            elapsedStr = String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs);
        } else {
            elapsedStr = String.format(Locale.US, "%02d:%02d", mins, secs);
        }

        int currentVideoSec = frameCount / 30;
        int targetSec = (timeLapseManager != null) ? timeLapseManager.getTargetClipSeconds() : 0;

        String progressStr;
        if (targetSec > 0) {
            progressStr = String.format(Locale.US, "%02ds / %02ds", currentVideoSec, targetSec);
        } else {
            int vidMins = currentVideoSec / 60;
            int vidSecs = currentVideoSec % 60;
            progressStr = String.format(Locale.US, "%02d:%02ds", vidMins, vidSecs);
        }

        tvTimer.setText(String.format(Locale.US, "%s · %s", elapsedStr, progressStr));
    }

    private void stopTimelapseTimer() {
        pauseTimer();
        secondsElapsed = 0;
        if (tvTimer != null) tvTimer.setVisibility(View.GONE);
        if (tvBatteryStorage != null) {
            updateStorageDisplay();
            tvBatteryStorage.setVisibility(View.VISIBLE);
        }
    }

    private void updateGalleryThumbnail() {
        updateGalleryThumbnail(null);
    }

    private void updateGalleryThumbnail(Uri preferredUri) {
        Uri targetUri = (preferredUri != null) ? preferredUri : (latestSavedUri != null ? latestSavedUri : recordingController.getLatestMediaUri());
        if (targetUri == null || btnGallery == null) {
            if (btnGallery != null) btnGallery.setImageResource(R.drawable.ic_gallery_placeholder);
            return;
        }

        new Thread(() -> {
            Bitmap thumb = null;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    thumb = getContentResolver().loadThumbnail(targetUri, new android.util.Size(128, 128), null);
                } else {
                    String mime = getContentResolver().getType(targetUri);
                    if (mime != null && mime.startsWith("video/")) {
                        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                        mmr.setDataSource(MainActivity.this, targetUri);
                        thumb = mmr.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        mmr.release();
                    } else {
                        try (java.io.InputStream is = getContentResolver().openInputStream(targetUri)) {
                            android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                            opts.inSampleSize = 4;
                            thumb = android.graphics.BitmapFactory.decodeStream(is, null, opts);
                        }
                    }
                }
            } catch (Exception e) {
                try {
                    try (java.io.InputStream is = getContentResolver().openInputStream(targetUri)) {
                        android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
                        opts.inSampleSize = 4;
                        thumb = android.graphics.BitmapFactory.decodeStream(is, null, opts);
                    }
                } catch (Exception ignored) {}
            }

            final Bitmap finalThumb = thumb;
            runOnUiThread(() -> {
                if (btnGallery == null) return;
                if (recordingController != null && recordingController.isRecording()) {
                    return;
                }
                if (finalThumb != null) {
                    btnGallery.setImageBitmap(finalThumb);
                } else {
                    btnGallery.setImageURI(targetUri);
                }
            });
        }).start();
    }

    private void openLatestMedia() {
        Uri latestUri = latestSavedUri != null ? latestSavedUri : recordingController.getLatestMediaUri();
        if (latestUri != null) {
            String mimeType = null;
            try {
                mimeType = getContentResolver().getType(latestUri);
            } catch (Exception ignored) {}

            if (mimeType == null) {
                String uriStr = latestUri.toString().toLowerCase(Locale.US);
                if (uriStr.contains("video") || uriStr.endsWith(".mp4")) {
                    mimeType = "video/*";
                } else {
                    mimeType = "image/*";
                }
            }

            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(latestUri, mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(intent);
            } catch (Exception e) {
                Intent fallback = new Intent(Intent.ACTION_VIEW);
                fallback.setData(latestUri);
                fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(fallback);
                } catch (Exception ex) {
                    Toast.makeText(this, "No app found to open media", Toast.LENGTH_SHORT).show();
                }
            }
        } else {
            Toast.makeText(this, "No media found in gallery", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean allPermissionsGranted() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void checkBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.BLUETOOTH_CONNECT}, BLUETOOTH_PERMISSION_REQUEST_CODE);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (allPermissionsGranted()) {
                startCameraSource();
                checkBluetoothPermission();
            } else {
                Toast.makeText(this, "Permissions required to use ProCameraApp", Toast.LENGTH_LONG).show();
                finish();
            }
        } else if (requestCode == BLUETOOTH_PERMISSION_REQUEST_CODE) {
            if (audioDeviceManager != null) {
                audioDeviceManager.initBluetooth();
            }
            if (qMenuController != null) {
                qMenuController.updateMode(currentAppMode);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (deviceOrientationManager != null) {
            deviceOrientationManager.enable();
        }
        if (sensorController != null) sensorController.startSensorListening();
        if (recordingController != null && !recordingController.isRecording()
                && (timeLapseManager == null || !timeLapseManager.isRecording())) {
            updateGalleryThumbnail();
        }
        boolean isAudioMode = (currentAppMode == QMenuController.Mode.VIDEO
                || currentAppMode == QMenuController.Mode.PRO
                || currentAppMode == QMenuController.Mode.CINEMA);
        if (isAudioMode && audioLevelMonitor != null && (recordingController == null || !recordingController.isRecording())) {
            audioLevelMonitor.start();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (deviceOrientationManager != null) {
            deviceOrientationManager.disable();
        }
        if (audioLevelMonitor != null) {
            audioLevelMonitor.stop();
        }
        cancelSelfTimer();
        restoreTimelapseDisplay();
        if (zoomAnimator != null && zoomAnimator.isRunning()) {
            zoomAnimator.cancel();
        }
        if (timeLapseManager != null && timeLapseManager.isRecording()) {
            timeLapseManager.stop();
        }
        if (sensorController != null) sensorController.stopSensorListening();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if ("Shutter / Record".equals(currentVolumeKeyAction)) {
                if (event.getRepeatCount() == 0) {
                    HapticFeedbackManager.getInstance(this).performShutterClick(btnRecord);
                    handleRecordClick();
                }
                return true;
            } else if ("Zoom 1x-5x".equals(currentVolumeKeyAction)) {
                if (zoomAnimator != null && zoomAnimator.isRunning()) {
                    zoomAnimator.cancel();
                }
                float currentZoom = (cameraController != null) ? cameraController.getCurrentZoom() : 1.0f;
                float step = (keyCode == KeyEvent.KEYCODE_VOLUME_UP) ? 0.25f : -0.25f;
                float newZoom = Math.max(0.6f, Math.min(5.0f, currentZoom + step));
                if (cameraController != null) {
                    cameraController.setZoom(newZoom);
                    updateZoomButtonHighlightForRatio(newZoom);
                    updateLensHud(newZoom);
                }
                HapticFeedbackManager.getInstance(this).performDialTick(null);
                return true;
            } else if ("Exposure EV".equals(currentVolumeKeyAction)) {
                HapticFeedbackManager.getInstance(this).performDialTick(null);
                Toast.makeText(this, (keyCode == KeyEvent.KEYCODE_VOLUME_UP ? "EV +0.3" : "EV -0.3"), Toast.LENGTH_SHORT).show();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    // ── Pro Mode Setting Ribbon & Interactive Dial Wheel Logic ──

    private void setupProControls() {
        if (proWheelView == null) return;

        if (chipWB != null) chipWB.setOnClickListener(v -> toggleProSetting(ProSetting.WB));
        if (chipFocus != null) chipFocus.setOnClickListener(v -> toggleProSetting(ProSetting.FOCUS));
        if (chipShutter != null) chipShutter.setOnClickListener(v -> toggleProSetting(ProSetting.SHUTTER));
        if (chipISO != null) chipISO.setOnClickListener(v -> toggleProSetting(ProSetting.ISO));
        if (chipEV != null) chipEV.setOnClickListener(v -> toggleProSetting(ProSetting.EV));
        if (chipLens != null) chipLens.setOnClickListener(v -> toggleProSetting(ProSetting.LENS));

        if (btnAutoToggle != null) {
            btnAutoToggle.setOnClickListener(v -> handleProAutoToggle());
        }

        proWheelView.setOnValueChangeListener((index, value, isUserInteraction) -> {
            if (!isUserInteraction) return;
            handleProWheelChange(index, value);
        });
    }

    private void toggleProSetting(ProSetting setting) {
        HapticFeedbackManager.getInstance(this).performDialTick(proWheelBar);
        if (activeProSetting == setting) {
            dismissProWheel();
            return;
        }

        // Interlock: EV is disabled if either ISO or Shutter is set to Manual
        if (setting == ProSetting.EV) {
            if (cameraController != null && (!cameraController.isIsoAuto() || !cameraController.isShutterAuto())) {
                Toast.makeText(this, "EV is disabled when ISO or Shutter is set to Manual", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        activeProSetting = setting;
        updateProChipsHighlight();

        if (modeSwitcherBar != null) modeSwitcherBar.setVisibility(View.GONE);
        if (proWheelBar != null) proWheelBar.setVisibility(View.VISIBLE);

        switch (setting) {
            case WB:
                if (btnAutoToggle != null) {
                    btnAutoToggle.setVisibility(View.VISIBLE);
                    updateAutoBtnAppearance(cameraController != null && cameraController.isWbAuto());
                }
                List<String> wbValues = generateKelvinList();
                int wbIndex = wbValues.indexOf(tvWbValue != null ? tvWbValue.getText().toString() : "5500K");
                if (wbIndex < 0) wbIndex = wbValues.indexOf("5500K");
                proWheelView.setItems(wbValues, Math.max(0, wbIndex));
                break;

            case FOCUS:
                if (btnAutoToggle != null) {
                    btnAutoToggle.setVisibility(View.VISIBLE);
                    updateAutoBtnAppearance(cameraController != null && cameraController.isFocusAuto());
                }
                List<String> focusValues = generateFocusList();
                int fIndex = focusValues.indexOf(tvFocusValue != null ? tvFocusValue.getText().toString() : "0.00");
                if (fIndex < 0) fIndex = 0;
                proWheelView.setItems(focusValues, Math.max(0, fIndex));
                break;

            case SHUTTER:
                if (btnAutoToggle != null) {
                    btnAutoToggle.setVisibility(View.VISIBLE);
                    updateAutoBtnAppearance(cameraController != null && cameraController.isShutterAuto());
                }
                List<String> shutterValues = generateShutterList();
                int sIndex = shutterValues.indexOf(tvShutterValue != null ? tvShutterValue.getText().toString() : "1/50");
                if (sIndex < 0) sIndex = shutterValues.indexOf("1/50");
                proWheelView.setItems(shutterValues, Math.max(0, sIndex));
                break;

            case ISO:
                if (btnAutoToggle != null) {
                    btnAutoToggle.setVisibility(View.VISIBLE);
                    updateAutoBtnAppearance(cameraController != null && cameraController.isIsoAuto());
                }
                List<String> isoValues = generateIsoList();
                int isoIndex = isoValues.indexOf(tvIsoValue != null ? tvIsoValue.getText().toString() : "100");
                if (isoIndex < 0) isoIndex = isoValues.indexOf("100");
                proWheelView.setItems(isoValues, Math.max(0, isoIndex));
                break;

            case EV:
                if (btnAutoToggle != null) btnAutoToggle.setVisibility(View.GONE);
                List<String> evValues = generateEvList();
                String curEv = tvEvValue != null ? tvEvValue.getText().toString() : "0";
                if (curEv.equals("0")) curEv = "0.0";
                int evIndex = evValues.indexOf(curEv);
                if (evIndex < 0) evIndex = evValues.indexOf("0.0");
                proWheelView.setItems(evValues, Math.max(0, evIndex));
                break;

            case LENS:
                if (btnAutoToggle != null) btnAutoToggle.setVisibility(View.GONE);
                List<String> lensValues = generateLensList();
                float currentZoom = (cameraController != null) ? cameraController.getCurrentZoom() : 1.0f;
                int lensIndex = 0;
                for (int i = 0; i < lensValues.size(); i++) {
                    String lv = lensValues.get(i);
                    if (currentZoom < 0.9f && lv.contains("0.6")) { lensIndex = i; break; }
                    if (currentZoom >= 0.9f && currentZoom < 1.8f && lv.contains("1.0")) { lensIndex = i; break; }
                    if (currentZoom >= 1.8f && currentZoom < 2.8f && lv.contains("2.0")) { lensIndex = i; break; }
                    if (currentZoom >= 2.8f && lv.contains("3.0")) { lensIndex = i; break; }
                }
                proWheelView.setItems(lensValues, Math.max(0, lensIndex));
                break;

            default:
                dismissProWheel();
                break;
        }
    }

    private void dismissProWheel() {
        activeProSetting = ProSetting.NONE;
        if (proWheelBar != null) proWheelBar.setVisibility(View.GONE);
        if (modeSwitcherBar != null) modeSwitcherBar.setVisibility(View.VISIBLE);
        updateProChipsHighlight();
    }

    private void updateAutoBtnAppearance(boolean isAuto) {
        if (btnAutoToggle == null) return;
        if (isAuto) {
            btnAutoToggle.setBackgroundResource(R.drawable.bg_pro_auto_active);
            btnAutoToggle.setTextColor(Color.BLACK);
        } else {
            btnAutoToggle.setBackgroundResource(R.drawable.bg_pro_auto_inactive);
            btnAutoToggle.setTextColor(Color.WHITE);
        }
    }

    private void handleProAutoToggle() {
        HapticFeedbackManager.getInstance(this).performDialTick(btnAutoToggle);

        switch (activeProSetting) {
            case WB:
                if (cameraController != null) cameraController.setWbKelvin(true, 5500);
                if (tvWbValue != null) tvWbValue.setText("AUTO");
                updateAutoBtnAppearance(true);
                updateProChipsHighlight();
                break;

            case FOCUS:
                if (cameraController != null) cameraController.setFocusDistance(true, 0.0f);
                if (tvFocusValue != null) tvFocusValue.setText("AUTO");
                updateAutoBtnAppearance(true);
                updateProChipsHighlight();
                break;

            case SHUTTER:
                if (cameraController != null) cameraController.setShutter(true, 20_000_000L);
                if (tvShutterValue != null) tvShutterValue.setText("AUTO");
                updateAutoBtnAppearance(true);
                syncEvInterlock();
                updateProChipsHighlight();
                break;

            case ISO:
                if (cameraController != null) cameraController.setIso(true, 100);
                if (tvIsoValue != null) tvIsoValue.setText("AUTO");
                updateAutoBtnAppearance(true);
                syncEvInterlock();
                updateProChipsHighlight();
                break;

            default:
                break;
        }
    }

    private void handleProWheelChange(int index, String value) {
        updateAutoBtnAppearance(false);

        switch (activeProSetting) {
            case WB:
                try {
                    int kelvin = Integer.parseInt(value.replace("K", "").trim());
                    if (cameraController != null) cameraController.setWbKelvin(false, kelvin);
                } catch (Exception ignored) {}
                if (tvWbValue != null) tvWbValue.setText(value);
                updateProChipsHighlight();
                break;

            case FOCUS:
                try {
                    float dist = Float.parseFloat(value.trim());
                    if (cameraController != null) cameraController.setFocusDistance(false, dist);
                } catch (Exception ignored) {}
                if (tvFocusValue != null) tvFocusValue.setText(value);
                updateProChipsHighlight();
                break;

            case SHUTTER:
                long ns = parseShutterToNs(value);
                if (cameraController != null) cameraController.setShutter(false, ns);
                if (tvShutterValue != null) tvShutterValue.setText(value);
                syncEvInterlock();
                updateProChipsHighlight();
                break;

            case ISO:
                try {
                    int iso = Integer.parseInt(value.trim());
                    if (cameraController != null) cameraController.setIso(false, iso);
                } catch (Exception ignored) {}
                if (tvIsoValue != null) tvIsoValue.setText(value);
                syncEvInterlock();
                updateProChipsHighlight();
                break;

            case EV:
                try {
                    float evFloat = Float.parseFloat(value.trim());
                    int evIndex = Math.round(evFloat / 0.3333f);
                    if (cameraController != null) cameraController.setExposureCompensation(evIndex);
                } catch (Exception ignored) {}
                if (tvEvValue != null) tvEvValue.setText(value.equals("0.0") ? "0" : value);
                updateProChipsHighlight();
                break;

            case LENS:
                if (tvLensValue != null) tvLensValue.setText(value);
                applyLensSelection(value);
                updateProChipsHighlight();
                break;

            default:
                break;
        }
    }

    private void syncEvInterlock() {
        boolean bothAuto = (cameraController == null || (cameraController.isIsoAuto() && cameraController.isShutterAuto()));
        if (chipEV != null) {
            if (bothAuto) {
                chipEV.setAlpha(1.0f);
                if (tvEvValue != null && tvEvValue.getText().toString().equals("--")) {
                    tvEvValue.setText("0");
                }
            } else {
                chipEV.setAlpha(0.35f);
                if (tvEvValue != null) tvEvValue.setText("--");
                if (activeProSetting == ProSetting.EV) {
                    dismissProWheel();
                }
            }
        }
    }

    private void updateProChipsHighlight() {
        int amberColor = ContextCompat.getColor(this, R.color.brand_amber);
        int whiteColor = Color.WHITE;

        // WB
        boolean isWbManual = (cameraController != null && !cameraController.isWbAuto());
        boolean isWbActive = (activeProSetting == ProSetting.WB);
        if (tvWbTitle != null) tvWbTitle.setTextColor((isWbActive || isWbManual) ? amberColor : whiteColor);
        if (tvWbValue != null) tvWbValue.setTextColor((isWbActive || isWbManual) ? amberColor : whiteColor);

        // Focus
        boolean isFocusManual = (cameraController != null && !cameraController.isFocusAuto());
        boolean isFocusActive = (activeProSetting == ProSetting.FOCUS);
        if (tvFocusTitle != null) tvFocusTitle.setTextColor((isFocusActive || isFocusManual) ? amberColor : whiteColor);
        if (tvFocusValue != null) tvFocusValue.setTextColor((isFocusActive || isFocusManual) ? amberColor : whiteColor);

        // Shutter
        boolean isShutterManual = (cameraController != null && !cameraController.isShutterAuto());
        boolean isShutterActive = (activeProSetting == ProSetting.SHUTTER);
        if (tvShutterTitle != null) tvShutterTitle.setTextColor((isShutterActive || isShutterManual) ? amberColor : whiteColor);
        if (tvShutterValue != null) tvShutterValue.setTextColor((isShutterActive || isShutterManual) ? amberColor : whiteColor);

        // ISO
        boolean isIsoManual = (cameraController != null && !cameraController.isIsoAuto());
        boolean isIsoActive = (activeProSetting == ProSetting.ISO);
        if (tvIsoTitle != null) tvIsoTitle.setTextColor((isIsoActive || isIsoManual) ? amberColor : whiteColor);
        if (tvIsoValue != null) tvIsoValue.setTextColor((isIsoActive || isIsoManual) ? amberColor : whiteColor);

        // EV
        boolean isEvNonZero = tvEvValue != null && !tvEvValue.getText().toString().equals("0") && !tvEvValue.getText().toString().equals("--");
        boolean isEvActive = (activeProSetting == ProSetting.EV);
        if (tvEvTitle != null) tvEvTitle.setTextColor((isEvActive || isEvNonZero) ? amberColor : whiteColor);
        if (tvEvValue != null) tvEvValue.setTextColor((isEvActive || isEvNonZero) ? amberColor : whiteColor);

        // Lens
        boolean isLensActive = (activeProSetting == ProSetting.LENS);
        if (tvLensTitle != null) tvLensTitle.setTextColor(isLensActive ? amberColor : whiteColor);
        if (tvLensValue != null) tvLensValue.setTextColor(isLensActive ? amberColor : whiteColor);
    }

    private List<String> generateIsoList() {
        return List.of("50", "100", "125", "160", "200", "250", "320", "400", "500", "640", "800", "1000", "1250", "1600", "2000", "2500", "3200", "6400");
    }

    private List<String> generateShutterList() {
        return List.of("1/8000", "1/4000", "1/2000", "1/1000", "1/500", "1/250", "1/160", "1/125", "1/100", "1/60", "1/50", "1/30", "1/25", "1/15", "1/8", "1/4", "1/2", "1\"", "2\"", "4\"");
    }

    private long parseShutterToNs(String shutterStr) {
        try {
            if (shutterStr.contains("\"")) {
                long sec = Long.parseLong(shutterStr.replace("\"", "").trim());
                return sec * 1_000_000_000L;
            }
            if (shutterStr.startsWith("1/")) {
                long denom = Long.parseLong(shutterStr.replace("1/", "").trim());
                return 1_000_000_000L / denom;
            }
        } catch (Exception ignored) {}
        return 20_000_000L; // default 1/50s
    }

    private List<String> generateKelvinList() {
        List<String> list = new ArrayList<>();
        for (int k = 2500; k <= 8000; k += 100) {
            list.add(k + "K");
        }
        return list;
    }

    private List<String> generateFocusList() {
        List<String> list = new ArrayList<>();
        for (int i = 0; i <= 40; i++) {
            list.add(String.format(java.util.Locale.US, "%.2f", i * 0.025f));
        }
        return list;
    }

    private List<String> generateEvList() {
        return List.of("-3.0", "-2.7", "-2.3", "-2.0", "-1.7", "-1.3", "-1.0", "-0.7", "-0.3", "0.0", "+0.3", "+0.7", "+1.0", "+1.3", "+1.7", "+2.0", "+2.3", "+2.7", "+3.0");
    }

    private List<String> generateLensList() {
        List<String> list = new ArrayList<>();
        if (cameraController != null && cameraController.getCapabilityManager() != null) {
            DeviceCapabilityManager caps = cameraController.getCapabilityManager();
            if (caps.hasUltraWide()) {
                list.add("UW (0.6x)");
            }
            list.add("WIDE (1.0x)");
            if (caps.hasTelephoto() || caps.getMaxZoomRatio() >= 2.0f) {
                list.add("TELE (2.0x)");
            }
            if (caps.getMaxZoomRatio() >= 3.0f) {
                list.add("TELE (3.0x)");
            }
        } else {
            if (btnZoom05 != null && btnZoom05.getVisibility() == View.VISIBLE) {
                list.add("UW (0.6x)");
            }
            list.add("WIDE (1.0x)");
            if (btnZoom2 != null && btnZoom2.getVisibility() == View.VISIBLE) {
                list.add("TELE (2.0x)");
            }
            if (btnZoom3 != null && btnZoom3.getVisibility() == View.VISIBLE) {
                list.add("TELE (3.0x)");
            }
        }
        return list;
    }

    private void applyLensSelection(String lens) {
        if (lens.contains("0.6")) {
            setZoom(0.6f, btnZoom05);
        } else if (lens.contains("1.0")) {
            setZoom(1.0f, btnZoom1);
        } else if (lens.contains("2.0")) {
            setZoom(2.0f, btnZoom2);
        } else if (lens.contains("3.0")) {
            setZoom(3.0f, btnZoom3);
        }
    }

    private void setScreenBrightness(float brightness) {
        if (getWindow() != null) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = brightness;
            getWindow().setAttributes(lp);
        }
    }

    private void scheduleTimelapseScreenDim() {
        cancelTimelapseScreenDim();
        if ("OFF".equalsIgnoreCase(currentScreenDimSetting) || currentScreenDimSetting.contains("OFF")) {
            return;
        }

        long delayMs = 10_000L;
        if (currentScreenDimSetting.contains("30s")) {
            delayMs = 30_000L;
        } else if (currentScreenDimSetting.contains("1 min") || currentScreenDimSetting.contains("60s")) {
            delayMs = 60_000L;
        }

        screenDimRunnable = this::dimTimelapseDisplay;
        screenDimHandler.postDelayed(screenDimRunnable, delayMs);
    }

    private void cancelTimelapseScreenDim() {
        if (screenDimRunnable != null) {
            screenDimHandler.removeCallbacks(screenDimRunnable);
            screenDimRunnable = null;
        }
    }

    private void dimTimelapseDisplay() {
        if (currentAppMode != QMenuController.Mode.TIMELAPSE || timeLapseManager == null || !timeLapseManager.isRecording()) {
            restoreTimelapseDisplay();
            return;
        }
        isDisplayDimmed = true;
        setScreenBrightness(0.01f);
        if (timelapseBlackoutOverlay != null) {
            updateBlackoutStatus(timeLapseManager.getFrameCount());
            timelapseBlackoutOverlay.setAlpha(0f);
            timelapseBlackoutOverlay.setVisibility(View.VISIBLE);
            timelapseBlackoutOverlay.animate().alpha(1f).setDuration(400).start();
        }
    }

    private void wakeDisplayTemporarily() {
        if (!isDisplayDimmed) return;
        isDisplayDimmed = false;
        setScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
        if (timelapseBlackoutOverlay != null) {
            timelapseBlackoutOverlay.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                timelapseBlackoutOverlay.setVisibility(View.GONE);
            }).start();
        }
        if (currentAppMode == QMenuController.Mode.TIMELAPSE && timeLapseManager != null && timeLapseManager.isRecording()) {
            scheduleTimelapseScreenDim();
        }
    }

    private void restoreTimelapseDisplay() {
        cancelTimelapseScreenDim();
        isDisplayDimmed = false;
        setScreenBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
        if (timelapseBlackoutOverlay != null) {
            timelapseBlackoutOverlay.setVisibility(View.GONE);
        }
        stopTimelapseTimer();
    }

    private void updateBlackoutStatus(int frameCount) {
        if (tvBlackoutStatus != null) {
            int currentVideoSec = frameCount / 30;
            int targetSec = (timeLapseManager != null) ? timeLapseManager.getTargetClipSeconds() : 0;
            String vidStr;
            if (targetSec > 0) {
                vidStr = currentVideoSec + "s / " + targetSec + "s";
            } else {
                vidStr = currentVideoSec + "s video";
            }
            tvBlackoutStatus.setText("🔴 TL REC · " + frameCount + " frames (" + vidStr + ")\nTap anywhere to wake");
        }
    }



    @Override
    protected void onDestroy() {
        super.onDestroy();
        restoreTimelapseDisplay();
        if (audioLevelMonitor != null) audioLevelMonitor.stop();
        if (audioDeviceManager != null) audioDeviceManager.release();
        if (cameraExecutor != null) cameraExecutor.shutdown();
    }
}
