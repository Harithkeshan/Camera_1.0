package com.harithkeshan.procamera;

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
import androidx.camera.video.Recorder;
import androidx.camera.video.VideoCapture;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private PreviewView previewView;
    private FaceOverlayView faceOverlay;
    private GuidelinesOverlayView guidelinesOverlay;

    // Bottom bar buttons
    private Button btnRecord, btnPro, btnFlip;
    // Settings panel buttons
    private Button btnWB, btnFocus;
    private ImageButton btnSettings, btnFlash, btnStab;
    // Resolution buttons
    private Button btn1080p30, btn1080p24, btn1080p60, btn720p30, btn720p60, btn720p120;
    // Status & timer
    private TextView tvStatus, tvTimer;
    // EXP slider
    private SeekBar seekExposure;
    // PRO sliders
    private SeekBar seekISO, seekShutter;
    private TextView tvISO, tvShutter;
    
    // Grid & Sensor
    private RadioGroup radioGroupGrid;
    private SwitchCompat switchStraighten, switchCenterMark;

    // Zoom
    private Button btnZoom1, btnZoom2;

    // Time-lapse views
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
    private int wbMode = 0;
    private final String[] wbModes = {"AUTO", "SUNNY", "CLOUDY", "INDOOR"};
    
    public enum StabilizationMode { OFF, STEADY, ULTRA }
    private StabilizationMode currentStabMode = StabilizationMode.OFF;

    private int currentISO = 100;
    private long currentShutterNs = 33_333_333L;
    private int currentMode = 0;
    private boolean manualFocusActive = false;
    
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
    private TimeLapseManager timeLapseManager;
    private ExecutorService cameraExecutor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        
        cameraExecutor = Executors.newSingleThreadExecutor();
        faceDetectionAnalyzer = new FaceDetectionAnalyzer();
        timeLapseManager = new TimeLapseManager(this);

        initControllers();
        setupListeners();
        setupTimeLapseListeners();
        loadPreferences();

        if (allPermissionsGranted()) {
            cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
        } else {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, PERMISSION_REQUEST_CODE);
        }
    }

    private void initViews() {
        previewView = findViewById(R.id.previewView);
        faceOverlay = findViewById(R.id.faceOverlay);
        tvStatus = findViewById(R.id.tvStatus);
        tvTimer = findViewById(R.id.tvTimer);
        seekExposure = findViewById(R.id.seekExposure);
        btnRecord = findViewById(R.id.btnRecord);
        btnPro = findViewById(R.id.btnPro);
        btnFlip = findViewById(R.id.btnFlip);
        btnSettings = findViewById(R.id.btnSettings);
        btnStab = findViewById(R.id.btnStab);
        btnFlash = findViewById(R.id.btnFlash);
        btnZoom1 = findViewById(R.id.btnZoom1);
        btnZoom2 = findViewById(R.id.btnZoom2);
        btnFocus = findViewById(R.id.btnFocus);
        btnWB = findViewById(R.id.btnWB);
        guidelinesOverlay = findViewById(R.id.guidelinesOverlay);
        radioGroupGrid = findViewById(R.id.radioGroupGrid);
        switchStraighten = findViewById(R.id.switchStraighten);
        switchCenterMark = findViewById(R.id.switchCenterMark);
        btn1080p30 = findViewById(R.id.btn1080p30);
        btn1080p24 = findViewById(R.id.btn1080p24);
        btn1080p60 = findViewById(R.id.btn1080p60);
        btn720p30 = findViewById(R.id.btn720p30);
        btn720p60 = findViewById(R.id.btn720p60);
        btn720p120 = findViewById(R.id.btn720p120);
        seekISO = findViewById(R.id.seekISO);
        seekShutter = findViewById(R.id.seekShutter);
        tvISO = findViewById(R.id.tvISO);
        tvShutter = findViewById(R.id.tvShutter);
        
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
                findViewById(R.id.dimOverlay), btnSettings, btnPro, 
                this::resetToAutoSettings, 
                () -> cameraController.updateCameraDynamicOptions(wbMode, false, currentISO, currentShutterNs));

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
                    setMode(0);
                });
            }
        });

        recordingController = new RecordingController(this, new RecordingController.Callbacks() {
            @Override
            public void onRecordingStarted() {
                runOnUiThread(() -> {
                    btnRecord.setBackgroundTintList(ContextCompat.getColorStateList(MainActivity.this, android.R.color.holo_red_dark));
                    btnRecord.setText("STOP");
                    tvStatus.setText("● Recording...");
                    if (!recordingController.hasClips()) startTimer();
                });
            }
            @Override
            public void onRecordingStopped() {
                runOnUiThread(() -> {
                    btnRecord.setText("REC");
                    btnRecord.setBackgroundTintList(ContextCompat.getColorStateList(MainActivity.this, android.R.color.holo_red_light));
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
                    if (fps >= 60) launchVideoPlayer(uri, fps);
                });
            }
            @Override
            public void onMergeComplete(Uri uri, int fps) {
                runOnUiThread(() -> {
                    tvStatus.setText("Merged & Saved!");
                    Toast.makeText(MainActivity.this, "Video merged and saved to Gallery!", Toast.LENGTH_SHORT).show();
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

    private void launchVideoPlayer(Uri uri, int fps) {
        Intent intent = new Intent(this, VideoPlayerActivity.class);
        intent.putExtra("videoUri", uri.toString());
        intent.putExtra("captureFps", fps);
        startActivity(intent);
    }

    private void setupListeners() {
        btnSettings.setOnClickListener(v -> uiPanelController.toggleSettingsPanel());
        btnPro.setOnClickListener(v -> uiPanelController.toggleProPanel());

        btnFlash.setOnClickListener(v -> {
            flashOn = !flashOn;
            btnFlash.setActivated(flashOn);
            tvStatus.setText("Flash: " + (flashOn ? "ON" : "OFF"));
            cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
        });

        btnRecord.setOnClickListener(v -> {
            if (recordingController.isRecording()) {
                recordingController.stopRecording(cameraController.getFPS(currentMode));
            } else {
                if (uiPanelController.isProPanelVisible()) uiPanelController.closeProPanel();
                recordingController.startRecording();
            }
        });

        btnFlip.setOnClickListener(v -> {
            isFrontCamera = !isFrontCamera;
            flashOn = false;
            if (recordingController.isRecording()) {
                // Camera switch: stop current segment but do NOT trigger save/merge yet
                recordingController.stopCurrentSegment(cameraController.getFPS(currentMode), false);
                tvStatus.setText("Switching camera...");
                timerHandler.postDelayed(() -> {
                    cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
                    timerHandler.postDelayed(() -> recordingController.startRecording(), CAMERA_SWITCH_DELAY_MS);
                }, 300);
            } else {
                cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
                tvStatus.setText(isFrontCamera ? "Front Camera" : "Back Camera");
            }
        });

        btnStab.setOnClickListener(this::showStabilizationMenu);

        btnZoom1.setOnClickListener(v -> smoothZoomTo(1.0f));
        btnZoom2.setOnClickListener(v -> smoothZoomTo(2.0f));

        btn1080p30.setOnClickListener(v -> setMode(0));
        btn1080p24.setOnClickListener(v -> setMode(1));
        btn1080p60.setOnClickListener(v -> setMode(2));
        btn720p30.setOnClickListener(v -> setMode(3));
        btn720p60.setOnClickListener(v -> setMode(4));
        btn720p120.setOnClickListener(v -> setMode(5));

        btnWB.setOnClickListener(v -> {
            wbMode = (wbMode + 1) % wbModes.length;
            btnWB.setText(wbModes[wbMode]);
            tvStatus.setText("WB: " + wbModes[wbMode]);
            cameraController.updateCameraDynamicOptions(wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
        });

        btnFocus.setOnClickListener(v -> {
            autoFocus = !autoFocus;
            if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setAutoFocusEnabled(autoFocus);
            if (autoFocus) {
                btnFocus.setText("AF  —  Auto Focus");
                btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.darker_gray));
                tvStatus.setText("Auto Focus ON");
                // Reset to AF (simplification: re-run startCamera to reset AF easily)
                cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
            } else {
                btnFocus.setText("MF  —  Manual Focus");
                btnFocus.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_orange_dark));
                tvStatus.setText("Focus Locked");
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
            @Override public void onStopTrackingTouch(SeekBar seekBar) { cameraController.updateCameraDynamicOptions(wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs); }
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
            @Override public void onStopTrackingTouch(SeekBar seekBar) { cameraController.updateCameraDynamicOptions(wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs); }
        });

        ScaleGestureDetector scaleGestureDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        float zoom = cameraController.getCurrentZoom() * detector.getScaleFactor();
                        zoom = Math.max(CameraController.MIN_ZOOM, Math.min(zoom, CameraController.MAX_ZOOM));
                        smoothZoomTo(zoom);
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
                        cameraController.lockFocusAt(event.getX(), event.getY());
                        tvStatus.setText("Focus Locked!");
                        Toast.makeText(this, "Focus Locked!", Toast.LENGTH_SHORT).show();
                    } else if (!scaleGestureDetector.isInProgress()) {
                        manualFocusActive = true;
                        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setManualFocusActive(true);
                        cameraController.tapToFocus(event.getX(), event.getY());
                        tvStatus.setText("Focusing...");
                        timerHandler.postDelayed(() -> {
                            manualFocusActive = false;
                            if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.setManualFocusActive(false);
                        }, FOCUS_RESET_DELAY_MS);
                    }
                }
            }
            return true;
        });
    }

    private void setupTimeLapseListeners() {
        btnTLFast.setOnClickListener(v -> selectTLMode(TimeLapseManager.TLMode.FAST));
        btnTLNormal.setOnClickListener(v -> selectTLMode(TimeLapseManager.TLMode.NORMAL));
        btnTLSlow.setOnClickListener(v -> selectTLMode(TimeLapseManager.TLMode.SLOW));
        btnTLCustom.setOnClickListener(v -> selectTLMode(TimeLapseManager.TLMode.CUSTOM));

        seekTLCustom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tlCustomIntervalSec = progress + 1;
                tvTLCustomVal.setText(tlCustomIntervalSec + "s");
                timeLapseManager.setCustomIntervalSeconds(tlCustomIntervalSec);
                tvTLHint.setText(timeLapseManager.getHint());
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        btnTimeLapseRecord.setOnClickListener(v -> {
            if (timeLapseManager.isRecording()) {
                timeLapseManager.stop();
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

                btnTimeLapseRecord.setText("⏹  STOP TIME-LAPSE");
                btnTimeLapseRecord.setBackgroundTintList(ContextCompat.getColorStateList(this, android.R.color.holo_red_dark));
                tvTimer.setVisibility(View.VISIBLE);
                tvTimer.setText("0 frames");
                tvStatus.setText("● Time-lapse...");
            }
        });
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

    private void resetToAutoSettings() {
        if (recordingController.isRecording()) return;
        seekISO.setProgress(0);
        seekShutter.setProgress(seekShutter.getMax());
        tvISO.setText("100");
        tvShutter.setText("1/30");
        currentISO = 100;
        currentShutterNs = 33_333_333L;
        cameraController.updateCameraDynamicOptions(wbMode, false, currentISO, currentShutterNs);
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
        cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
    }

    private void smoothZoomTo(float targetZoom) {
        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(cameraController.getCurrentZoom(), targetZoom);
        animator.setDuration(ZOOM_ANIMATION_DURATION_MS);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            float zoom = (float) animation.getAnimatedValue();
            cameraController.setCurrentZoom(zoom);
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

    private void setMode(int mode) {
        if (recordingController.isRecording()) {
            Toast.makeText(this, "Stop recording first!", Toast.LENGTH_SHORT).show();
            return;
        }
        currentMode = mode;
        updateModeButtons();
        cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
        String[] modeNames = {"1080p 30", "1080p 24", "1080p 60", "720p 30", "720p 60", "720p 120"};
        tvStatus.setText(modeNames[mode]);
    }

    private void updateModeButtons() {
        int grey = android.R.color.darker_gray, active = android.R.color.holo_orange_dark;
        btn1080p30.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 0 ? active : grey));
        btn1080p24.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 1 ? active : grey));
        btn1080p60.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 2 ? active : grey));
        btn720p30.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 3 ? active : grey));
        btn720p60.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 4 ? active : grey));
        btn720p120.setBackgroundTintList(ContextCompat.getColorStateList(this, currentMode == 5 ? active : grey));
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
                cameraController.startCamera(isFrontCamera, currentMode, currentStabMode, autoFocus, manualFocusActive, flashOn, wbMode, uiPanelController.isProPanelVisible(), currentISO, currentShutterNs);
            } else {
                Toast.makeText(this, "Permissions denied!", Toast.LENGTH_SHORT).show();
                finish();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (timeLapseManager != null && timeLapseManager.isRecording()) {
            timeLapseManager.stop();
            return;
        }
        if (uiPanelController.isProPanelVisible()) {
            uiPanelController.closeProPanel();
        } else if (uiPanelController.isSettingsPanelVisible()) {
            uiPanelController.closeSettingsPanel();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cameraExecutor.shutdown();
        if (faceDetectionAnalyzer != null) faceDetectionAnalyzer.stop();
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
    }
}
