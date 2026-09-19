package com.harithkeshan.procamera;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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

    private PreviewView previewView;
    private FaceOverlayView faceOverlay;
    private CinematicBokehOverlayView bokehOverlay;
    private GuidelinesOverlayView guidelinesOverlay;
    private CinematicLutOverlayView lutOverlay;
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

    // Zoom Buttons
    private LinearLayout zoomButtons;
    private TextView btnZoom05, btnZoom1, btnZoom2, btnZoom3;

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
    private AudioDeviceManager audioDeviceManager;
    private ExecutorService cameraExecutor;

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

        initViews();

        cameraExecutor = Executors.newSingleThreadExecutor();
        faceDetectionAnalyzer = new FaceDetectionAnalyzer();
        if (faceOverlay != null) {
            faceDetectionAnalyzer.setUiComponents(faceOverlay, previewView);
            faceDetectionAnalyzer.setTrackingEnabled(false);
            faceOverlay.setVisibility(View.GONE);
        }
        timeLapseManager = new TimeLapseManager(this);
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
        lutOverlay = findViewById(R.id.lutOverlay);
        if (lutOverlay != null && previewView != null) {
            lutOverlay.setTargetPreviewView(previewView);
        }
        focusPeakingOverlay = findViewById(R.id.focusPeakingOverlay);
        zebraStripesOverlay = findViewById(R.id.zebraStripesOverlay);
        focusIndicatorView = findViewById(R.id.focusIndicatorView);
        tvSelfTimerCountdown = findViewById(R.id.tvSelfTimerCountdown);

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
    }

    private void initControllers() {
        recordingController = new RecordingController(this, this);

        uiPanelController = new UiPanelController(this, dimOverlay, btnSettings, new UiPanelController.OnDeepSettingsListener() {
            @Override
            public void onCodecChanged(String codec) {
                Toast.makeText(MainActivity.this, "Codec: " + codec, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onBitrateChanged(String bitrate) {
                Toast.makeText(MainActivity.this, "Bitrate: " + bitrate, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onColorDepthChanged(String depth, boolean is10Bit) {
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
    }

    private void setupListeners() {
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

        previewView.setOnTouchListener((v, event) -> {
            gestureDetector.onTouchEvent(event);
            return true;
        });
    }

    private void setZoom(float zoomRatio, TextView selectedBtn) {
        HapticFeedbackManager.getInstance(this).performLensSwitch(selectedBtn);
        if (cameraController != null) {
            cameraController.setZoom(zoomRatio);
        }
        if (btnZoom05 != null) btnZoom05.setTextColor(Color.WHITE);
        if (btnZoom1 != null) btnZoom1.setTextColor(Color.WHITE);
        if (btnZoom2 != null) btnZoom2.setTextColor(Color.WHITE);
        if (btnZoom3 != null) btnZoom3.setTextColor(Color.WHITE);
        if (selectedBtn != null) {
            selectedBtn.setTextColor(ContextCompat.getColor(this, R.color.brand_amber));
        }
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
        cancelSelfTimer();
        HapticFeedbackManager.getInstance(this).performModeChange(selectedTab);
        this.currentAppMode = mode;
        if (qMenuController != null) {
            qMenuController.updateMode(mode);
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

        if (mode == QMenuController.Mode.PHOTO) {
            btnRecord.setImageResource(R.drawable.ic_shutter_photo);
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
                    currentResolution = "1080p FHD";
                }
                QMenuController.TileConfig speedTile = qMenuController.getTile(QMenuController.Mode.SLO_MO, "speed");
                if (speedTile != null) {
                    if (speedTile.currentValue.contains("240")) currentFps = 240;
                    else if (speedTile.currentValue.contains("120")) currentFps = 120;
                    else currentFps = 60;
                } else {
                    currentFps = 120;
                }
            } else {
                currentResolution = "1080p FHD";
                currentFps = 120;
            }
            int multiplier = Math.max(1, currentFps / 30);
            chipResFps.setText(currentResolution + " " + currentFps + "fps (" + multiplier + "x)");
        } else if (mode == QMenuController.Mode.TIMELAPSE) {
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            chipResFps.setText("4K 1s");
        } else if (mode == QMenuController.Mode.PRO) {
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            String cleanRes = currentResolution.replace(" UHD", "").replace(" FHD", "").replace(" HD", "");
            chipResFps.setText(cleanRes + " " + currentFps + "fps");
        } else {
            btnRecord.setImageResource(R.drawable.ic_rec_idle);
            chipResFps.setText(currentResolution + " " + currentFps);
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

        startCameraSource();
    }

    private void updatePhotoHudChip() {
        if (chipResFps != null) {
            chipResFps.setText(currentPhotoRatio + " " + currentPhotoFormat);
        }
    }

    private void applyQMenuSetting(String settingId, String newValue) {
        switch (settingId) {
            case "format":
                if (newValue.contains("RAW + JPEG")) currentPhotoFormat = "RAW+JPG";
                else if (newValue.contains("RAW")) currentPhotoFormat = "RAW";
                else currentPhotoFormat = "JPEG";
                if (currentAppMode == QMenuController.Mode.PHOTO) {
                    updatePhotoHudChip();
                }
                break;
            case "res":
                currentResolution = newValue;
                if (cameraController != null && cameraController.getCapabilityManager() != null) {
                    DeviceCapabilityManager caps = cameraController.getCapabilityManager();
                    if (!caps.isFpsSupportedForResolution(currentResolution, currentFps + " FPS")) {
                        String fallback = caps.getFallbackFpsForResolution(currentResolution, currentFps + " FPS");
                        if (fallback.contains("240")) currentFps = 240;
                        else if (fallback.contains("120")) currentFps = 120;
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
                } else {
                    chipResFps.setText(currentResolution + " " + currentFps);
                }
                startCameraSource();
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
                    startCameraSource();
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
                    else {
                        guidelinesOverlay.setGridType(GuidelinesOverlayView.GridType.NONE);
                    }
                }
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
                if (audioDeviceManager != null && recordingController != null) {
                    if (newValue.contains("Mute")) {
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
            case "lut":
                if (lutOverlay != null) {
                    if (newValue.contains("Kodak")) lutOverlay.setProfile(FilmSimulationProfile.ProfileType.KODAK_2383, 1.0f);
                    else if (newValue.contains("Teal")) lutOverlay.setProfile(FilmSimulationProfile.ProfileType.TEAL_AND_ORANGE, 1.0f);
                    else if (newValue.contains("Fuji")) lutOverlay.setProfile(FilmSimulationProfile.ProfileType.FUJI_ETERNA, 1.0f);
                    else if (newValue.contains("Log")) lutOverlay.setProfile(FilmSimulationProfile.ProfileType.CINE_LOG, 1.0f);
                    else if (newValue.contains("Noir") || newValue.contains("Mono")) lutOverlay.setProfile(FilmSimulationProfile.ProfileType.MONOCHROME_NOIR, 1.0f);
                    else lutOverlay.setProfile(FilmSimulationProfile.ProfileType.NATURAL, 1.0f);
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
                if (cameraController != null) {
                    boolean enableTorch = newValue.contains("ON") || newValue.contains("Boost");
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
                if (newValue.contains("OFF")) {
                    currentStabilizationMode = CameraController.StabilizationMode.OFF;
                } else {
                    currentStabilizationMode = CameraController.StabilizationMode.STEADY;
                }
                if (cameraController != null) {
                    cameraController.setStabilizationMode(currentStabilizationMode);
                }
                break;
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
            } else {
                timeLapseManager.start();
                btnRecord.setImageResource(R.drawable.ic_rec_stop);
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
        File photoFile = new File(getExternalFilesDir(null), "IMG_" + System.currentTimeMillis() + ".jpg");
        if (cameraController != null) {
            cameraController.takePhoto(photoFile, new ImageCapture.OnImageSavedCallback() {
                @Override
                public void onImageSaved(@NonNull ImageCapture.OutputFileResults outputFileResults) {
                    recordingController.savePhotoToGallery(photoFile, new RecordingController.SimpleCallback() {
                        @Override
                        public void onSuccess(Uri uri) {
                            runOnUiThread(() -> {
                                Toast.makeText(MainActivity.this, "Photo Saved!", Toast.LENGTH_SHORT).show();
                                updateGalleryThumbnail();
                            });
                        }

                        @Override
                        public void onError(String error) {
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "Error: " + error, Toast.LENGTH_SHORT).show());
                        }
                    });
                }

                @Override
                public void onError(@NonNull ImageCaptureException exception) {
                    Toast.makeText(MainActivity.this, "Capture failed: " + exception.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        }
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
            if (btnZoom1 != null) setZoom(1.0f, btnZoom1);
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
                if (currentAppMode == QMenuController.Mode.TIMELAPSE) {
                    timeLapseManager.bind(control, info, imageCapture);
                }
                if (isSwitchingCamera) {
                    isSwitchingCamera = false;
                    runOnUiThread(() -> {
                        if (btnFlip != null) btnFlip.setEnabled(true);
                    });
                    recordingController.startRecording();
                }
            }

            @Override
            public void onCapabilitiesUpdated(DeviceCapabilityManager capabilities) {
                runOnUiThread(() -> {
                    if (qMenuController != null) {
                        qMenuController.setSelectedResolution(currentResolution);
                        qMenuController.setCapabilityManager(capabilities);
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

                    // Fallback resolution if 4K is selected on non-4K sensor
                    if (currentResolution.contains("4K") && !capabilities.is4kSupported()) {
                        currentResolution = "1080p FHD";
                        chipResFps.setText(currentResolution + " " + currentFps);
                    }
                });
            }

            @Override
            public void onCameraError(Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Camera Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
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
        if (uiPanelController != null) {
            cameraController.setNoiseReductionMode(uiPanelController.getNoiseReductionMode());
            cameraController.setEdgeMode(uiPanelController.getEdgeMode());
            cameraController.setAntibandingMode(uiPanelController.getAntibandingMode());
        }
        cameraController.setCinemaMode(currentAppMode == QMenuController.Mode.CINEMA);
        boolean isPhotoMode = (currentAppMode == QMenuController.Mode.PHOTO || currentAppMode == QMenuController.Mode.TIMELAPSE);
        cameraController.startCamera(isFrontCamera, quality, currentFps, isPhotoMode, currentStabilizationMode, true, false, false, 0, false, 100, 33333333L, -1.0f, 5500);
    }

    @Override
    public void onRecordingStarted() {
        runOnUiThread(() -> {
            btnRecord.setImageResource(R.drawable.ic_rec_stop);
            btnGallery.setImageResource(R.drawable.ic_rec_pause);
            if (tvBatteryStorage != null) tvBatteryStorage.setVisibility(View.GONE);
            tvTimer.setVisibility(View.VISIBLE);
            startTimer();
        });
    }

    @Override
    public void onRecordingStopped() {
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

    @Override
    public void onSavingStarted() {
        runOnUiThread(() -> Toast.makeText(this, "Saving video...", Toast.LENGTH_SHORT).show());
    }

    @Override
    public void onSaveComplete(Uri uri, int fps) {
        runOnUiThread(() -> {
            Toast.makeText(this, "Video Saved to Gallery!", Toast.LENGTH_SHORT).show();
            updateGalleryThumbnail();
        });
    }

    @Override
    public void onMergeComplete(Uri uri, int fps) {
        runOnUiThread(() -> {
            Toast.makeText(this, "Merged Video Saved!", Toast.LENGTH_SHORT).show();
            updateGalleryThumbnail();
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

    private void startTimer() {
        if (timerRunnable != null) {
            return;
        }
        timerRunnable = new Runnable() {
            @Override
            public void run() {
                secondsElapsed++;
                int hrs = secondsElapsed / 3600;
                int mins = (secondsElapsed % 3600) / 60;
                int secs = secondsElapsed % 60;
                tvTimer.setText(String.format(Locale.US, "🔴 %02d:%02d:%02d", hrs, mins, secs));
                timerHandler.postDelayed(this, 1000);
            }
        };
        timerHandler.post(timerRunnable);
    }

    private void pauseTimer() {
        if (timerRunnable != null) {
            timerHandler.removeCallbacks(timerRunnable);
            timerRunnable = null;
        }
    }

    private void stopTimer() {
        pauseTimer();
        secondsElapsed = 0;
    }

    private void updateGalleryThumbnail() {
        Uri latestUri = recordingController.getLatestMediaUri();
        if (latestUri != null && btnGallery != null) {
            btnGallery.setImageURI(latestUri);
        } else if (btnGallery != null) {
            btnGallery.setImageResource(R.drawable.ic_gallery_placeholder);
        }
    }

    private void openLatestMedia() {
        Uri latestUri = recordingController.getLatestMediaUri();
        if (latestUri != null) {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(latestUri, "video/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(intent);
            } catch (Exception e) {
                Intent imgIntent = new Intent(Intent.ACTION_VIEW);
                imgIntent.setDataAndType(latestUri, "image/*");
                imgIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(imgIntent);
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
        if (sensorController != null) sensorController.startSensorListening();
    }

    @Override
    protected void onPause() {
        super.onPause();
        cancelSelfTimer();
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
                float currentZoom = (cameraController != null) ? cameraController.getCurrentZoom() : 1.0f;
                float step = (keyCode == KeyEvent.KEYCODE_VOLUME_UP) ? 0.25f : -0.25f;
                float newZoom = Math.max(0.6f, Math.min(5.0f, currentZoom + step));
                if (cameraController != null) {
                    cameraController.setZoom(newZoom);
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

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (audioDeviceManager != null) audioDeviceManager.release();
        if (cameraExecutor != null) cameraExecutor.shutdown();
    }
}
