package com.example.procamera;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.animation.TranslateAnimation;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.camera.camera2.interop.Camera2Interop;
import androidx.camera.camera2.interop.ExperimentalCamera2Interop;
import androidx.camera.core.CameraControl;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExposureState;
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
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import com.google.common.util.concurrent.ListenableFuture;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private PreviewView previewView;
    private FaceOverlayView faceOverlay;

    // Bottom bar buttons
    private Button btnRecord, btnPro, btnFlip;

    // Settings panel buttons
    private Button btnWB, btnFocus;
    private ImageButton btnSettings;

    private ImageButton btnFlash;

    // Stabilization
    private ImageButton btnStab;

    // Resolution buttons
    private Button btn1080p30, btn1080p24, btn1080p60, btn720p30, btn720p60, btn720p120;

    // Status & timer
    private TextView tvStatus, tvTimer;

    // EXP slider
    private SeekBar seekExposure;

    // PRO sliders
    private SeekBar seekISO, seekShutter;
    private TextView tvISO, tvShutter;

    // Camera
    private VideoCapture<Recorder> videoCapture;
    private ImageCapture imageCapture;
    private Recording recording = null;
    private CameraControl cameraControl;
    private CameraInfo cameraInfo;

    // Face detection
    private FaceDetector faceDetector;
    private ExecutorService cameraExecutor;
    private int frameSkipCounter = 0;
    private boolean manualFocusActive = false;

    // Guidelines
    private GuidelinesOverlayView guidelinesOverlay;
    private android.widget.RadioGroup radioGroupGrid;
    private SwitchCompat switchStraighten;
    private SwitchCompat switchCenterMark;

    // Sensor
    private android.hardware.SensorManager sensorManager;
    private android.hardware.Sensor accelerometer;
    private android.hardware.SensorEventListener sensorListener;

    // Zoom
    private float currentZoom = 1.0f;
    private Button btnZoom1, btnZoom2;

    // Recording
    private java.util.List<android.net.Uri> recordedClips = new java.util.ArrayList<>();
    private boolean isMerging = false;
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private int secondsElapsed = 0;
    private Runnable timerRunnable;

    // State flags
    private boolean autoFocus = true;
    private boolean flashOn = false;
    private boolean isFrontCamera = false;
    private int wbMode = 0;
    private final String[] wbModes = {"AUTO", "SUNNY", "CLOUDY", "INDOOR"};

    // Panel state
    private boolean settingsPanelVisible = false;
    private boolean proPanelVisible = false;

    // Panels & dim overlay
    private android.widget.ScrollView settingsPanel;
    private android.widget.LinearLayout proPanel;
    private android.view.View dimOverlay;

    public enum StabilizationMode { OFF, STEADY, ULTRA }
    private StabilizationMode currentStabMode = StabilizationMode.OFF;

    private int currentISO = 100;
    private long currentShutterNs = 33_333_333L;

    private int currentMode = 0;

    // ── Time-lapse ──────────────────────────────────────────────
    private TimeLapseManager timeLapseManager;
    private Button btnTLFast, btnTLNormal, btnTLSlow, btnTLCustom;
    private Button btnTimeLapseRecord;
    private TextView tvTLHint;
    private android.widget.LinearLayout llTLCustomRow;
    private SeekBar seekTLCustom;
    private TextView tvTLCustomVal;
    private TimeLapseManager.TLMode currentTLMode = TimeLapseManager.TLMode.NORMAL;
    private int tlCustomIntervalSec = 3;

    private static final int PERMISSION_REQUEST_CODE = 100;
    private static final String[] REQUIRED_PERMISSIONS = {
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Core views
        previewView  = findViewById(R.id.previewView);
        faceOverlay  = findViewById(R.id.faceOverlay);
        tvStatus     = findViewById(R.id.tvStatus);
        tvTimer      = findViewById(R.id.tvTimer);
        seekExposure = findViewById(R.id.seekExposure);

        // Bottom bar
        btnRecord = findViewById(R.id.btnRecord);
        btnPro    = findViewById(R.id.btnPro);
        btnFlip   = findViewById(R.id.btnFlip);

        // Top buttons
        btnSettings = findViewById(R.id.btnSettings);
        btnStab     = findViewById(R.id.btnStab);
        btnFlash    = findViewById(R.id.btnFlash);

        // Zoom
        btnZoom1 = findViewById(R.id.btnZoom1);
        btnZoom2 = findViewById(R.id.btnZoom2);

        // Settings panel contents
        btnFocus          = findViewById(R.id.btnFocus);
        btnWB             = findViewById(R.id.btnWB);
        guidelinesOverlay = findViewById(R.id.guidelinesOverlay);
        radioGroupGrid    = findViewById(R.id.radioGroupGrid);
        switchStraighten  = findViewById(R.id.switchStraighten);
        switchCenterMark  = findViewById(R.id.switchCenterMark);

        // Resolution buttons
        btn1080p30  = findViewById(R.id.btn1080p30);
        btn1080p24  = findViewById(R.id.btn1080p24);
        btn1080p60  = findViewById(R.id.btn1080p60);
        btn720p30   = findViewById(R.id.btn720p30);
        btn720p60   = findViewById(R.id.btn720p60);
        btn720p120  = findViewById(R.id.btn720p120);

        // PRO panel
        seekISO     = findViewById(R.id.seekISO);
        seekShutter = findViewById(R.id.seekShutter);
        tvISO       = findViewById(R.id.tvISO);
        tvShutter   = findViewById(R.id.tvShutter);

        // Panels & overlay
        settingsPanel = findViewById(R.id.settingsPanel);
        proPanel      = findViewById(R.id.proPanel);
        dimOverlay    = findViewById(R.id.dimOverlay);

        // Time-lapse views
        btnTLFast          = findViewById(R.id.btnTLFast);
        btnTLNormal        = findViewById(R.id.btnTLNormal);
        btnTLSlow          = findViewById(R.id.btnTLSlow);
        btnTLCustom        = findViewById(R.id.btnTLCustom);
        btnTimeLapseRecord = findViewById(R.id.btnTimeLapseRecord);
        tvTLHint           = findViewById(R.id.tvTLHint);
        llTLCustomRow      = findViewById(R.id.llTLCustomRow);
        seekTLCustom       = findViewById(R.id.seekTLCustom);
        tvTLCustomVal      = findViewById(R.id.tvTLCustomVal);

        // Time-lapse manager
        timeLapseManager = new TimeLapseManager(this);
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
            public void onComplete(android.net.Uri savedUri) {
                tvStatus.setText("Time-lapse saved!");
                Toast.makeText(MainActivity.this, "Time-lapse saved to Gallery!", Toast.LENGTH_LONG).show();
                btnTimeLapseRecord.setText("▶  START TIME-LAPSE");
                btnTimeLapseRecord.setBackgroundTintList(
                        android.content.res.ColorStateList.valueOf(0xFFFF5722));
                tvTimer.setVisibility(android.view.View.INVISIBLE);
            }

            @Override
            public void onError(String message) {
                tvStatus.setText("TL Error");
                Toast.makeText(MainActivity.this, "Error: " + message, Toast.LENGTH_LONG).show();
                btnTimeLapseRecord.setText("▶  START TIME-LAPSE");
                tvTimer.setVisibility(android.view.View.INVISIBLE);
            }
        });

        // Face detector
        FaceDetectorOptions options = new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.15f)
                .build();
        faceDetector = FaceDetection.getClient(options);
        cameraExecutor = Executors.newSingleThreadExecutor();

        if (allPermissionsGranted()) {
            startCamera();
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, PERMISSION_REQUEST_CODE);
        }

        loadPreferences();
        setupListeners();
    }

    // ─────────────────────────────────────────────────────────
    // All button listeners
    // ─────────────────────────────────────────────────────────
    private void setupListeners() {

        // ── Settings panel toggle ──
        btnSettings.setOnClickListener(v -> {
            if (proPanelVisible) closeProPanel();
            if (settingsPanelVisible) closeSettingsPanel();
            else openSettingsPanel();
        });

        // ── Flash toggle ──
        btnFlash.setOnClickListener(v -> {
            flashOn = !flashOn;
            if (cameraControl != null) cameraControl.enableTorch(flashOn);
            btnFlash.setActivated(flashOn);
            tvStatus.setText("Flash: " + (flashOn ? "ON" : "OFF"));
        });

        // ── PRO panel toggle ──
        btnPro.setOnClickListener(v -> {
            if (settingsPanelVisible) closeSettingsPanel();
            if (proPanelVisible) closeProPanel();
            else openProPanel();
        });

        // ── Dim overlay closes whichever panel is open ──
        dimOverlay.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                if (settingsPanelVisible) {
                    float x = event.getRawX();
                    int[] loc = new int[2];
                    settingsPanel.getLocationOnScreen(loc);
                    if (x > loc[0] + settingsPanel.getWidth()) {
                        closeSettingsPanel();
                        return true;
                    }
                }
                if (proPanelVisible) {
                    float y = event.getRawY();
                    int[] loc = new int[2];
                    proPanel.getLocationOnScreen(loc);
                    if (y < loc[1]) {
                        closeProPanel();
                        return true;
                    }
                }
            }
            return false;
        });

        // ── REC button ──
        btnRecord.setOnClickListener(v -> {
            if (recording != null) {
                stopRecording();
            } else {
                if (proPanelVisible) closeProPanel();
                startRecording();
            }
        });

        // ── Flip camera ──
        btnFlip.setOnClickListener(v -> {
            isFrontCamera = !isFrontCamera;
            flashOn = false;
            if (recording != null) {
                recording.stop();
                recording = null;
                tvStatus.setText("Switching camera...");
                timerHandler.postDelayed(() -> {
                    startCamera();
                    timerHandler.postDelayed(() -> startRecording(), 800);
                }, 300);
            } else {
                startCamera();
                tvStatus.setText(isFrontCamera ? "Front Camera" : "Back Camera");
            }
        });

        // ── Stabilization ──
        btnStab.setOnClickListener(this::showStabilizationMenu);

        // ── Zoom ──
        btnZoom1.setOnClickListener(v -> smoothZoomTo(1.0f));
        btnZoom2.setOnClickListener(v -> smoothZoomTo(2.0f));

        // ── Resolution buttons ──
        btn1080p30.setOnClickListener(v  -> setMode(0));
        btn1080p24.setOnClickListener(v  -> setMode(1));
        btn1080p60.setOnClickListener(v  -> setMode(2));
        btn720p30.setOnClickListener(v   -> setMode(3));
        btn720p60.setOnClickListener(v   -> setMode(4));
        btn720p120.setOnClickListener(v  -> setMode(5));

        // ── White Balance ──
        btnWB.setOnClickListener(v -> {
            wbMode = (wbMode + 1) % wbModes.length;
            btnWB.setText(wbModes[wbMode]);
            tvStatus.setText("WB: " + wbModes[wbMode]);
            startCamera();
        });

        // ── Focus ──
        btnFocus.setOnClickListener(v -> {
            autoFocus = !autoFocus;
            if (autoFocus) {
                btnFocus.setText("AF  —  Auto Focus");
                btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.darker_gray));
                tvStatus.setText("Auto Focus ON");
                if (cameraControl != null) cameraControl.cancelFocusAndMetering();
            } else {
                btnFocus.setText("MF  —  Manual Focus");
                btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_orange_dark));
                tvStatus.setText("Focus Locked");
            }
        });

        // ── Grid ──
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
            if (isChecked) startSensorListening();
            else stopSensorListening();
            savePreference("straighten", isChecked);
        });

        switchCenterMark.setOnCheckedChangeListener((btn, isChecked) -> {
            guidelinesOverlay.setShowCenterMark(isChecked);
            savePreference("center_mark", isChecked);
        });

        // ── EXP slider ──
        seekExposure.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (cameraControl != null && cameraInfo != null) {
                    ExposureState exposureState = cameraInfo.getExposureState();
                    if (exposureState.isExposureCompensationSupported()) {
                        int lower = exposureState.getExposureCompensationRange().getLower();
                        int upper = exposureState.getExposureCompensationRange().getUpper();
                        int exposureValue = lower + (int)(progress / 100.0 * (upper - lower));
                        cameraControl.setExposureCompensationIndex(exposureValue);
                        tvStatus.setText("EXP: " + exposureValue);
                    }
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // ── ISO slider ──
        seekISO.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                currentISO = 100 + (int)(progress / 100.0 * (3200 - 100));
                tvISO.setText(String.valueOf(currentISO));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { startCamera(); }
        });

        // ── Shutter speed slider ──
        final int[] shutterValues = {4000, 2000, 1000, 500, 250, 125, 60, 30};
        seekShutter.setMax(shutterValues.length - 1);
        seekShutter.setProgress(shutterValues.length - 1);
        seekShutter.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                currentShutterNs = 1_000_000_000L / shutterValues[progress];
                tvShutter.setText("1/" + shutterValues[progress]);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { startCamera(); }
        });

        // ── Pinch-to-zoom + tap-to-focus ──
        android.view.ScaleGestureDetector scaleGestureDetector = new android.view.ScaleGestureDetector(this,
                new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(android.view.ScaleGestureDetector detector) {
                        if (cameraInfo == null) return true;
                        float minZoom = cameraInfo.getZoomState().getValue() != null ? cameraInfo.getZoomState().getValue().getMinZoomRatio() : 1f;
                        float maxZoom = cameraInfo.getZoomState().getValue() != null ? cameraInfo.getZoomState().getValue().getMaxZoomRatio() : 8f;
                        currentZoom = currentZoom * detector.getScaleFactor();
                        currentZoom = Math.max(minZoom, Math.min(currentZoom, maxZoom));
                        cameraControl.setZoomRatio(currentZoom);
                        updateZoomButtons(currentZoom);
                        tvStatus.setText("Zoom: " + String.format("%.1f", currentZoom) + "x");
                        return true;
                    }
                });

        previewView.setOnTouchListener((v, event) -> {
            scaleGestureDetector.onTouchEvent(event);
            if (event.getPointerCount() == 1) {
                if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) v.setTag(System.currentTimeMillis());
                else if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                    long touchDuration = System.currentTimeMillis() - (long) v.getTag();
                    if (touchDuration >= 500) {
                        lockFocusAt(event.getX(), event.getY());
                        tvStatus.setText("Focus Locked!");
                        Toast.makeText(this, "Focus Locked!", Toast.LENGTH_SHORT).show();
                    } else if (!scaleGestureDetector.isInProgress()) {
                        manualFocusActive = true;
                        tapToFocus(event.getX(), event.getY());
                        tvStatus.setText("Focusing...");
                        timerHandler.postDelayed(() -> manualFocusActive = false, 3000);
                    }
                }
            }
            return true;
        });

        // ── Time-lapse listeners ──
        setupTimeLapseListeners();
    }

    // ─────────────────────────────────────────────────────────
    // Time-lapse listeners
    // ─────────────────────────────────────────────────────────
    private void setupTimeLapseListeners() {

        btnTLFast.setOnClickListener(v   -> selectTLMode(TimeLapseManager.TLMode.FAST));
        btnTLNormal.setOnClickListener(v -> selectTLMode(TimeLapseManager.TLMode.NORMAL));
        btnTLSlow.setOnClickListener(v   -> selectTLMode(TimeLapseManager.TLMode.SLOW));
        btnTLCustom.setOnClickListener(v -> selectTLMode(TimeLapseManager.TLMode.CUSTOM));

        // seekTLCustom: max=59, so progress+1 = 1..60 seconds
        seekTLCustom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tlCustomIntervalSec = progress + 1;
                tvTLCustomVal.setText(tlCustomIntervalSec + "s");
                tvTLHint.setText(TimeLapseManager.getHint(
                        TimeLapseManager.TLMode.CUSTOM, tlCustomIntervalSec * 1000));
                timeLapseManager.setCustomIntervalSeconds(tlCustomIntervalSec);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnTimeLapseRecord.setOnClickListener(v -> {
            if (timeLapseManager.isRecording()) {
                timeLapseManager.stop();
                btnTimeLapseRecord.setText("▶  START TIME-LAPSE");
                btnTimeLapseRecord.setBackgroundTintList(
                        android.content.res.ColorStateList.valueOf(0xFFFF5722));
                stopTimer();
                tvStatus.setText("Processing...");
            } else {
                if (imageCapture == null) {
                    Toast.makeText(this, "Camera not ready", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (recording != null) stopRecording();
                timeLapseManager.setMode(currentTLMode);
                if (currentTLMode == TimeLapseManager.TLMode.CUSTOM) {
                    timeLapseManager.setCustomIntervalSeconds(tlCustomIntervalSec);
                }
                timeLapseManager.setCameraRefs(cameraControl, cameraInfo);
                timeLapseManager.setImageCapture(imageCapture);
                timeLapseManager.start();

                btnTimeLapseRecord.setText("⏹  STOP TIME-LAPSE");
                btnTimeLapseRecord.setBackgroundTintList(
                        ContextCompat.getColorStateList(this, android.R.color.holo_red_dark));
                tvTimer.setVisibility(android.view.View.VISIBLE);
                tvTimer.setText("0 frames");
                tvStatus.setText("● Time-lapse...");
            }
        });
    }

    private void selectTLMode(TimeLapseManager.TLMode mode) {
        currentTLMode = mode;
        timeLapseManager.setMode(mode);

        // Use the app's exact orange (#FF5722) not the system holo color
        android.content.res.ColorStateList orange = android.content.res.ColorStateList.valueOf(0xFFFF5722);
        android.content.res.ColorStateList grey   = android.content.res.ColorStateList.valueOf(0xFF333333);

        btnTLFast.setBackgroundTintList(  mode == TimeLapseManager.TLMode.FAST   ? orange : grey);
        btnTLNormal.setBackgroundTintList(mode == TimeLapseManager.TLMode.NORMAL ? orange : grey);
        btnTLSlow.setBackgroundTintList(  mode == TimeLapseManager.TLMode.SLOW   ? orange : grey);
        btnTLCustom.setBackgroundTintList(mode == TimeLapseManager.TLMode.CUSTOM ? orange : grey);

        llTLCustomRow.setVisibility(
                mode == TimeLapseManager.TLMode.CUSTOM
                        ? android.view.View.VISIBLE
                        : android.view.View.GONE);

        // Make the START button visible and tint it orange
        btnTimeLapseRecord.setVisibility(android.view.View.VISIBLE);
        btnTimeLapseRecord.setBackgroundTintList(orange);

        tvTLHint.setText(TimeLapseManager.getHint(mode, tlCustomIntervalSec * 1000));
    }

    // ─────────────────────────────────────────────────────────
    // Panel open / close with slide animations
    // ─────────────────────────────────────────────────────────

    private void openSettingsPanel() {
        settingsPanel.setVisibility(android.view.View.VISIBLE);
        TranslateAnimation anim = new TranslateAnimation(-settingsPanel.getWidth(), 0, 0, 0);
        anim.setDuration(260);
        anim.setFillAfter(true);
        settingsPanel.startAnimation(anim);
        dimOverlay.setVisibility(android.view.View.VISIBLE);
        settingsPanelVisible = true;
        btnSettings.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_orange_dark));
    }

    private void resetToAutoSettings() {
        if (recording != null) return;
        seekISO.setProgress(0);
        seekShutter.setProgress(seekShutter.getMax());
        tvISO.setText("100");
        tvShutter.setText("1/30");
        currentISO = 100;
        currentShutterNs = 33_333_333L;
        startCamera();
        tvStatus.setText("Auto");
    }

    private void closeSettingsPanel() {
        TranslateAnimation anim = new TranslateAnimation(0, -settingsPanel.getWidth(), 0, 0);
        anim.setDuration(220);
        anim.setFillAfter(false);
        anim.setAnimationListener(new android.view.animation.Animation.AnimationListener() {
            @Override public void onAnimationStart(android.view.animation.Animation a) {}
            @Override public void onAnimationRepeat(android.view.animation.Animation a) {}
            @Override public void onAnimationEnd(android.view.animation.Animation a) {
                settingsPanel.setVisibility(android.view.View.GONE);
                if (!proPanelVisible) dimOverlay.setVisibility(android.view.View.GONE);
            }
        });
        settingsPanel.startAnimation(anim);
        settingsPanelVisible = false;
        btnSettings.setBackgroundTintList(null);
    }

    private void openProPanel() {
        proPanel.setVisibility(android.view.View.VISIBLE);
        TranslateAnimation anim = new TranslateAnimation(0, 0, proPanel.getHeight(), 0);
        anim.setDuration(260);
        anim.setFillAfter(true);
        proPanel.startAnimation(anim);
        dimOverlay.setVisibility(android.view.View.GONE);
        proPanelVisible = true;
        btnPro.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_orange_dark));
    }

    @Override
    public void onBackPressed() {
        if (timeLapseManager != null && timeLapseManager.isRecording()) {
            timeLapseManager.stop();
            return;
        }
        if (proPanelVisible) {
            closeProPanel();
        } else if (settingsPanelVisible) {
            closeSettingsPanel();
        } else {
            super.onBackPressed();
        }
    }

    private void closeProPanel() {
        TranslateAnimation anim = new TranslateAnimation(0, 0, 0, proPanel.getHeight());
        anim.setDuration(220);
        anim.setFillAfter(false);
        anim.setAnimationListener(new android.view.animation.Animation.AnimationListener() {
            @Override public void onAnimationStart(android.view.animation.Animation a) {}
            @Override public void onAnimationRepeat(android.view.animation.Animation a) {}
            @Override public void onAnimationEnd(android.view.animation.Animation a) {
                proPanel.setVisibility(android.view.View.GONE);
                if (settingsPanelVisible) dimOverlay.setVisibility(android.view.View.VISIBLE);
                resetToAutoSettings();
            }
        });
        proPanel.startAnimation(anim);
        proPanelVisible = false;
        btnPro.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.darker_gray));
    }

    // ─────────────────────────────────────────────────────────
    // Camera
    // ─────────────────────────────────────────────────────────

    private void showStabilizationMenu(android.view.View v) {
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
        startCamera();
    }

    private void lockFocusAt(float x, float y) {
        if (cameraControl == null) return;
        autoFocus = false;
        btnFocus.setText("MF  —  Manual Focus");
        btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_orange_dark));
        MeteringPointFactory factory = previewView.getMeteringPointFactory();
        MeteringPoint point = factory.createPoint(x, y);
        FocusMeteringAction action = new FocusMeteringAction.Builder(point).disableAutoCancel().build();
        cameraControl.startFocusAndMetering(action);
    }

    private void smoothZoomTo(float targetZoom) {
        if (cameraControl == null) return;
        currentZoom = targetZoom;
        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(
                cameraInfo.getZoomState().getValue() != null ? cameraInfo.getZoomState().getValue().getZoomRatio() : 1f, targetZoom);
        animator.setDuration(300);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            float zoom = (float) animation.getAnimatedValue();
            if (cameraControl != null) cameraControl.setZoomRatio(zoom);
        });
        animator.start();
        updateZoomButtons(targetZoom);
        tvStatus.setText("Zoom: " + targetZoom + "x");
    }

    private void updateZoomButtons(float zoom) {
        runOnUiThread(() -> {
            btnZoom1.setBackgroundTintList(ContextCompat.getColorStateList(this, zoom > 0.6f && zoom < 1.5f ? android.R.color.holo_orange_dark : android.R.color.darker_gray));
            btnZoom2.setBackgroundTintList(ContextCompat.getColorStateList(this, zoom >= 1.5f ? android.R.color.holo_orange_dark : android.R.color.darker_gray));
        });
    }

    private void startSensorListening() {
        sensorManager = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager == null) return;
        accelerometer = sensorManager.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
        if (accelerometer == null) return;
        sensorListener = new android.hardware.SensorEventListener() {
            @Override
            public void onSensorChanged(android.hardware.SensorEvent event) {
                float ax = event.values[0], ay = event.values[1];
                double angle = Math.toDegrees(Math.atan2(-ax, ay));
                float tilt = 0;
                if (angle >= -45 && angle < 45) tilt = (float) angle;
                else if (angle >= 45 && angle < 135) tilt = (float) (angle - 90);
                else if (angle >= -135 && angle < -45) tilt = (float) (angle + 90);
                else tilt = (float) (angle >= 135 ? angle - 180 : angle + 180);
                guidelinesOverlay.setTiltAngle(tilt);
            }
            @Override public void onAccuracyChanged(android.hardware.Sensor sensor, int accuracy) {}
        };
        sensorManager.registerListener(sensorListener, accelerometer, android.hardware.SensorManager.SENSOR_DELAY_UI);
    }

    private void stopSensorListening() {
        if (sensorManager != null && sensorListener != null) sensorManager.unregisterListener(sensorListener);
    }

    private void setMode(int mode) {
        if (recording != null) {
            Toast.makeText(this, "Stop recording first!", Toast.LENGTH_SHORT).show();
            return;
        }
        currentMode = mode;
        updateModeButtons();
        startCamera();
        String[] modeNames = {"1080p 30", "1080p 24", "1080p 60", "720p 30", "720p 60", "720p 120"};
        tvStatus.setText(modeNames[mode]);
    }

    private void updateModeButtons() {
        int grey = android.R.color.darker_gray, active = android.R.color.holo_orange_dark;
        btn1080p30.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 0 ? active : grey));
        btn1080p24.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 1 ? active : grey));
        btn1080p60.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 2 ? active : grey));
        btn720p30.setBackgroundTintList(ContextCompat.getColorStateList(this,  currentMode == 3 ? active : grey));
        btn720p60.setBackgroundTintList(ContextCompat.getColorStateList(this,  currentMode == 4 ? active : grey));
        btn720p120.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 5 ? active : grey));
    }

    private Quality getQuality() {
        return currentMode < 3 ? Quality.FHD : Quality.HD;
    }

    private int getFPS() {
        switch (currentMode) {
            case 1: return 24;
            case 2: case 4: return 60;
            case 5: return 120;
            default: return 30;
        }
    }

    @OptIn(markerClass = {ExperimentalCamera2Interop.class, androidx.camera.core.ExperimentalGetImage.class})
    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture = ProcessCameraProvider.getInstance(this);
        cameraProviderFuture.addListener(() -> {
            try {
                ProcessCameraProvider cameraProvider = cameraProviderFuture.get();

                // ── Preview Setup ──
                Preview.Builder previewBuilder = new Preview.Builder();
                Camera2Interop.Extender<Preview> previewExtender = new Camera2Interop.Extender<>(previewBuilder);
                applyCamera2Options(previewExtender);
                previewExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, getWBMode(wbMode));

                if (proPanelVisible) {
                    previewExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
                    previewExtender.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, currentISO);
                    previewExtender.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, currentShutterNs);
                } else {
                    previewExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
                }

                Preview preview = previewBuilder.build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                // ── Video Capture Setup ──
                int fps = getFPS();
                Recorder.Builder recorderBuilder = new Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(getQuality()))
                        .setTargetVideoEncodingBitRate(fps > 60 ? 30_000_000 : 50_000_000);

                VideoCapture.Builder<Recorder> videoCaptureBuilder =
                        new VideoCapture.Builder<>(recorderBuilder.build());

                if (currentStabMode != StabilizationMode.OFF) {
                    videoCaptureBuilder.setVideoStabilizationEnabled(true);
                }

                Camera2Interop.Extender<VideoCapture<Recorder>> videoExtender =
                        new Camera2Interop.Extender<>(videoCaptureBuilder);
                applyCamera2Options(videoExtender);

                android.util.Range<Integer> fpsRange = fps > 60
                        ? new android.util.Range<>(30, fps)
                        : new android.util.Range<>(fps, fps);
                videoExtender.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange);

                videoCapture = videoCaptureBuilder.build();

                // ── Image Capture Setup (for Time-lapse) ──
                ImageCapture.Builder imageCaptureBuilder = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY);
                Camera2Interop.Extender<ImageCapture> imageExtender = new Camera2Interop.Extender<>(imageCaptureBuilder);
                applyCamera2Options(imageExtender);
                imageCapture = imageCaptureBuilder.build();

                // ── Image Analysis Setup ──
                ImageAnalysis imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                imageAnalysis.setAnalyzer(cameraExecutor, imageProxy -> {
                    frameSkipCounter++;
                    if (frameSkipCounter % 5 != 0) { imageProxy.close(); return; }

                    // Feed luma to time-lapse manager for smooth exposure ramping
                    android.media.Image lumaImg = imageProxy.getImage();
                    if (lumaImg != null && timeLapseManager != null) {
                        java.nio.ByteBuffer yPlane = lumaImg.getPlanes()[0].getBuffer();
                        long sum = 0;
                        int count = 0;
                        while (yPlane.hasRemaining()) {
                            sum += (yPlane.get() & 0xFF);
                            count++;
                            if (yPlane.remaining() > 16)
                                yPlane.position(yPlane.position() + Math.min(15, yPlane.remaining()));
                        }
                        if (count > 0) timeLapseManager.feedLuma((double) sum / count);
                    }

                    android.media.Image mediaImage = imageProxy.getImage();
                    if (mediaImage != null) {
                        InputImage image = InputImage.fromMediaImage(mediaImage, imageProxy.getImageInfo().getRotationDegrees());
                        faceDetector.process(image)
                                .addOnSuccessListener(faces -> {
                                    faceOverlay.setFaces(faces, imageProxy.getWidth(), imageProxy.getHeight(), isFrontCamera);
                                    if (!faces.isEmpty() && autoFocus && cameraControl != null && !manualFocusActive) {
                                        Face firstFace = faces.get(0);
                                        android.graphics.Rect bounds = firstFace.getBoundingBox();
                                        tapToFocus(
                                                bounds.centerX() / (float) imageProxy.getWidth() * previewView.getWidth(),
                                                bounds.centerY() / (float) imageProxy.getHeight() * previewView.getHeight()
                                        );
                                    }
                                })
                                .addOnFailureListener(e -> faceOverlay.clearFaces())
                                .addOnCompleteListener(task -> imageProxy.close());
                    } else imageProxy.close();
                });

                CameraSelector cameraSelector = isFrontCamera
                        ? CameraSelector.DEFAULT_FRONT_CAMERA
                        : CameraSelector.DEFAULT_BACK_CAMERA;

                cameraProvider.unbindAll();
                var camera = cameraProvider.bindToLifecycle(
                        this, cameraSelector, preview, videoCapture, imageAnalysis, imageCapture);
                cameraControl = camera.getCameraControl();
                cameraInfo    = camera.getCameraInfo();
                cameraControl.enableTorch(flashOn);

                // Keep time-lapse manager in sync with new camera refs
                if (timeLapseManager != null) {
                    timeLapseManager.setImageCapture(imageCapture);
                    timeLapseManager.setCameraRefs(cameraControl, cameraInfo);
                }

            } catch (Exception e) {
                e.printStackTrace();
                runOnUiThread(() -> {
                    Toast.makeText(this, "High FPS not supported (Heat Warning)", Toast.LENGTH_LONG).show();
                    setMode(0);
                });
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    private void applyCamera2Options(Camera2Interop.Extender<?> extender) {
        // 1. DISABLE ARTIFICIAL LOOK
        // EDGE_MODE_OFF: Prevents the "white halos" around objects caused by digital sharpening.
        extender.setCaptureRequestOption(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF);
        // NOISE_REDUCTION_MODE_MINIMAL: Keeps natural film-like grain instead of a "muddy/plastic" look.
        extender.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL);

        // 2. ENABLE HARDWARE CORRECTIONS (Natural Improvement)
        // Fixes purple/green fringing on high-contrast edges (Lens artifact)
        extender.setCaptureRequestOption(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
                CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY);

        // Fixes "Vignetting" (dark corners) caused by the physical lens structure
        extender.setCaptureRequestOption(CaptureRequest.SHADING_MODE,
                CaptureRequest.SHADING_MODE_HIGH_QUALITY);

        // Corrects "Hot Pixels" (stuck bright pixels) on the sensor during long exposures or heat
        extender.setCaptureRequestOption(CaptureRequest.HOT_PIXEL_MODE,
                CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY);

        // 3. OPTIMIZE IMAGE DATA
        // Ensures the most accurate mapping of sensor raw data to the final video frame
        extender.setCaptureRequestOption(CaptureRequest.TONEMAP_MODE,
                CaptureRequest.TONEMAP_MODE_HIGH_QUALITY);

        // 4. STABILIZATION
        applyStabilization(extender);
    }

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    private void applyStabilization(Camera2Interop.Extender<?> extender) {
        // Primary stabilization is now handled by CameraX's native API in startCamera().
        // For 'ULTRA' mode, we can optionally layer Camera2's digital stabilization if supported,
        // but for now, we rely on the native CameraX implementation for better stability.
    }

    private int getWBMode(int mode) {
        switch (mode) {
            case 1: return CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT;
            case 2: return CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT;
            case 3: return CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT;
            default: return CaptureRequest.CONTROL_AWB_MODE_AUTO;
        }
    }

    private void tapToFocus(float x, float y) {
        if (cameraControl == null) return;
        MeteringPointFactory factory = previewView.getMeteringPointFactory();
        MeteringPoint point = factory.createPoint(x, y);
        FocusMeteringAction action = new FocusMeteringAction.Builder(point).build();
        cameraControl.startFocusAndMetering(action);
    }

    // ─────────────────────────────────────────────────────────
    // Recording
    // ─────────────────────────────────────────────────────────

    private void startRecording() {
        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String fileName = "clip_" + recordedClips.size() + "_" + timestamp + ".mp4";
        java.io.File tempFile = new java.io.File(getExternalFilesDir(null), fileName);
        androidx.camera.video.FileOutputOptions fileOutputOptions =
                new androidx.camera.video.FileOutputOptions.Builder(tempFile).build();
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        recording = videoCapture.getOutput()
                .prepareRecording(this, fileOutputOptions)
                .withAudioEnabled()
                .start(ContextCompat.getMainExecutor(this), videoRecordEvent -> {
                    if (videoRecordEvent instanceof VideoRecordEvent.Start) {
                        btnRecord.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_red_dark));
                        btnRecord.setText("STOP");
                        tvStatus.setText("● Recording...");
                        if (recordedClips.isEmpty()) startTimer();
                    } else if (videoRecordEvent instanceof VideoRecordEvent.Finalize) {
                        VideoRecordEvent.Finalize finalizeEvent = (VideoRecordEvent.Finalize) videoRecordEvent;
                        if (!finalizeEvent.hasError()) recordedClips.add(android.net.Uri.fromFile(tempFile));
                        recording = null;
                    }
                });
    }

    private void stopRecording() {
        if (recording != null) {
            recording.stop();
            recording = null;
            tvStatus.setText("Saving...");
            stopTimer();
            btnRecord.setText("REC");
            btnRecord.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_red_light));
            timerHandler.postDelayed(() -> {
                if (recordedClips.size() == 1) saveSingleClip(recordedClips.get(0));
                else if (recordedClips.size() > 1) mergeClips();
            }, 800);
        }
    }

    private void saveSingleClip(android.net.Uri clipUri) {
        new Thread(() -> {
            try {
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, "VID_" + timestamp + ".mp4");
                values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_MOVIES + "/ProCameraApp");
                android.net.Uri newUri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                if (newUri != null) {
                    try (java.io.InputStream in = new java.io.FileInputStream(clipUri.getPath());
                         java.io.OutputStream out = getContentResolver().openOutputStream(newUri)) {
                        byte[] buf = new byte[8192];
                        int len;
                        while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                    }
                    new java.io.File(clipUri.getPath()).delete();
                }
                recordedClips.clear();
                runOnUiThread(() -> {
                    tvStatus.setText("Saved to Gallery!");
                    Toast.makeText(this, "Video saved to Gallery!", Toast.LENGTH_SHORT).show();
                    int fps = getFPS();
                    if (fps >= 60) {
                        Intent intent = new Intent(this, VideoPlayerActivity.class);
                        intent.putExtra("videoUri", newUri.toString());
                        intent.putExtra("captureFps", fps);
                        startActivity(intent);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
                recordedClips.clear();
                runOnUiThread(() -> tvStatus.setText("Ready"));
            }
        }).start();
    }

    private void mergeClips() {
        isMerging = true;
        tvStatus.setText("Merging clips...");
        new Thread(() -> {
            try {
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                String outputPath = getExternalFilesDir(null) + "/VID_" + timestamp + ".mp4";
                android.media.MediaMuxer muxer = new android.media.MediaMuxer(outputPath, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                int videoTrackIndex = -1, audioTrackIndex = -1;
                long videoTimeOffset = 0, audioTimeOffset = 0;
                boolean muxerStarted = false;
                for (android.net.Uri clipUri : recordedClips) {
                    String clipPath = clipUri.getPath();
                    if (clipPath == null) continue;
                    android.media.MediaExtractor extractor = new android.media.MediaExtractor();
                    extractor.setDataSource(clipPath);
                    int clipVideoTrack = -1, clipAudioTrack = -1;
                    int localVideoTrack = -1, localAudioTrack = -1;
                    for (int i = 0; i < extractor.getTrackCount(); i++) {
                        android.media.MediaFormat format = extractor.getTrackFormat(i);
                        String mime = format.getString(android.media.MediaFormat.KEY_MIME);
                        if (mime != null && mime.startsWith("video/")) {
                            clipVideoTrack = i;
                            if (videoTrackIndex == -1) videoTrackIndex = muxer.addTrack(format);
                            localVideoTrack = videoTrackIndex;
                        } else if (mime != null && mime.startsWith("audio/")) {
                            clipAudioTrack = i;
                            if (audioTrackIndex == -1) audioTrackIndex = muxer.addTrack(format);
                            localAudioTrack = audioTrackIndex;
                        }
                    }
                    if (!muxerStarted) { muxer.start(); muxerStarted = true; }
                    android.media.MediaCodec.BufferInfo bufferInfo = new android.media.MediaCodec.BufferInfo();
                    java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(1024 * 1024);
                    if (clipVideoTrack >= 0) {
                        extractor.selectTrack(clipVideoTrack);
                        long lastTime = 0;
                        while (true) {
                            int size = extractor.readSampleData(buffer, 0);
                            if (size < 0) break;
                            bufferInfo.offset = 0; bufferInfo.size = size;
                            bufferInfo.presentationTimeUs = extractor.getSampleTime() + videoTimeOffset;
                            int flags = extractor.getSampleFlags();
                            bufferInfo.flags = (flags & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                            lastTime = bufferInfo.presentationTimeUs;
                            muxer.writeSampleData(localVideoTrack, buffer, bufferInfo);
                            extractor.advance();
                        }
                        videoTimeOffset = lastTime + 33333;
                        extractor.unselectTrack(clipVideoTrack);
                    }
                    if (clipAudioTrack >= 0) {
                        extractor.selectTrack(clipAudioTrack);
                        long lastTime = 0;
                        while (true) {
                            int size = extractor.readSampleData(buffer, 0);
                            if (size < 0) break;
                            bufferInfo.offset = 0; bufferInfo.size = size;
                            bufferInfo.presentationTimeUs = extractor.getSampleTime() + audioTimeOffset;
                            int flags = extractor.getSampleFlags();
                            bufferInfo.flags = (flags & android.media.MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                            lastTime = bufferInfo.presentationTimeUs;
                            muxer.writeSampleData(localAudioTrack, buffer, bufferInfo);
                            extractor.advance();
                        }
                        audioTimeOffset = lastTime + 23220;
                        extractor.unselectTrack(clipAudioTrack);
                    }
                    extractor.release();
                }
                if (muxerStarted) { muxer.stop(); muxer.release(); }
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, "VID_" + timestamp + ".mp4");
                values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_MOVIES + "/ProCameraApp");
                android.net.Uri finalUri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                if (finalUri != null) {
                    try (java.io.InputStream in = new java.io.FileInputStream(outputPath);
                         java.io.OutputStream out = getContentResolver().openOutputStream(finalUri)) {
                        byte[] buf = new byte[8192]; int len;
                        while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
                    }
                }
                new java.io.File(outputPath).delete();
                for (android.net.Uri uri : recordedClips) new java.io.File(uri.getPath()).delete();
                recordedClips.clear();
                isMerging = false;
                runOnUiThread(() -> {
                    tvStatus.setText("Merged & Saved!");
                    Toast.makeText(this, "Video merged and saved to Gallery!", Toast.LENGTH_SHORT).show();
                    int fps = getFPS();
                    if (fps >= 60) {
                        Intent intent = new Intent(this, VideoPlayerActivity.class);
                        intent.putExtra("videoUri", finalUri.toString());
                        intent.putExtra("captureFps", fps);
                        startActivity(intent);
                    }
                });
            } catch (Exception e) {
                e.printStackTrace();
                recordedClips.clear();
                isMerging = false;
                runOnUiThread(() -> tvStatus.setText("Ready"));
            }
        }).start();
    }

    // ─────────────────────────────────────────────────────────
    // Timer
    // ─────────────────────────────────────────────────────────

    private void startTimer() {
        secondsElapsed = 0;
        tvTimer.setVisibility(android.view.View.VISIBLE);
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
        tvTimer.setVisibility(android.view.View.INVISIBLE);
        tvTimer.setText("00:00");
        secondsElapsed = 0;
    }

    // ─────────────────────────────────────────────────────────
    // Permissions & lifecycle
    // ─────────────────────────────────────────────────────────

    private boolean allPermissionsGranted() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();
        faceDetector.close();
        stopSensorListening();
        if (timeLapseManager != null) timeLapseManager.release();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (allPermissionsGranted()) startCamera();
            else {
                Toast.makeText(this, "Permissions denied!", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    // ─────────────────────────────────────────────────────────
    // Preferences
    // ─────────────────────────────────────────────────────────

    private void savePreference(String key, String value) {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);
        pref.edit().putString(key, value).apply();
    }

    private void savePreference(String key, boolean value) {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);
        pref.edit().putBoolean(key, value).apply();
    }

    private void loadPreferences() {
        SharedPreferences pref = getSharedPreferences("ProCameraPrefs", MODE_PRIVATE);

        // Grid Type
        String gridTypeName = pref.getString("grid_type", GuidelinesOverlayView.GridType.NONE.name());
        GuidelinesOverlayView.GridType gridType = GuidelinesOverlayView.GridType.valueOf(gridTypeName);
        guidelinesOverlay.setGridType(gridType);

        // Update RadioGroup UI
        int radioId = R.id.radioNone;
        if (gridType == GuidelinesOverlayView.GridType.RULE_OF_THIRDS) radioId = R.id.radioRuleOfThirds;
        else if (gridType == GuidelinesOverlayView.GridType.DIAGONAL_PHI) radioId = R.id.radioDiagonalPhi;
        else if (gridType == GuidelinesOverlayView.GridType.GOLDEN_TRIANGLE) radioId = R.id.radioGoldenTriangle;
        else if (gridType == GuidelinesOverlayView.GridType.PHI_GRID) radioId = R.id.radioPhiGrid;
        else if (gridType == GuidelinesOverlayView.GridType.FIBONACCI_SPIRAL) radioId = R.id.radioFibonacci;
        radioGroupGrid.check(radioId);

        // Straighten
        boolean straighten = pref.getBoolean("straighten", false);
        switchStraighten.setChecked(straighten);
        guidelinesOverlay.setShowStraighten(straighten);
        if (straighten) startSensorListening();

        // Center Mark
        boolean centerMark = pref.getBoolean("center_mark", false);
        switchCenterMark.setChecked(centerMark);
        guidelinesOverlay.setShowCenterMark(centerMark);
    }
}