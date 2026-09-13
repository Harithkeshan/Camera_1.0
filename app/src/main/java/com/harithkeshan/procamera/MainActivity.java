package com.harithkeshan.procamera;

import com.harithkeshan.procamera.R;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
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
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private PreviewView previewView;
    private FaceOverlayView faceOverlay;
    private CinematicBokehOverlayView bokehOverlay;
    private GuidelinesOverlayView guidelinesOverlay;

    // HUD Info Chips
    private TextView chipISO, chipShutter, chipWB, chipResFps;

    // Bottom Action controls
    private ImageView btnRecord;
    private ImageButton btnFlip;
    private ShapeableImageView btnGallery;

    // Left Sidebar buttons
    private ImageButton btnSettings, btnFlash, btnStab, btnFaceTrack, btnBokeh;

    // Settings panel controls
    private Button btnWB, btnFocus;
    // Noise Reduction buttons
    private Button btnNrMinimal, btnNrFast, btnNrHigh;
    private CameraController.NoiseReductionMode currentNrMode = CameraController.NoiseReductionMode.FAST;
    // Cinematic Bokeh Aperture buttons
    private Button btnBokehOff, btnBokehF4, btnBokehF28, btnBokehF20, btnBokehF14;
    private CinematicBokehProcessor.Aperture currentBokehAperture = CinematicBokehProcessor.Aperture.OFF;
    // Resolution buttons
    private Button btn4K30, btn1080p30, btn1080p24, btn1080p60, btn720p30, btn720p60, btn720p120;
    
    // Status & timer
    private TextView tvStatus, tvTimer;
    // EXP exposure slider
    private SeekBar seekExposure;

    // PRO bottom sheet controls
    private SeekBar seekISO, seekShutter, seekKelvin, seekFocusDist;
    private TextView tvISO, tvShutter, tvKelvin, tvFocusDist;
    private Button btnResetAuto;

    // Cinematic 3D LUT Overlay & Film Simulation Profiles
    private CinematicLutOverlayView lutOverlay;
    private TextView chipLUT;
    private Button btnFilmStd, btnFilmKodak, btnFilmTeal, btnFilmLog, btnFilmEterna, btnFilmNoir;
    private SeekBar seekLutIntensity;
    private TextView tvLutIntensity;
    private FilmSimulationProfile.ProfileType currentFilmProfile = FilmSimulationProfile.ProfileType.NATURAL;
    private float currentLutIntensity = 1.0f;
    
    // Grid & Sensor (Inside settings)
    private RadioGroup radioGroupGrid;
    private SwitchCompat switchStraighten, switchCenterMark;

    // Zoom buttons
    private LinearLayout zoomButtons;
    private TextView btnZoom05, btnZoom1, btnZoom2, btnZoom3;

    // Scrollable Video Resolution & FPS Panel
    private android.widget.HorizontalScrollView resFpsButtonsScroll;
    private TextView btnRes4K30, btnRes1080p30, btnRes1080p24, btnRes1080p60, btnRes720p30, btnRes720p60, btnRes720p120;

    // Slow-Mo & Time-Lapse inline selection pills
    private LinearLayout slowMoButtons, lapseButtons, lapseCustomSeekPanel;
    private TextView btnSloMo60, btnSloMo720p60, btnSloMo120;
    private TextView btnLapse1s, btnLapse3s, btnLapse5s, btnLapse10s, btnLapseCustom;
    private TextView tvLapseCustomVal;
    private SeekBar seekLapseCustom;

    // Bottom Mode carousel tabs
    private TextView tvModePhoto, tvModeVideo, tvModeSlowMo, tvModeLapse;

    // Time-lapse controls (Inside settings)
    private Button btnTLFast, btnTLNormal, btnTLSlow, btnTLCustom, btnTimeLapseRecord;
    private TextView tvTLHint, tvTLCustomVal;
    private LinearLayout llTLCustomRow;
    private SeekBar seekTLCustom;
    
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private int secondsElapsed = 0;
    private Runnable timerRunnable;

    // State flags
    private boolean autoFocus = true;
    private boolean flashOn = false;
    private boolean isFrontCamera = false;
    
    // wbMode options: 0=AUTO, 1=DAYLIGHT, 2=CLOUDY, 3=INCANDESCENT, 4=KELVIN
    private int wbMode = 0;
    private final String[] wbModes = {"AUTO", "SUNNY", "CLOUDY", "INDOOR", "KELVIN"};
    
    public enum StabilizationMode { OFF, STEADY, ULTRA }
    private StabilizationMode currentStabMode = StabilizationMode.OFF;

    private int currentISO = 100;
    private long currentShutterNs = 33_333_333L;
    
    // Quality mode: 0=4K30, 1=1080p30, 2=1080p24, 3=1080p60, 4=720p30, 5=720p60, 6=720p120
    private int currentMode = 1; 
    private boolean manualFocusActive = false;
    private int currentSloMoFps = 120; // default slow mo target 120 FPS
    
    // App Mode: 0=PHOTO, 1=VIDEO, 2=SLOW-MO, 3=TIME-LAPSE
    private int appMode = 1;
    private float currentFocusDist = -1.0f; // -1.0f means AUTO
    private int currentKelvin = 5500;
    private boolean faceTrackActive = true;

    private TimeLapseManager.TLMode currentTLMode = TimeLapseManager.TLMode.NORMAL;
    private int tlCustomIntervalSec = 3;

    private static final int ZOOM_ANIMATION_DURATION_MS = 300;
    private static final int ISO_MIN = 100;
    private static final int ISO_MAX = 3200;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final int LONG_PRESS_DURATION_MS = 500;
    private static final int FOCUS_RESET_DELAY_MS = 3000;
    private static final int CAMERA_SWITCH_DELAY_MS = 800;

    private static final int PERMISSION_REQUEST_CODE = 100;
    private static final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
    };

    // Controllers
    private CameraController cameraController;
    private RecordingController recordingController;
    private UiPanelController uiPanelController;
    private SensorController sensorController;
    private FaceDetectionAnalyzer faceDetectionAnalyzer;
    private CinematicBokehProcessor cinematicBokehProcessor;
    private TimeLapseManager timeLapseManager;
    private ExecutorService cameraExecutor;

    private final Runnable resetManualFocusRunnable = () -> {
        manualFocusActive = false;
        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setManualFocusActive(false);
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        
        cameraExecutor = Executors.newSingleThreadExecutor();
        faceDetectionAnalyzer = new FaceDetectionAnalyzer();
        timeLapseManager = new TimeLapseManager(this);
        cinematicBokehProcessor = new CinematicBokehProcessor();
        cinematicBokehProcessor.setCallback((mask, w, h, rot, isFront, aperture) -> {
            runOnUiThread(() -> {
                if (bokehOverlay != null) {
                    bokehOverlay.updateMask(mask, w, h, rot, isFront, aperture);
                }
            });
        });

        initControllers();
        setupListeners();
        setupTimeLapseListeners();
        setupModeSwitcherListeners();
        loadPreferences();

        updateGalleryThumbnail();

        // Modern OnBackPressed handling
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (timeLapseManager != null && timeLapseManager.isRecording()) {
                    timeLapseManager.stop();
                    return;
                }
                if (uiPanelController.isProPanelVisible()) {
                    uiPanelController.closeProPanel();
                } else if (uiPanelController.isSettingsPanelVisible()) {
                    uiPanelController.closeSettingsPanel();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        if (allPermissionsGranted()) {
            startCameraSource();
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, PERMISSION_REQUEST_CODE);
        }
    }

    private void initViews() {
        previewView = findViewById(R.id.previewView);
        faceOverlay = findViewById(R.id.faceOverlay);
        bokehOverlay = findViewById(R.id.bokehOverlay);
        tvStatus = findViewById(R.id.tvStatus);
        if (tvStatus == null) {
            tvStatus = new TextView(this); // null-safety backup
        }
        tvTimer = findViewById(R.id.tvTimer);
        seekExposure = findViewById(R.id.seekExposure);
        btnRecord = findViewById(R.id.btnRecord);
        btnFlip = findViewById(R.id.btnFlip);
        btnGallery = findViewById(R.id.btnGallery);
        btnSettings = findViewById(R.id.btnSettings);
        btnStab = findViewById(R.id.btnStab);
        btnFlash = findViewById(R.id.btnFlash);
        btnFaceTrack = findViewById(R.id.btnFaceTrack);
        btnBokeh = findViewById(R.id.btnBokeh);
        zoomButtons = findViewById(R.id.zoomButtons);
        btnZoom05 = findViewById(R.id.btnZoom05);
        btnZoom1 = findViewById(R.id.btnZoom1);
        btnZoom2 = findViewById(R.id.btnZoom2);
        btnZoom3 = findViewById(R.id.btnZoom3);

        resFpsButtonsScroll = findViewById(R.id.resFpsButtonsScroll);
        btnRes4K30 = findViewById(R.id.btnRes4K30);
        btnRes1080p30 = findViewById(R.id.btnRes1080p30);
        btnRes1080p24 = findViewById(R.id.btnRes1080p24);
        btnRes1080p60 = findViewById(R.id.btnRes1080p60);
        btnRes720p30 = findViewById(R.id.btnRes720p30);
        btnRes720p60 = findViewById(R.id.btnRes720p60);
        btnRes720p120 = findViewById(R.id.btnRes720p120);

        slowMoButtons = findViewById(R.id.slowMoButtons);
        lapseButtons = findViewById(R.id.lapseButtons);
        lapseCustomSeekPanel = findViewById(R.id.lapseCustomSeekPanel);
        btnSloMo60 = findViewById(R.id.btnSloMo60);
        btnSloMo720p60 = findViewById(R.id.btnSloMo720p60);
        btnSloMo120 = findViewById(R.id.btnSloMo120);
        btnLapse1s = findViewById(R.id.btnLapse1s);
        btnLapse3s = findViewById(R.id.btnLapse3s);
        btnLapse5s = findViewById(R.id.btnLapse5s);
        btnLapse10s = findViewById(R.id.btnLapse10s);
        btnLapseCustom = findViewById(R.id.btnLapseCustom);
        tvLapseCustomVal = findViewById(R.id.tvLapseCustomVal);
        seekLapseCustom = findViewById(R.id.seekLapseCustom);
        btnFocus = findViewById(R.id.btnFocus);
        btnWB = findViewById(R.id.btnWB);
        btnNrMinimal = findViewById(R.id.btnNrMinimal);
        btnNrFast = findViewById(R.id.btnNrFast);
        btnNrHigh = findViewById(R.id.btnNrHigh);
        btnBokehOff = findViewById(R.id.btnBokehOff);
        btnBokehF4 = findViewById(R.id.btnBokehF4);
        btnBokehF28 = findViewById(R.id.btnBokehF28);
        btnBokehF20 = findViewById(R.id.btnBokehF20);
        btnBokehF14 = findViewById(R.id.btnBokehF14);
        guidelinesOverlay = findViewById(R.id.guidelinesOverlay);
        radioGroupGrid = findViewById(R.id.radioGroupGrid);
        switchStraighten = findViewById(R.id.switchStraighten);
        switchCenterMark = findViewById(R.id.switchCenterMark);
        
        btn4K30 = findViewById(R.id.btn4K30);
        btn1080p30 = findViewById(R.id.btn1080p30);
        btn1080p24 = findViewById(R.id.btn1080p24);
        btn1080p60 = findViewById(R.id.btn1080p60);
        btn720p30 = findViewById(R.id.btn720p30);
        btn720p60 = findViewById(R.id.btn720p60);
        btn720p120 = findViewById(R.id.btn720p120);
        
        seekISO = findViewById(R.id.seekISO);
        seekShutter = findViewById(R.id.seekShutter);
        seekKelvin = findViewById(R.id.seekKelvin);
        seekFocusDist = findViewById(R.id.seekFocusDist);
        tvISO = findViewById(R.id.tvISO);
        tvShutter = findViewById(R.id.tvShutter);
        tvKelvin = findViewById(R.id.tvKelvin);
        tvFocusDist = findViewById(R.id.tvFocusDist);
        btnResetAuto = findViewById(R.id.btnResetAuto);
        
        chipISO = findViewById(R.id.chipISO);
        chipShutter = findViewById(R.id.chipShutter);
        chipWB = findViewById(R.id.chipWB);
        chipResFps = findViewById(R.id.chipResFps);
        chipLUT = findViewById(R.id.chipLUT);

        lutOverlay = findViewById(R.id.lutOverlay);
        if (lutOverlay != null) {
            lutOverlay.setTargetPreviewView(previewView);
        }

        btnFilmStd = findViewById(R.id.btnFilmStd);
        btnFilmKodak = findViewById(R.id.btnFilmKodak);
        btnFilmTeal = findViewById(R.id.btnFilmTeal);
        btnFilmLog = findViewById(R.id.btnFilmLog);
        btnFilmEterna = findViewById(R.id.btnFilmEterna);
        btnFilmNoir = findViewById(R.id.btnFilmNoir);
        seekLutIntensity = findViewById(R.id.seekLutIntensity);
        tvLutIntensity = findViewById(R.id.tvLutIntensity);
        
        tvModePhoto = findViewById(R.id.tvModePhoto);
        tvModeVideo = findViewById(R.id.tvModeVideo);
        tvModeSlowMo = findViewById(R.id.tvModeSlowMo);
        tvModeLapse = findViewById(R.id.tvModeLapse);

        btnTLFast = findViewById(R.id.btnTLFast);
        btnTLNormal = findViewById(R.id.btnTLNormal);
        btnTLSlow = findViewById(R.id.btnTLSlow);
        btnTLCustom = findViewById(R.id.btnTLCustom);
        btnTimeLapseRecord = findViewById(R.id.btnTimeLapseRecord);
        tvTLHint = findViewById(R.id.tvTLHint);
        llTLCustomRow = findViewById(R.id.llTLCustomRow);
        seekTLCustom = findViewById(R.id.seekTLCustom);
        tvTLCustomVal = findViewById(R.id.tvTLCustomVal);
    }

    private void initControllers() {
        sensorController = new SensorController(this, guidelinesOverlay);
        
        uiPanelController = new UiPanelController(this, findViewById(R.id.settingsPanel), findViewById(R.id.proPanel), 
                findViewById(R.id.dimOverlay), btnSettings, 
                this::resetToAutoSettings, 
                () -> cameraController.updateCameraDynamicOptions(wbMode, false, currentISO, currentShutterNs, currentFocusDist, currentKelvin));

        cameraController = new CameraController(this, this, previewView, faceDetectionAnalyzer, timeLapseManager, cameraExecutor, new CameraController.Callbacks() {
            @Override
            public void onCameraReady(CameraControl cameraControl, CameraInfo cameraInfo, VideoCapture<Recorder> videoCapture, ImageCapture imageCapture) {
                recordingController.setVideoCapture(videoCapture);
                timeLapseManager.setCameraRefs(cameraControl, cameraInfo);
                timeLapseManager.setImageCapture(imageCapture);
                
                // Initialize EXP slider limits
                if (cameraInfo != null && cameraInfo.getExposureState().isExposureCompensationSupported()) {
                    seekExposure.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                        @Override
                        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                            int lower = cameraInfo.getExposureState().getExposureCompensationRange().getLower();
                            int upper = cameraInfo.getExposureState().getExposureCompensationRange().getUpper();
                            int exposureValue = lower + (int)(progress / 100.0 * (upper - lower));
                            cameraControl.setExposureCompensationIndex(exposureValue);
                            tvStatus.setText("EXP: " + exposureValue);
                        }
                        @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                        @Override public void onStopTrackingTouch(SeekBar seekBar) {}
                    });
                }
            }

            @Override
            public void onCameraError(Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "High FPS not supported (Heat Warning)", Toast.LENGTH_LONG).show();
                    setMode(1);
                });
            }

            @Override
            public void onLensesDiscovered(java.util.List<CameraController.LensInfo> lenses, boolean hasUltraWide, boolean hasTelephoto) {
                runOnUiThread(() -> {
                    if (!isFrontCamera) {
                        btnZoom05.setVisibility(hasUltraWide ? View.VISIBLE : View.GONE);
                    }
                });
            }
        });
        cameraController.setBokehProcessor(cinematicBokehProcessor);

        recordingController = new RecordingController(this, new RecordingController.Callbacks() {
            @Override
            public void onRecordingStarted() {
                runOnUiThread(() -> {
                    btnRecord.setImageResource(R.drawable.bg_shutter_recording);
                    tvTimer.setVisibility(View.VISIBLE);
                    tvStatus.setText("● Recording...");
                    if (!recordingController.hasClips()) startTimer();
                });
            }
            @Override
            public void onRecordingStopped() {
                runOnUiThread(() -> {
                    btnRecord.setImageResource(R.drawable.bg_shutter_video);
                    stopTimer();
                });
            }
            @Override
            public void onSavingStarted() {
                runOnUiThread(() -> tvStatus.setText("Saving..."));
            }
            @Override
            public void onSaveComplete(Uri uri, int fps) {
                runOnUiThread(() -> {
                    tvStatus.setText("Saved to Gallery!");
                    Toast.makeText(MainActivity.this, "Video saved to Gallery!", Toast.LENGTH_SHORT).show();
                    updateGalleryThumbnail();
                    if (fps >= 60) launchVideoPlayer(uri, fps);
                });
            }
            @Override
            public void onMergeComplete(Uri uri, int fps) {
                runOnUiThread(() -> {
                    tvStatus.setText("Merged & Saved!");
                    Toast.makeText(MainActivity.this, "Video merged and saved to Gallery!", Toast.LENGTH_SHORT).show();
                    updateGalleryThumbnail();
                    if (fps >= 60) launchVideoPlayer(uri, fps);
                });
            }
            @Override
            public void onError(String message) {
                runOnUiThread(() -> tvStatus.setText("Ready"));
            }
        });
        
        timeLapseManager.setCallback(new TimeLapseManager.Callback() {
            @Override
            public void onFrameCaptured(int frameCount) {
                tvTimer.setText(frameCount + " frames");
            }
            @Override
            public void onStitchingStarted() {
                tvStatus.setText("Stitching time-lapse...");
                Toast.makeText(MainActivity.this, "Processing time-lapse...", Toast.LENGTH_SHORT).show();
            }
            @Override
            public void onComplete(Uri savedUri) {
                tvStatus.setText("Time-lapse saved!");
                Toast.makeText(MainActivity.this, "Time-lapse saved to Gallery!", Toast.LENGTH_LONG).show();
                btnTimeLapseRecord.setText("▶  START TIME-LAPSE");
                btnTimeLapseRecord.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFF5722));
                tvTimer.setVisibility(View.INVISIBLE);
                updateGalleryThumbnail();
            }
            @Override
            public void onError(String message) {
                tvStatus.setText("TL Error");
                Toast.makeText(MainActivity.this, "Error: " + message, Toast.LENGTH_LONG).show();
                btnTimeLapseRecord.setText("▶  START TIME-LAPSE");
                tvTimer.setVisibility(View.INVISIBLE);
            }
        });
    }

    private void startCameraSource() {
        cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs, currentFocusDist, currentKelvin);
        updateHudChips();
    }

    private void updateCameraOptions() {
        cameraController.updateCameraDynamicOptions(wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs, currentFocusDist, currentKelvin);
        updateHudChips();
    }

    private void launchVideoPlayer(Uri uri, int fps) {
        Intent intent = new Intent(this, VideoPlayerActivity.class);
        intent.putExtra("videoUri", uri.toString());
        intent.putExtra("captureFps", fps);
        startActivity(intent);
    }

    private void setupListeners() {
        btnSettings.setOnClickListener(v -> uiPanelController.toggleSettingsPanel());
        
        // HUD chips toggle PRO panels
        View.OnClickListener proToggler = v -> uiPanelController.toggleProPanel();
        if (chipISO != null) chipISO.setOnClickListener(proToggler);
        if (chipShutter != null) chipShutter.setOnClickListener(proToggler);
        if (chipWB != null) chipWB.setOnClickListener(proToggler);
        if (chipLUT != null) chipLUT.setOnClickListener(proToggler);
        if (chipResFps != null) chipResFps.setOnClickListener(v -> uiPanelController.toggleSettingsPanel());

        if (btnFilmStd != null) btnFilmStd.setOnClickListener(v -> updateFilmProfile(FilmSimulationProfile.ProfileType.NATURAL, currentLutIntensity));
        if (btnFilmKodak != null) btnFilmKodak.setOnClickListener(v -> updateFilmProfile(FilmSimulationProfile.ProfileType.KODAK_2383, currentLutIntensity));
        if (btnFilmTeal != null) btnFilmTeal.setOnClickListener(v -> updateFilmProfile(FilmSimulationProfile.ProfileType.TEAL_AND_ORANGE, currentLutIntensity));
        if (btnFilmLog != null) btnFilmLog.setOnClickListener(v -> updateFilmProfile(FilmSimulationProfile.ProfileType.CINE_LOG, currentLutIntensity));
        if (btnFilmEterna != null) btnFilmEterna.setOnClickListener(v -> updateFilmProfile(FilmSimulationProfile.ProfileType.FUJI_ETERNA, currentLutIntensity));
        if (btnFilmNoir != null) btnFilmNoir.setOnClickListener(v -> updateFilmProfile(FilmSimulationProfile.ProfileType.MONOCHROME_NOIR, currentLutIntensity));

        if (seekLutIntensity != null) {
            seekLutIntensity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    currentLutIntensity = progress / 100.0f;
                    if (tvLutIntensity != null) {
                        tvLutIntensity.setText(progress + "%");
                    }
                    if (lutOverlay != null) {
                        lutOverlay.setIntensity(currentLutIntensity);
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {
                    savePreference("lut_intensity", currentLutIntensity);
                }
            });
        }

        btnFlash.setOnClickListener(v -> {
            flashOn = !flashOn;
            btnFlash.setActivated(flashOn);
            btnFlash.setColorFilter(flashOn ? ContextCompat.getColor(this, R.color.brand_amber) : ContextCompat.getColor(this, R.color.white));
            tvStatus.setText("Flash: " + (flashOn ? "ON" : "OFF"));
            startCameraSource();
        });

        btnRecord.setOnClickListener(v -> {
            if (appMode == 0) {
                takeStillPhoto();
            } else if (appMode == 3) {
                toggleTimeLapse();
            } else {
                if (recordingController.isRecording()) {
                    recordingController.stopRecording(cameraController.getFPS(currentMode));
                } else {
                    if (uiPanelController.isProPanelVisible()) uiPanelController.closeProPanel();
                    recordingController.startRecording();
                }
            }
        });

        btnFlip.setOnClickListener(v -> {
            isFrontCamera = !isFrontCamera;
            flashOn = false;
            cameraController.resetZoomToDefault();
            updateZoomButtons(1.0f);
            if (isFrontCamera) {
                btnZoom05.setVisibility(View.GONE);
            } else {
                btnZoom05.setVisibility(cameraController.hasUltraWide() ? View.VISIBLE : View.GONE);
            }
            if (recordingController.isRecording()) {
                recordingController.stopCurrentSegment(cameraController.getFPS(currentMode), false);
                tvStatus.setText("Switching camera...");
                timerHandler.postDelayed(() -> {
                    startCameraSource();
                    timerHandler.postDelayed(() -> recordingController.startRecording(), CAMERA_SWITCH_DELAY_MS);
                }, 300);
            } else {
                startCameraSource();
                tvStatus.setText(isFrontCamera ? "Front Camera" : "Back Camera");
            }
        });

        btnStab.setOnClickListener(this::showStabilizationMenu);

        btnFaceTrack.setOnClickListener(v -> {
            faceTrackActive = !faceTrackActive;
            faceDetectionAnalyzer.setAutoFocusEnabled(faceTrackActive);
            btnFaceTrack.setColorFilter(faceTrackActive ? ContextCompat.getColor(this, R.color.brand_amber) : ContextCompat.getColor(this, R.color.white));
            Toast.makeText(this, "Face Tracking: " + (faceTrackActive ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
        });

        btnBokeh.setOnClickListener(v -> {
            if (currentBokehAperture == CinematicBokehProcessor.Aperture.OFF) {
                updateBokehAperture(CinematicBokehProcessor.Aperture.F2_0);
                Toast.makeText(this, "Cinematic Bokeh: f/2.0 ON", Toast.LENGTH_SHORT).show();
            } else {
                updateBokehAperture(CinematicBokehProcessor.Aperture.OFF);
                Toast.makeText(this, "Cinematic Bokeh: OFF", Toast.LENGTH_SHORT).show();
            }
        });

        btnBokehOff.setOnClickListener(v -> updateBokehAperture(CinematicBokehProcessor.Aperture.OFF));
        btnBokehF4.setOnClickListener(v -> updateBokehAperture(CinematicBokehProcessor.Aperture.F4_0));
        btnBokehF28.setOnClickListener(v -> updateBokehAperture(CinematicBokehProcessor.Aperture.F2_8));
        btnBokehF20.setOnClickListener(v -> updateBokehAperture(CinematicBokehProcessor.Aperture.F2_0));
        btnBokehF14.setOnClickListener(v -> updateBokehAperture(CinematicBokehProcessor.Aperture.F1_4));

        btnZoom05.setOnClickListener(v -> handleZoomButtonClick(0.5f));
        btnZoom1.setOnClickListener(v -> handleZoomButtonClick(1.0f));
        btnZoom2.setOnClickListener(v -> handleZoomButtonClick(2.0f));
        btnZoom3.setOnClickListener(v -> handleZoomButtonClick(3.0f));

        btn4K30.setOnClickListener(v -> setMode(0));
        btn1080p30.setOnClickListener(v -> setMode(1));
        btn1080p24.setOnClickListener(v -> setMode(2));
        btn1080p60.setOnClickListener(v -> setMode(3));
        btn720p30.setOnClickListener(v -> setMode(4));
        btn720p60.setOnClickListener(v -> setMode(5));
        btn720p120.setOnClickListener(v -> setMode(6));

        btnRes4K30.setOnClickListener(v -> setMode(0));
        btnRes1080p30.setOnClickListener(v -> setMode(1));
        btnRes1080p24.setOnClickListener(v -> setMode(2));
        btnRes1080p60.setOnClickListener(v -> setMode(3));
        btnRes720p30.setOnClickListener(v -> setMode(4));
        btnRes720p60.setOnClickListener(v -> setMode(5));
        btnRes720p120.setOnClickListener(v -> setMode(6));

        btnWB.setOnClickListener(v -> {
            wbMode = (wbMode + 1) % wbModes.length;
            btnWB.setText(wbModes[wbMode]);
            tvStatus.setText("WB: " + wbModes[wbMode]);
            seekKelvin.setEnabled(wbMode == 4);
            seekKelvin.setAlpha(wbMode == 4 ? 1.0f : 0.4f);
            savePreference("wbMode", wbMode);
            updateCameraOptions();
        });

        btnNrMinimal.setOnClickListener(v -> updateNoiseReductionSelection(CameraController.NoiseReductionMode.MINIMAL));
        btnNrFast.setOnClickListener(v -> updateNoiseReductionSelection(CameraController.NoiseReductionMode.FAST));
        btnNrHigh.setOnClickListener(v -> updateNoiseReductionSelection(CameraController.NoiseReductionMode.HIGH_QUALITY));

        btnFocus.setOnClickListener(v -> {
            autoFocus = !autoFocus;
            if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setAutoFocusEnabled(autoFocus);
            if (autoFocus) {
                btnFocus.setText("AF  —  Auto Focus");
                btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.darker_gray));
                tvStatus.setText("Auto Focus ON");
                currentFocusDist = -1.0f;
                seekFocusDist.setProgress(0);
                tvFocusDist.setText("AUTO");
                savePreference("currentFocusDist", currentFocusDist);
                startCameraSource();
            } else {
                btnFocus.setText("MF  —  Manual Focus");
                btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_orange_dark));
                tvStatus.setText("Focus Locked");
                currentFocusDist = 1.0f;
                seekFocusDist.setProgress(11);
                tvFocusDist.setText("1.0m");
                savePreference("currentFocusDist", currentFocusDist);
                updateCameraOptions();
            }
        });

        radioGroupGrid.setOnCheckedChangeListener((group, checkedId) -> {
            GuidelinesOverlayView.GridType selectedType = GuidelinesOverlayView.GridType.NONE;
            if (checkedId == R.id.radioRuleOfThirds) selectedType = GuidelinesOverlayView.GridType.RULE_OF_THIRDS;
            else if (checkedId == R.id.radioDiagonalPhi) selectedType = GuidelinesOverlayView.GridType.DIAGONAL_PHI;
            else if (checkedId == R.id.radioGoldenTriangle) selectedType = GuidelinesOverlayView.GridType.GOLDEN_TRIANGLE;
            else if (checkedId == R.id.radioPhiGrid) selectedType = GuidelinesOverlayView.GridType.PHI_GRID;
            else if (checkedId == R.id.radioFibonacci) selectedType = GuidelinesOverlayView.GridType.FIBONACCI_SPIRAL;
            guidelinesOverlay.setGridType(selectedType);
            savePreference("grid_type", selectedType.name());
        });

        switchStraighten.setOnCheckedChangeListener((btn, isChecked) -> {
            guidelinesOverlay.setShowStraighten(isChecked);
            if (isChecked) sensorController.startSensorListening();
            else sensorController.stopSensorListening();
            savePreference("straighten", isChecked);
        });

        switchCenterMark.setOnCheckedChangeListener((btn, isChecked) -> {
            guidelinesOverlay.setShowCenterMark(isChecked);
            savePreference("center_mark", isChecked);
        });

        seekISO.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                currentISO = ISO_MIN + (int)(progress / 100.0 * (ISO_MAX - ISO_MIN));
                tvISO.setText(String.valueOf(currentISO));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { 
                savePreference("currentISO", currentISO);
                updateCameraOptions(); 
            }
        });

        final int[] shutterValues = {4000, 2000, 1000, 500, 250, 125, 60, 30};
        seekShutter.setMax(shutterValues.length - 1);
        seekShutter.setProgress(shutterValues.length - 1);
        seekShutter.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                currentShutterNs = NANOS_PER_SECOND / shutterValues[progress];
                tvShutter.setText("1/" + shutterValues[progress]);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { 
                savePreference("currentShutterNs", currentShutterNs);
                updateCameraOptions(); 
            }
        });

        seekKelvin.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                // slider max is 60, mapping: 2000K to 8000K (100K intervals)
                currentKelvin = 2000 + (progress * 100);
                tvKelvin.setText(currentKelvin + "K");
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { 
                wbMode = 4; // Kelvin mode
                btnWB.setText("KELVIN");
                seekKelvin.setEnabled(true);
                seekKelvin.setAlpha(1.0f);
                savePreference("wbMode", wbMode);
                savePreference("currentKelvin", currentKelvin);
                updateCameraOptions();
            }
        });

        seekFocusDist.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (progress == 0) {
                    currentFocusDist = -1.0f; // Auto
                    tvFocusDist.setText("AUTO");
                    if (fromUser) {
                        autoFocus = true;
                        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setAutoFocusEnabled(true);
                        btnFocus.setText("AF  —  Auto Focus");
                        btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(MainActivity.this, android.R.color.darker_gray));
                    }
                } else {
                    // map progress 1..100 to focus distance 0.0f..10.0f
                    currentFocusDist = (progress - 1) / 10.0f;
                    tvFocusDist.setText(String.format(Locale.US, "%.1fm", currentFocusDist));
                    if (fromUser) {
                        autoFocus = false;
                        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setAutoFocusEnabled(false);
                        btnFocus.setText("MF  —  Manual Focus");
                        btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(MainActivity.this, android.R.color.holo_orange_dark));
                    }
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { 
                savePreference("currentFocusDist", currentFocusDist);
                updateCameraOptions(); 
            }
        });

        btnResetAuto.setOnClickListener(v -> resetToAutoSettings());

        ScaleGestureDetector scaleGestureDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        float current = cameraController.getCurrentZoom();
                        float nextZoom = current * detector.getScaleFactor();
                        nextZoom = Math.max(cameraController.getMinZoom(), Math.min(nextZoom, cameraController.getMaxZoom()));

                        if (cameraController.needsLensSwitch(nextZoom)) {
                            if (!isAnyRecordingActive()) {
                                cameraController.setCurrentLensType(cameraController.mapUserZoomToLensType(nextZoom));
                                cameraController.setCurrentZoom(nextZoom);
                                startCameraSource();
                                updateZoomButtons(nextZoom);
                                tvStatus.setText(String.format(java.util.Locale.US, "Zoom: %.1fx", nextZoom));
                            } else {
                                cameraController.setCurrentZoom(nextZoom);
                                updateZoomButtons(nextZoom);
                                tvStatus.setText(String.format(java.util.Locale.US, "Zoom: %.1fx", nextZoom));
                            }
                        } else {
                            cameraController.setCurrentZoom(nextZoom);
                            updateZoomButtons(nextZoom);
                            tvStatus.setText(String.format(java.util.Locale.US, "Zoom: %.1fx", nextZoom));
                        }
                        return true;
                    }
                });

        previewView.setOnTouchListener((v, event) -> {
            scaleGestureDetector.onTouchEvent(event);
            if (event.getPointerCount() == 1) {
                if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) v.setTag(System.currentTimeMillis());
                else if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                    long touchDuration = System.currentTimeMillis() - (long) v.getTag();
                    if (touchDuration >= LONG_PRESS_DURATION_MS) {
                        // Reset focus distance to AUTO so hardware AF is active for focus lock
                        currentFocusDist = -1.0f;
                        autoFocus = true;
                        seekFocusDist.setProgress(0);
                        tvFocusDist.setText("AUTO");
                        btnFocus.setText("AF  —  Auto Focus");
                        btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.darker_gray));
                        updateCameraOptions();

                        // Cancel any pending tap-focus auto-reset timer and lock focus permanently until next tap/slider change
                        timerHandler.removeCallbacks(resetManualFocusRunnable);
                        manualFocusActive = true;
                        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setManualFocusActive(true);

                        cameraController.lockFocusAt(event.getX(), event.getY());
                        tvStatus.setText("Focus Locked!");
                        Toast.makeText(this, "Focus Locked!", Toast.LENGTH_SHORT).show();
                    } else if (!scaleGestureDetector.isInProgress()) {
                        // Reset focus distance to AUTO so hardware AF is active for tap to focus
                        currentFocusDist = -1.0f;
                        autoFocus = true;
                        seekFocusDist.setProgress(0);
                        tvFocusDist.setText("AUTO");
                        btnFocus.setText("AF  —  Auto Focus");
                        btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.darker_gray));
                        updateCameraOptions();

                        timerHandler.removeCallbacks(resetManualFocusRunnable);
                        manualFocusActive = true;
                        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setManualFocusActive(true);

                        cameraController.tapToFocus(event.getX(), event.getY());
                        tvStatus.setText("Focusing...");
                        timerHandler.postDelayed(resetManualFocusRunnable, FOCUS_RESET_DELAY_MS);
                    }
                }
            }
            return true;
        });

        btnGallery.setOnClickListener(v -> {
            Uri latestUri = recordingController.getLatestMediaUri();
            if (latestUri != null) {
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(latestUri, latestUri.toString().contains("video") ? "video/*" : "image/*");
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(this, "No Gallery app found", Toast.LENGTH_SHORT).show();
                }
            } else {
                Toast.makeText(this, "No captured media found", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void setupTimeLapseListeners() {
        btnTLFast.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            selectTLMode(TimeLapseManager.TLMode.FAST);
            updateLapseSelection(TimeLapseManager.TLMode.FAST);
        });
        btnTLNormal.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            selectTLMode(TimeLapseManager.TLMode.NORMAL);
            updateLapseSelection(TimeLapseManager.TLMode.NORMAL);
        });
        btnTLSlow.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            selectTLMode(TimeLapseManager.TLMode.SLOW);
            updateLapseSelection(TimeLapseManager.TLMode.SLOW);
        });
        btnTLCustom.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            selectTLMode(TimeLapseManager.TLMode.CUSTOM);
            updateLapseSelection(TimeLapseManager.TLMode.CUSTOM);
        });

        seekTLCustom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && checkRecordingStateAndWarn()) {
                    seekBar.setProgress(tlCustomIntervalSec - 1);
                    return;
                }
                tlCustomIntervalSec = progress + 1;
                tvTLCustomVal.setText(tlCustomIntervalSec + "s");
                timeLapseManager.setCustomIntervalSeconds(tlCustomIntervalSec);
                tvTLHint.setText(timeLapseManager.getHint());
                seekLapseCustom.setProgress(progress);
                tvLapseCustomVal.setText(tlCustomIntervalSec + "s");
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // Main screen Slow-Mo pill option listeners
        btnSloMo60.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            updateSloMoSelection(3);
        });
        btnSloMo720p60.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            updateSloMoSelection(5);
        });
        btnSloMo120.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            updateSloMoSelection(6);
        });

        // Main screen Time-Lapse pill option listeners
        btnLapse1s.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            selectTLMode(TimeLapseManager.TLMode.FAST);
            updateLapseSelection(TimeLapseManager.TLMode.FAST);
        });
        btnLapse3s.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            selectTLMode(TimeLapseManager.TLMode.NORMAL);
            updateLapseSelection(TimeLapseManager.TLMode.NORMAL);
        });
        btnLapse5s.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            tlCustomIntervalSec = 5;
            timeLapseManager.setCustomIntervalSeconds(5);
            selectTLMode(TimeLapseManager.TLMode.CUSTOM);
            updateLapseSelection(TimeLapseManager.TLMode.CUSTOM);
        });
        btnLapse10s.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            selectTLMode(TimeLapseManager.TLMode.SLOW);
            updateLapseSelection(TimeLapseManager.TLMode.SLOW);
        });
        btnLapseCustom.setOnClickListener(v -> {
            if (checkRecordingStateAndWarn()) return;
            tlCustomIntervalSec = seekLapseCustom.getProgress() + 1;
            timeLapseManager.setCustomIntervalSeconds(tlCustomIntervalSec);
            selectTLMode(TimeLapseManager.TLMode.CUSTOM);
            updateLapseSelection(TimeLapseManager.TLMode.CUSTOM);
        });

        seekLapseCustom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && checkRecordingStateAndWarn()) {
                    seekBar.setProgress(tlCustomIntervalSec - 1);
                    return;
                }
                tlCustomIntervalSec = progress + 1;
                tvLapseCustomVal.setText(tlCustomIntervalSec + "s");
                timeLapseManager.setCustomIntervalSeconds(tlCustomIntervalSec);
                tvTLHint.setText(timeLapseManager.getHint());
                
                // Keep settings bottom sheet slider synchronized
                seekTLCustom.setProgress(progress);
                tvTLCustomVal.setText(tlCustomIntervalSec + "s");
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnTimeLapseRecord.setOnClickListener(v -> toggleTimeLapse());
    }

    private void toggleTimeLapse() {
        if (timeLapseManager.isRecording()) {
            timeLapseManager.stop();
            btnRecord.setImageResource(R.drawable.bg_shutter_video);
            btnTimeLapseRecord.setText("▶  START TIME-LAPSE");
            btnTimeLapseRecord.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFF5722));
            stopTimer();
            tvStatus.setText("Processing...");
        } else {
            if (recordingController.isRecording()) recordingController.stopRecording(cameraController.getFPS(currentMode));
            timeLapseManager.setMode(currentTLMode);
            if (currentTLMode == TimeLapseManager.TLMode.CUSTOM) {
                timeLapseManager.setCustomIntervalSeconds(tlCustomIntervalSec);
            }
            timeLapseManager.start();

            btnRecord.setImageResource(R.drawable.bg_shutter_recording);
            btnTimeLapseRecord.setText("⏹  STOP TIME-LAPSE");
            btnTimeLapseRecord.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_red_dark));
            tvTimer.setVisibility(View.VISIBLE);
            tvTimer.setText("0 frames");
            tvStatus.setText("● Time-lapse...");
        }
    }


    private void setupModeSwitcherListeners() {
        tvModePhoto.setOnClickListener(v -> setAppMode(0));
        tvModeVideo.setOnClickListener(v -> setAppMode(1));
        tvModeSlowMo.setOnClickListener(v -> setAppMode(2));
        tvModeLapse.setOnClickListener(v -> setAppMode(3));
        setAppMode(1); // VIDEO default
    }

    private void setAppMode(int mode) {
        if (isAnyRecordingActive()) {
            Toast.makeText(this, "Stop recording first!", Toast.LENGTH_SHORT).show();
            return;
        }
        this.appMode = mode;
        
        tvModePhoto.setTextColor(0x88FFFFFF);
        tvModeVideo.setTextColor(0x88FFFFFF);
        tvModeSlowMo.setTextColor(0x88FFFFFF);
        tvModeLapse.setTextColor(0x88FFFFFF);
        
        TextView selectedTab;
        if (mode == 0) {
            selectedTab = tvModePhoto;
            btnRecord.setImageResource(R.drawable.bg_shutter_photo);
            if (zoomButtons != null) {
                zoomButtons.setVisibility(View.VISIBLE);
                btnZoom05.setVisibility((!isFrontCamera && cameraController.hasUltraWide()) ? View.VISIBLE : View.GONE);
            }
            if (slowMoButtons != null) slowMoButtons.setVisibility(View.GONE);
            if (lapseButtons != null) lapseButtons.setVisibility(View.GONE);
            if (lapseCustomSeekPanel != null) lapseCustomSeekPanel.setVisibility(View.GONE);
        } else if (mode == 1) {
            selectedTab = tvModeVideo;
            btnRecord.setImageResource(R.drawable.bg_shutter_video);
            if (zoomButtons != null) {
                zoomButtons.setVisibility(View.VISIBLE);
                btnZoom05.setVisibility((!isFrontCamera && cameraController.hasUltraWide()) ? View.VISIBLE : View.GONE);
            }
            if (slowMoButtons != null) slowMoButtons.setVisibility(View.GONE);
            if (lapseButtons != null) lapseButtons.setVisibility(View.GONE);
            if (lapseCustomSeekPanel != null) lapseCustomSeekPanel.setVisibility(View.GONE);
            setMode(1); // default settings should be 1080p 30FPS
        } else if (mode == 2) {
            selectedTab = tvModeSlowMo;
            btnRecord.setImageResource(R.drawable.bg_shutter_video);
            if (zoomButtons != null) zoomButtons.setVisibility(View.GONE);
            if (slowMoButtons != null) slowMoButtons.setVisibility(View.VISIBLE);
            if (lapseButtons != null) lapseButtons.setVisibility(View.GONE);
            if (lapseCustomSeekPanel != null) lapseCustomSeekPanel.setVisibility(View.GONE);
            if (currentMode != 3 && currentMode != 5 && currentMode != 6) {
                currentMode = 6; // default to 720p 120fps if previous mode is not slow-mo compatible
            }
            updateSloMoSelection(currentMode);
        } else {
            selectedTab = tvModeLapse;
            btnRecord.setImageResource(R.drawable.bg_shutter_video);
            if (zoomButtons != null) zoomButtons.setVisibility(View.GONE);
            if (slowMoButtons != null) slowMoButtons.setVisibility(View.GONE);
            if (lapseButtons != null) lapseButtons.setVisibility(View.VISIBLE);
            updateLapseSelection(currentTLMode);
        }
        selectedTab.setTextColor(ContextCompat.getColor(this, R.color.brand_amber));
        
        if (appMode == 3) {
            btnTimeLapseRecord.setVisibility(View.VISIBLE);
        } else {
            btnTimeLapseRecord.setVisibility(View.GONE);
        }
        savePreference("appMode", appMode);
    }

    private void takeStillPhoto() {
        tvStatus.setText("Capturing...");
        File photoFile = new File(getExternalFilesDir(null), "IMG_" + System.currentTimeMillis() + ".jpg");
        cameraController.takePicture(photoFile, new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(@NonNull ImageCapture.OutputFileResults results) {
                recordingController.savePhotoToGallery(photoFile, new RecordingController.SimpleCallback() {
                    @Override
                    public void onSuccess(Uri uri) {
                        runOnUiThread(() -> {
                            tvStatus.setText("Photo Saved!");
                            Toast.makeText(MainActivity.this, "Photo saved to Gallery!", Toast.LENGTH_SHORT).show();
                            updateGalleryThumbnail();
                        });
                    }

                    @Override
                    public void onError(String error) {
                        runOnUiThread(() -> tvStatus.setText("Error saving photo"));
                    }
                });
            }

            @Override
            public void onError(@NonNull ImageCaptureException exception) {
                runOnUiThread(() -> {
                    tvStatus.setText("Error capturing");
                    Toast.makeText(MainActivity.this, "Capture failed: " + exception.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void updateGalleryThumbnail() {
        Uri latestUri = recordingController.getLatestMediaUri();
        if (latestUri != null) {
            runOnUiThread(() -> {
                btnGallery.setImageURI(latestUri);
            });
        } else {
            runOnUiThread(() -> {
                btnGallery.setImageResource(R.drawable.ic_gallery_placeholder);
            });
        }
    }

    private void updateHudChips() {
        runOnUiThread(() -> {
            if (chipISO != null) chipISO.setText("ISO " + currentISO);
            
            if (chipShutter != null) {
                long fraction = Math.round((double) NANOS_PER_SECOND / currentShutterNs);
                chipShutter.setText("1/" + fraction + "s");
            }
            
            if (chipWB != null) {
                if (wbMode == 4) {
                    chipWB.setText(currentKelvin + "K");
                } else {
                    chipWB.setText("WB: " + wbModes[wbMode]);
                }
            }
            
            if (chipResFps != null) {
                String[] modeNames = {"4K 30", "1080p 30", "1080p 24", "1080p 60", "720p 30", "720p 60", "720p 120"};
                chipResFps.setText(modeNames[currentMode].toUpperCase(Locale.US));
            }

            if (chipLUT != null) {
                chipLUT.setText("LUT: " + currentFilmProfile.getDisplayName().toUpperCase(Locale.US));
            }
        });
    }

    private void updateFilmProfile(FilmSimulationProfile.ProfileType profile, float intensity) {
        this.currentFilmProfile = profile;
        this.currentLutIntensity = intensity;

        if (lutOverlay != null) {
            lutOverlay.setProfile(profile, intensity);
        }

        if (chipLUT != null) {
            chipLUT.setText("LUT: " + profile.getDisplayName().toUpperCase(Locale.US));
        }

        int activeColor = ContextCompat.getColor(this, R.color.brand_amber);
        int inactiveColor = 0xFF333333;
        int activeTextColor = 0xFF000000;
        int inactiveTextColor = 0xFFFFFFFF;

        updateFilmButtonState(btnFilmStd, profile == FilmSimulationProfile.ProfileType.NATURAL, activeColor, inactiveColor, activeTextColor, inactiveTextColor);
        updateFilmButtonState(btnFilmKodak, profile == FilmSimulationProfile.ProfileType.KODAK_2383, activeColor, inactiveColor, activeTextColor, inactiveTextColor);
        updateFilmButtonState(btnFilmTeal, profile == FilmSimulationProfile.ProfileType.TEAL_AND_ORANGE, activeColor, inactiveColor, activeTextColor, inactiveTextColor);
        updateFilmButtonState(btnFilmLog, profile == FilmSimulationProfile.ProfileType.CINE_LOG, activeColor, inactiveColor, activeTextColor, inactiveTextColor);
        updateFilmButtonState(btnFilmEterna, profile == FilmSimulationProfile.ProfileType.FUJI_ETERNA, activeColor, inactiveColor, activeTextColor, inactiveTextColor);
        updateFilmButtonState(btnFilmNoir, profile == FilmSimulationProfile.ProfileType.MONOCHROME_NOIR, activeColor, inactiveColor, activeTextColor, inactiveTextColor);

        savePreference("film_profile", profile.name());
        savePreference("lut_intensity", intensity);
    }

    private void updateFilmButtonState(Button btn, boolean isSelected, int activeColor, int inactiveColor, int activeTextColor, int inactiveTextColor) {
        if (btn == null) return;
        btn.setBackgroundTintList(android.content.res.ColorStateList.valueOf(isSelected ? activeColor : inactiveColor));
        btn.setTextColor(isSelected ? activeTextColor : inactiveTextColor);
    }

    private void selectTLMode(TimeLapseManager.TLMode mode) {
        currentTLMode = mode;
        timeLapseManager.setMode(mode);
        android.content.res.ColorStateList orange = android.content.res.ColorStateList.valueOf(0xFFFF5722);
        android.content.res.ColorStateList grey = android.content.res.ColorStateList.valueOf(0xFF333333);
        
        btnTLFast.setBackgroundTintList(mode == TimeLapseManager.TLMode.FAST ? orange : grey);
        btnTLNormal.setBackgroundTintList(mode == TimeLapseManager.TLMode.NORMAL ? orange : grey);
        btnTLSlow.setBackgroundTintList(mode == TimeLapseManager.TLMode.SLOW ? orange : grey);
        btnTLCustom.setBackgroundTintList(mode == TimeLapseManager.TLMode.CUSTOM ? orange : grey);
        
        llTLCustomRow.setVisibility(mode == TimeLapseManager.TLMode.CUSTOM ? View.VISIBLE : View.GONE);
        btnTimeLapseRecord.setVisibility(View.VISIBLE);
        btnTimeLapseRecord.setBackgroundTintList(orange);
        tvTLHint.setText(timeLapseManager.getHint());
    }

    private void updateSloMoSelection(int mode) {
        currentMode = mode;
        savePreference("currentMode", currentMode);
        
        int activeColor = ContextCompat.getColor(this, R.color.brand_amber);
        int inactiveColor = ContextCompat.getColor(this, android.R.color.white);
        
        btnSloMo60.setTextColor(mode == 3 ? activeColor : inactiveColor);
        btnSloMo720p60.setTextColor(mode == 5 ? activeColor : inactiveColor);
        btnSloMo120.setTextColor(mode == 6 ? activeColor : inactiveColor);
        
        setMode(mode);
    }

    private void updateLapseSelection(TimeLapseManager.TLMode mode) {
        currentTLMode = mode;
        timeLapseManager.setMode(mode);
        
        int activeColor = ContextCompat.getColor(this, R.color.brand_amber);
        int inactiveColor = ContextCompat.getColor(this, android.R.color.white);
        
        btnLapse1s.setTextColor(mode == TimeLapseManager.TLMode.FAST ? activeColor : inactiveColor);
        btnLapse3s.setTextColor(mode == TimeLapseManager.TLMode.NORMAL ? activeColor : inactiveColor);
        btnLapse5s.setTextColor(mode == TimeLapseManager.TLMode.CUSTOM && tlCustomIntervalSec == 5 ? activeColor : inactiveColor);
        btnLapse10s.setTextColor(mode == TimeLapseManager.TLMode.SLOW ? activeColor : inactiveColor);
        btnLapseCustom.setTextColor(mode == TimeLapseManager.TLMode.CUSTOM && tlCustomIntervalSec != 5 ? activeColor : inactiveColor);
        
        lapseCustomSeekPanel.setVisibility(mode == TimeLapseManager.TLMode.CUSTOM && tlCustomIntervalSec != 5 ? View.VISIBLE : View.GONE);
        tvTLHint.setText(timeLapseManager.getHint());
    }

    private void resetToAutoSettings() {
        if (recordingController.isRecording()) return;
        seekISO.setProgress(0);
        seekShutter.setProgress(seekShutter.getMax());
        seekKelvin.setProgress(35); // 5500K default
        seekFocusDist.setProgress(0); // AUTO
        tvISO.setText("100");
        tvShutter.setText("1/30");
        tvKelvin.setText("5500K");
        tvFocusDist.setText("AUTO");
        currentISO = 100;
        currentShutterNs = 33_333_333L;
        currentFocusDist = -1.0f;
        wbMode = 0; // Auto
        updateFilmProfile(FilmSimulationProfile.ProfileType.NATURAL, 1.0f);
        if (seekLutIntensity != null) seekLutIntensity.setProgress(100);
        if (tvLutIntensity != null) tvLutIntensity.setText("100%");
        updateCameraOptions();
        tvStatus.setText("Auto");
    }

    private void showStabilizationMenu(View v) {
        PopupMenu popup = new PopupMenu(this, v);
        popup.getMenuInflater().inflate(R.menu.menu_stabilization, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.stab_off) updateStabMode(StabilizationMode.OFF);
            else if (id == R.id.stab_steady) updateStabMode(StabilizationMode.STEADY);
            else if (id == R.id.stab_ultra) updateStabMode(StabilizationMode.ULTRA);
            return true;
        });
        popup.show();
    }

    private void updateStabMode(StabilizationMode mode) {
        currentStabMode = mode;
        int iconRes = R.drawable.ic_stab_off;
        String label = "OFF";
        if (mode == StabilizationMode.STEADY) { iconRes = R.drawable.ic_stab_steady; label = "Steady"; }
        else if (mode == StabilizationMode.ULTRA) { iconRes = R.drawable.ic_stab_ultra; label = "Ultra Steady"; }
        btnStab.setImageResource(iconRes);
        Toast.makeText(this, "Stabilization: " + label, Toast.LENGTH_SHORT).show();
        startCameraSource();
    }

    private void handleZoomButtonClick(float targetZoom) {
        if (cameraController.needsLensSwitch(targetZoom)) {
            if (isAnyRecordingActive()) {
                smoothZoomTo(targetZoom);
                return;
            }
            cameraController.setCurrentLensType(cameraController.mapUserZoomToLensType(targetZoom));
            cameraController.setCurrentZoom(targetZoom);
            startCameraSource();
            updateZoomButtons(targetZoom);
            tvStatus.setText(String.format(java.util.Locale.US, "Zoom: %.1fx", targetZoom));
        } else {
            smoothZoomTo(targetZoom);
        }
    }

    private void smoothZoomTo(float targetZoom) {
        if (cameraController.needsLensSwitch(targetZoom)) {
            if (isAnyRecordingActive()) {
                cameraController.setCurrentZoom(targetZoom);
                updateZoomButtons(targetZoom);
                tvStatus.setText(String.format(java.util.Locale.US, "Zoom: %.1fx", targetZoom));
                return;
            }
            cameraController.setCurrentLensType(cameraController.mapUserZoomToLensType(targetZoom));
            cameraController.setCurrentZoom(targetZoom);
            startCameraSource();
            updateZoomButtons(targetZoom);
            tvStatus.setText(String.format(java.util.Locale.US, "Zoom: %.1fx", targetZoom));
            return;
        }

        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(cameraController.getCurrentZoom(), targetZoom);
        animator.setDuration(ZOOM_ANIMATION_DURATION_MS);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            float zoom = (float) animation.getAnimatedValue();
            cameraController.setCurrentZoom(zoom);
        });
        animator.start();
        updateZoomButtons(targetZoom);
        tvStatus.setText(String.format(java.util.Locale.US, "Zoom: %.1fx", targetZoom));
    }

    private void updateZoomButtons(float zoom) {
        runOnUiThread(() -> {
            int activeColor = ContextCompat.getColor(this, R.color.brand_amber);
            int inactiveColor = ContextCompat.getColor(this, android.R.color.white);
            
            btnZoom05.setTextColor(zoom < 0.75f ? activeColor : inactiveColor);
            btnZoom1.setTextColor(zoom >= 0.75f && zoom < 1.5f ? activeColor : inactiveColor);
            btnZoom2.setTextColor(zoom >= 1.5f && zoom < 2.5f ? activeColor : inactiveColor);
            btnZoom3.setTextColor(zoom >= 2.5f ? activeColor : inactiveColor);
        });
    }

    private void setMode(int mode) {
        if (isAnyRecordingActive()) {
            Toast.makeText(this, "Stop recording first!", Toast.LENGTH_SHORT).show();
            return;
        }
        currentMode = mode;
        updateModeButtons();
        updateResFpsSelection(mode);
        startCameraSource();
        String[] modeNames = {"4K 30", "1080p 30", "1080p 24", "1080p 60", "720p 30", "720p 60", "720p 120"};
        tvStatus.setText(modeNames[mode]);
        savePreference("currentMode", currentMode);
    }

    private void updateResFpsSelection(int mode) {
        runOnUiThread(() -> {
            int activeColor = ContextCompat.getColor(this, R.color.brand_amber);
            int inactiveColor = ContextCompat.getColor(this, android.R.color.white);
            
            if (btnRes4K30 != null) btnRes4K30.setTextColor(mode == 0 ? activeColor : inactiveColor);
            if (btnRes1080p30 != null) btnRes1080p30.setTextColor(mode == 1 ? activeColor : inactiveColor);
            if (btnRes1080p24 != null) btnRes1080p24.setTextColor(mode == 2 ? activeColor : inactiveColor);
            if (btnRes1080p60 != null) btnRes1080p60.setTextColor(mode == 3 ? activeColor : inactiveColor);
            if (btnRes720p30 != null) btnRes720p30.setTextColor(mode == 4 ? activeColor : inactiveColor);
            if (btnRes720p60 != null) btnRes720p60.setTextColor(mode == 5 ? activeColor : inactiveColor);
            if (btnRes720p120 != null) btnRes720p120.setTextColor(mode == 6 ? activeColor : inactiveColor);
        });
    }

    private void updateModeButtons() {
        int grey = android.R.color.darker_gray, active = android.R.color.holo_orange_dark;
        if (btn4K30 != null) btn4K30.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 0 ? active : grey));
        btn1080p30.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 1 ? active : grey));
        btn1080p24.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 2 ? active : grey));
        btn1080p60.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 3 ? active : grey));
        btn720p30.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 4 ? active : grey));
        btn720p60.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 5 ? active : grey));
        btn720p120.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 6 ? active : grey));
    }

    private void updateNoiseReductionSelection(CameraController.NoiseReductionMode mode) {
        currentNrMode = mode;
        if (cameraController != null) {
            cameraController.setNoiseReductionMode(mode);
            updateCameraOptions();
        }
        int active = ContextCompat.getColor(this, R.color.brand_amber);
        int grey = 0xFF333333;
        if (btnNrMinimal != null) btnNrMinimal.setBackgroundTintList(android.content.res.ColorStateList.valueOf(mode == CameraController.NoiseReductionMode.MINIMAL ? active : grey));
        if (btnNrFast != null) btnNrFast.setBackgroundTintList(android.content.res.ColorStateList.valueOf(mode == CameraController.NoiseReductionMode.FAST ? active : grey));
        if (btnNrHigh != null) btnNrHigh.setBackgroundTintList(android.content.res.ColorStateList.valueOf(mode == CameraController.NoiseReductionMode.HIGH_QUALITY ? active : grey));
        savePreference("noise_reduction_mode", mode.name());
        String modeName = mode == CameraController.NoiseReductionMode.MINIMAL ? "Minimal" : (mode == CameraController.NoiseReductionMode.FAST ? "Fast" : "High Quality");
        tvStatus.setText("NR: " + modeName);
    }

    private void updateBokehAperture(CinematicBokehProcessor.Aperture aperture) {
        this.currentBokehAperture = aperture;
        if (cinematicBokehProcessor != null) {
            cinematicBokehProcessor.setAperture(aperture);
        }
        if (bokehOverlay != null && aperture == CinematicBokehProcessor.Aperture.OFF) {
            bokehOverlay.clear();
        }

        int active = ContextCompat.getColor(this, R.color.brand_amber);
        int grey = 0xFF333333;
        if (btnBokehOff != null) btnBokehOff.setBackgroundTintList(android.content.res.ColorStateList.valueOf(aperture == CinematicBokehProcessor.Aperture.OFF ? active : grey));
        if (btnBokehF4 != null) btnBokehF4.setBackgroundTintList(android.content.res.ColorStateList.valueOf(aperture == CinematicBokehProcessor.Aperture.F4_0 ? active : grey));
        if (btnBokehF28 != null) btnBokehF28.setBackgroundTintList(android.content.res.ColorStateList.valueOf(aperture == CinematicBokehProcessor.Aperture.F2_8 ? active : grey));
        if (btnBokehF20 != null) btnBokehF20.setBackgroundTintList(android.content.res.ColorStateList.valueOf(aperture == CinematicBokehProcessor.Aperture.F2_0 ? active : grey));
        if (btnBokehF14 != null) btnBokehF14.setBackgroundTintList(android.content.res.ColorStateList.valueOf(aperture == CinematicBokehProcessor.Aperture.F1_4 ? active : grey));

        if (btnBokeh != null) {
            btnBokeh.setColorFilter(aperture != CinematicBokehProcessor.Aperture.OFF ? active : ContextCompat.getColor(this, R.color.white));
        }

        savePreference("bokeh_aperture", aperture.name());
        tvStatus.setText("Bokeh: " + aperture.label);
    }

    private void startTimer() {
        secondsElapsed = 0;
        tvTimer.setVisibility(View.VISIBLE);
        timerRunnable = new Runnable() {
            @Override public void run() {
                secondsElapsed++;
                tvTimer.setText(String.format(Locale.US, "%02d:%02d", secondsElapsed / 60, secondsElapsed % 60));
                timerHandler.postDelayed(this, 1000);
            }
        };
        timerHandler.postDelayed(timerRunnable, 1000);
    }

    private void stopTimer() {
        timerHandler.removeCallbacks(timerRunnable);
        tvTimer.setVisibility(View.INVISIBLE);
        tvTimer.setText("00:00");
        secondsElapsed = 0;
    }

    private boolean allPermissionsGranted() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (allPermissionsGranted()) {
                startCameraSource();
            } else {
                Toast.makeText(this, "Permissions denied!", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateGalleryThumbnail();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();
        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.stop();
        if (cinematicBokehProcessor != null) cinematicBokehProcessor.close();
        if (sensorController != null) sensorController.stopSensorListening();
        if (timeLapseManager != null) timeLapseManager.release();
    }

    private void savePreference(String key, String value) {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);
        pref.edit().putString(key, value).apply();
    }

    private void savePreference(String key, boolean value) {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);
        pref.edit().putBoolean(key, value).apply();
    }

    private void savePreference(String key, int value) {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);
        pref.edit().putInt(key, value).apply();
    }

    private void savePreference(String key, float value) {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);
        pref.edit().putFloat(key, value).apply();
    }

    private void savePreference(String key, long value) {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);
        pref.edit().putLong(key, value).apply();
    }

    private void loadPreferences() {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);

        String gridTypeName = pref.getString("grid_type", GuidelinesOverlayView.GridType.NONE.name());
        GuidelinesOverlayView.GridType gridType = GuidelinesOverlayView.GridType.valueOf(gridTypeName);
        guidelinesOverlay.setGridType(gridType);

        int radioId = R.id.radioNone;
        if (gridType == GuidelinesOverlayView.GridType.RULE_OF_THIRDS) radioId = R.id.radioRuleOfThirds;
        else if (gridType == GuidelinesOverlayView.GridType.DIAGONAL_PHI) radioId = R.id.radioDiagonalPhi;
        else if (gridType == GuidelinesOverlayView.GridType.GOLDEN_TRIANGLE) radioId = R.id.radioGoldenTriangle;
        else if (gridType == GuidelinesOverlayView.GridType.PHI_GRID) radioId = R.id.radioPhiGrid;
        else if (gridType == GuidelinesOverlayView.GridType.FIBONACCI_SPIRAL) radioId = R.id.radioFibonacci;
        radioGroupGrid.check(radioId);

        boolean straighten = pref.getBoolean("straighten", false);
        switchStraighten.setChecked(straighten);
        guidelinesOverlay.setShowStraighten(straighten);
        if (straighten) sensorController.startSensorListening();

        boolean centerMark = pref.getBoolean("center_mark", false);
        switchCenterMark.setChecked(centerMark);
        guidelinesOverlay.setShowCenterMark(centerMark);

        // Load PRO manual configurations
        currentMode = pref.getInt("currentMode", 1);
        wbMode = pref.getInt("wbMode", 0);
        currentISO = pref.getInt("currentISO", 100);
        currentShutterNs = pref.getLong("currentShutterNs", 33_333_333L);
        currentFocusDist = pref.getFloat("currentFocusDist", -1.0f);
        currentKelvin = pref.getInt("currentKelvin", 5500);
        currentSloMoFps = pref.getInt("currentSloMoFps", 120);
        
        int loadedAppMode = pref.getInt("appMode", 1);

        // Update seekbars progress to restore loaded preferences
        seekISO.setProgress((int)(((currentISO - ISO_MIN) / (double)(ISO_MAX - ISO_MIN)) * 100));
        
        // Find shutter progress
        final int[] shutterValues = {4000, 2000, 1000, 500, 250, 125, 60, 30};
        long targetShutter = Math.round((double) NANOS_PER_SECOND / currentShutterNs);
        int shutterProgress = shutterValues.length - 1;
        for (int i = 0; i < shutterValues.length; i++) {
            if (shutterValues[i] <= targetShutter) {
                shutterProgress = i;
                break;
            }
        }
        seekShutter.setProgress(shutterProgress);

        // Kelvin progress
        seekKelvin.setProgress((currentKelvin - 2000) / 100);
        
        // Focus progress
        if (currentFocusDist < 0.0f) {
            seekFocusDist.setProgress(0);
            autoFocus = true;
            if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setAutoFocusEnabled(true);
            btnFocus.setText("AF  —  Auto Focus");
            btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.darker_gray));
        } else {
            seekFocusDist.setProgress((int)(currentFocusDist * 10.0f) + 1);
            autoFocus = false;
            if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setAutoFocusEnabled(false);
            btnFocus.setText("MF  —  Manual Focus");
            btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_orange_dark));
        }

        // Restore Kelvin seek enable/alpha
        seekKelvin.setEnabled(wbMode == 4);
        seekKelvin.setAlpha(wbMode == 4 ? 1.0f : 0.4f);
        btnWB.setText(wbModes[wbMode]);

        String nrName = pref.getString("noise_reduction_mode", CameraController.NoiseReductionMode.FAST.name());
        try {
            currentNrMode = CameraController.NoiseReductionMode.valueOf(nrName);
        } catch (Exception e) {
            currentNrMode = CameraController.NoiseReductionMode.FAST;
        }
        updateNoiseReductionSelection(currentNrMode);

        String bokehName = pref.getString("bokeh_aperture", CinematicBokehProcessor.Aperture.OFF.name());
        try {
            currentBokehAperture = CinematicBokehProcessor.Aperture.valueOf(bokehName);
        } catch (Exception e) {
            currentBokehAperture = CinematicBokehProcessor.Aperture.OFF;
        }
        updateBokehAperture(currentBokehAperture);

        String filmName = pref.getString("film_profile", FilmSimulationProfile.ProfileType.NATURAL.name());
        try {
            currentFilmProfile = FilmSimulationProfile.ProfileType.valueOf(filmName);
        } catch (Exception e) {
            currentFilmProfile = FilmSimulationProfile.ProfileType.NATURAL;
        }
        currentLutIntensity = pref.getFloat("lut_intensity", 1.0f);
        if (seekLutIntensity != null) {
            seekLutIntensity.setProgress((int)(currentLutIntensity * 100));
        }
        if (tvLutIntensity != null) {
            tvLutIntensity.setText((int)(currentLutIntensity * 100) + "%");
        }
        updateFilmProfile(currentFilmProfile, currentLutIntensity);

        updateModeButtons();
        setAppMode(loadedAppMode);
        updateResFpsSelection(currentMode);
        updateZoomButtons(cameraController != null ? cameraController.getCurrentZoom() : 1.0f);
    }

    private boolean isAnyRecordingActive() {
        return (recordingController != null && recordingController.isRecording()) || 
               (timeLapseManager != null && timeLapseManager.isRecording());
    }

    private boolean checkRecordingStateAndWarn() {
        if (isAnyRecordingActive()) {
            Toast.makeText(this, "Stop recording first!", Toast.LENGTH_SHORT).show();
            return true;
        }
        return false;
    }
}

