package com.harithkeshan.procamera;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.transition.TransitionManager;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.ArrayList;
import java.util.List;

public class UiPanelController {

    public interface OnDeepSettingsListener {
        void onCodecChanged(String codec);
        void onBitrateChanged(String bitrate);
        void onColorDepthChanged(String depth, boolean is10Bit);
        void onNoiseReductionChanged(CameraController.NoiseReductionMode mode, String modeName);
        void onEdgeModeChanged(CameraController.EdgeMode mode, String modeName);
        void onAntibandingModeChanged(CameraController.AntibandingMode mode, String modeName);
        void onFrameLineColorChanged(int color, String name);
        void onLookAroundDimChanged(float dim, String name);
        void onHapticsChanged(String hapticsMode);
        void onVolumeKeyActionChanged(String action);
        void onImportCustomLutRequested();
        void onClearCustomLutRequested();
    }

    private interface OnChipSelectedCallback {
        void onSelected(int index, String option);
    }

    private final Context context;
    private final View dimOverlay;
    private final ImageButton btnSettings;
    private final OnDeepSettingsListener deepSettingsListener;

    private static final String PREFS_NAME = "pro_camera_settings_prefs";
    private final SharedPreferences prefs;
    private DeviceCapabilityManager capabilityManager;

    public void setCapabilityManager(DeviceCapabilityManager mgr) {
        this.capabilityManager = mgr;
    }

    private String currentCodec;
    private String currentBitrate;
    private String currentColorDepth;
    private String currentNoiseReduction;
    private String currentEdgeMode;
    private String currentAntibanding;
    private String currentFrameColorName;
    private int currentFrameColor;
    private String currentDimName;
    private float currentDim;
    private String currentVolumeAction;
    private String currentHaptics;
    private TextView tvCustomLutVal;

    public void updateCustomLutDisplay(String name) {
        if (tvCustomLutVal != null) {
            tvCustomLutVal.setText((name != null && !name.isEmpty()) ? name : "Factory Bundled");
        }
    }

    public UiPanelController(Context context, View dimOverlay, ImageButton btnSettings, OnDeepSettingsListener deepSettingsListener) {
        this.context = context;
        this.dimOverlay = dimOverlay;
        this.btnSettings = btnSettings;
        this.deepSettingsListener = deepSettingsListener;
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        loadPreferences();

        if (btnSettings != null) {
            btnSettings.setOnClickListener(v -> showDeepSettingsDialog());
        }
    }

    private void loadPreferences() {
        currentCodec = prefs.getString("pref_video_codec", "H.264 (AVC)");
        currentBitrate = prefs.getString("pref_video_bitrate", "High (50 Mbps)");
        currentColorDepth = prefs.getString("pref_color_depth", "10-bit HDR / Log (1.07B)");
        currentNoiseReduction = prefs.getString("pref_noise_reduction", "Balanced (Fast)");
        currentEdgeMode = prefs.getString("pref_edge_mode", "Cinematic Soft (Anti-Moiré)");
        currentAntibanding = prefs.getString("pref_antibanding", "Auto (Flicker Detect)");
        currentFrameColorName = prefs.getString("pref_frame_color_name", "Neon Green");
        currentFrameColor = prefs.getInt("pref_frame_color_val", Color.parseColor("#00FF66"));
        currentDimName = prefs.getString("pref_dim_name", "25% Cinema Shade");
        currentDim = prefs.getFloat("pref_dim_val", 0.25f);
        currentVolumeAction = prefs.getString("pref_volume_action", "Shutter / Record");
        currentHaptics = prefs.getString("pref_haptics", "Crisp Ticks (ON)");

        HapticFeedbackManager.getInstance(context).setHapticModeByName(currentHaptics);
    }

    public void applyInitialSettings() {
        if (deepSettingsListener != null) {
            deepSettingsListener.onCodecChanged(currentCodec);
            deepSettingsListener.onBitrateChanged(currentBitrate);
            deepSettingsListener.onColorDepthChanged(currentColorDepth, currentColorDepth.contains("10-bit"));
            CameraController.NoiseReductionMode nrMode = CameraController.NoiseReductionMode.FAST;
            if (currentNoiseReduction.contains("Minimal")) nrMode = CameraController.NoiseReductionMode.MINIMAL;
            else if (currentNoiseReduction.contains("Cinema") || currentNoiseReduction.contains("HQ")) nrMode = CameraController.NoiseReductionMode.HIGH_QUALITY;
            deepSettingsListener.onNoiseReductionChanged(nrMode, currentNoiseReduction);
            deepSettingsListener.onEdgeModeChanged(getEdgeMode(), currentEdgeMode);
            deepSettingsListener.onAntibandingModeChanged(getAntibandingMode(), currentAntibanding);
            deepSettingsListener.onFrameLineColorChanged(currentFrameColor, currentFrameColorName);
            deepSettingsListener.onLookAroundDimChanged(currentDim, currentDimName);
            deepSettingsListener.onHapticsChanged(currentHaptics);
            deepSettingsListener.onVolumeKeyActionChanged(currentVolumeAction);
        }
    }

    private float currentUiRotation = 0f;

    public void setUiRotation(float rotation) {
        this.currentUiRotation = rotation;
    }

    public void showDeepSettingsDialog() {
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_deep_settings, null);
        DisplayMetrics displayMetrics = context.getResources().getDisplayMetrics();

        BottomSheetDialog dialog = new BottomSheetDialog(context, R.style.TransparentBottomSheetDialog);
        dialog.setContentView(dialogView);

        int screenHeight = displayMetrics.heightPixels;
        View bottomSheetInternal = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (bottomSheetInternal != null) {
            bottomSheetInternal.setBackground(new ColorDrawable(Color.TRANSPARENT));
            ViewGroup.LayoutParams layoutParams = bottomSheetInternal.getLayoutParams();
            layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
            bottomSheetInternal.setLayoutParams(layoutParams);

            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(bottomSheetInternal);

            // 2-Stage Sheet: Stage 1 = 60% Screen Height, Stage 2 = Full Screen (95%)
            int initialPeekHeight = (int) (screenHeight * 0.60f);
            behavior.setPeekHeight(initialPeekHeight, true);
            behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
            behavior.setFitToContents(false);
            behavior.setExpandedOffset((int) (screenHeight * 0.05f)); // 5% top margin for edge-to-edge feel
            behavior.setHideable(true);
            behavior.setSkipCollapsed(false);

            // Drag handle touch helper for intuitive Up/Down gesture swipes
            View dragHandleContainer = dialogView.findViewById(R.id.dragHandleContainer);
            if (dragHandleContainer != null) {
                dragHandleContainer.setOnTouchListener(new View.OnTouchListener() {
                    private float startY;
                    @Override
                    public boolean onTouch(View v, MotionEvent event) {
                        switch (event.getAction()) {
                            case MotionEvent.ACTION_DOWN:
                                startY = event.getRawY();
                                return true;
                            case MotionEvent.ACTION_UP:
                                float deltaY = event.getRawY() - startY;
                                if (deltaY < -60) {
                                    // Swiped Up -> Expand to Full Screen
                                    behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                                    return true;
                                } else if (deltaY > 60) {
                                    // Swiped Down
                                    if (behavior.getState() == BottomSheetBehavior.STATE_EXPANDED) {
                                        behavior.setState(BottomSheetBehavior.STATE_COLLAPSED);
                                    } else {
                                        dialog.dismiss();
                                    }
                                    return true;
                                }
                                return true;
                        }
                        return false;
                    }
                });
            }
        }

        ViewGroup settingsContainer = dialogView.findViewById(R.id.settingsContainer);
        List<HorizontalScrollView> allTrays = new ArrayList<>();

        // 1. Video Encoding Codec Row
        String[] codecOptions;
        if (capabilityManager != null && capabilityManager.supportsHevc()) {
            codecOptions = new String[]{"H.264 (AVC)", "HEVC (H.265)"};
        } else {
            codecOptions = new String[]{"H.264 (AVC)", "HEVC (H.265) [Unsupported]"};
        }
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowVideoCodec),
                dialogView.findViewById(R.id.tvVideoCodecVal),
                dialogView.findViewById(R.id.scrollVideoCodec),
                dialogView.findViewById(R.id.chipGroupVideoCodec),
                codecOptions,
                null,
                findOptionIndex(codecOptions, currentCodec),
                (index, option) -> {
                    currentCodec = option;
                    prefs.edit().putString("pref_video_codec", currentCodec).apply();
                    if (deepSettingsListener != null) deepSettingsListener.onCodecChanged(currentCodec);
                }
        );

        // 2. Video Bitrate Row
        String[] bitrateOptions;
        if (capabilityManager != null && capabilityManager.isFrontCamera()) {
            bitrateOptions = new String[]{"Standard (25 Mbps)", "High (50 Mbps)", "Cinema Pro (100 Mbps) [Unsupported]"};
        } else {
            bitrateOptions = new String[]{"Standard (25 Mbps)", "High (50 Mbps)", "Cinema Pro (100 Mbps)"};
        }
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowVideoBitrate),
                dialogView.findViewById(R.id.tvVideoBitrateVal),
                dialogView.findViewById(R.id.scrollVideoBitrate),
                dialogView.findViewById(R.id.chipGroupVideoBitrate),
                bitrateOptions,
                null,
                findOptionIndex(bitrateOptions, currentBitrate),
                (index, option) -> {
                    currentBitrate = option;
                    prefs.edit().putString("pref_video_bitrate", currentBitrate).apply();
                    if (deepSettingsListener != null) deepSettingsListener.onBitrateChanged(currentBitrate);
                }
        );

        // 3. Color Bit Depth / Dynamic Range Row
        String[] depthOptions;
        if (capabilityManager != null && capabilityManager.supports10BitHdr()) {
            depthOptions = new String[]{"8-bit Standard (16.7M)", "10-bit HDR / Log (1.07B)"};
        } else {
            depthOptions = new String[]{"8-bit Standard (16.7M)", "10-bit HDR [Unsupported]"};
        }
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowColorDepth),
                dialogView.findViewById(R.id.tvColorDepthVal),
                dialogView.findViewById(R.id.scrollColorDepth),
                dialogView.findViewById(R.id.chipGroupColorDepth),
                depthOptions,
                null,
                findOptionIndex(depthOptions, currentColorDepth),
                (index, option) -> {
                    currentColorDepth = option;
                    prefs.edit().putString("pref_color_depth", currentColorDepth).apply();
                    boolean is10Bit = option.contains("10-bit");
                    if (deepSettingsListener != null) deepSettingsListener.onColorDepthChanged(currentColorDepth, is10Bit);
                }
        );

        // 3b. Custom 3D LUT (.cube) Row
        tvCustomLutVal = dialogView.findViewById(R.id.tvCustomLutVal);
        String currentLutName = FilmSimulationProfile.hasCustomLut()
                ? FilmSimulationProfile.getCustomLutName()
                : "Factory Bundled";
        if (tvCustomLutVal != null) {
            tvCustomLutVal.setText(currentLutName);
        }

        String[] lutActions = new String[]{"Import .cube File...", "Clear Custom LUT"};
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowCustomLut),
                tvCustomLutVal,
                dialogView.findViewById(R.id.scrollCustomLut),
                dialogView.findViewById(R.id.chipGroupCustomLut),
                lutActions,
                null,
                -1,
                (index, option) -> {
                    if (index == 0) {
                        if (deepSettingsListener != null) deepSettingsListener.onImportCustomLutRequested();
                    } else {
                        FilmSimulationProfile.clearCustomLut();
                        if (tvCustomLutVal != null) tvCustomLutVal.setText("Factory Bundled");
                        if (deepSettingsListener != null) deepSettingsListener.onClearCustomLutRequested();
                    }
                }
        );

        // 4. Sensor Noise Reduction Row
        List<String> nrList = new ArrayList<>();
        nrList.add((capabilityManager != null && !capabilityManager.supportsNoiseReductionMode(CameraController.NoiseReductionMode.MINIMAL))
                ? "Minimal (Film Grain) [Unsupported]" : "Minimal (Film Grain)");
        nrList.add((capabilityManager != null && !capabilityManager.supportsNoiseReductionMode(CameraController.NoiseReductionMode.FAST))
                ? "Balanced (Fast) [Unsupported]" : "Balanced (Fast)");
        nrList.add((capabilityManager != null && !capabilityManager.supportsNoiseReductionMode(CameraController.NoiseReductionMode.HIGH_QUALITY))
                ? "Cinema Denoise (HQ) [Unsupported]" : "Cinema Denoise (HQ)");
        String[] nrOptions = nrList.toArray(new String[0]);
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowNoiseReduction),
                dialogView.findViewById(R.id.tvNoiseReductionVal),
                dialogView.findViewById(R.id.scrollNoiseReduction),
                dialogView.findViewById(R.id.chipGroupNoiseReduction),
                nrOptions,
                null,
                findOptionIndex(nrOptions, currentNoiseReduction),
                (index, option) -> {
                    currentNoiseReduction = option;
                    prefs.edit().putString("pref_noise_reduction", currentNoiseReduction).apply();
                    CameraController.NoiseReductionMode mode;
                    if (option.contains("Minimal")) {
                        mode = CameraController.NoiseReductionMode.MINIMAL;
                    } else if (option.contains("Cinema") || option.contains("HQ")) {
                        mode = CameraController.NoiseReductionMode.HIGH_QUALITY;
                    } else {
                        mode = CameraController.NoiseReductionMode.FAST;
                    }
                    if (deepSettingsListener != null) deepSettingsListener.onNoiseReductionChanged(mode, currentNoiseReduction);
                }
        );

        // 5. Edge Sharpening & Anti-Moiré Row
        List<String> edgeList = new ArrayList<>();
        edgeList.add((capabilityManager != null && !capabilityManager.supportsEdgeMode(CameraController.EdgeMode.CINEMATIC_SOFT))
                ? "Cinematic Soft (Anti-Moiré) [Unsupported]" : "Cinematic Soft (Anti-Moiré)");
        edgeList.add((capabilityManager != null && !capabilityManager.supportsEdgeMode(CameraController.EdgeMode.NATURAL))
                ? "Natural (Fast) [Unsupported]" : "Natural (Fast)");
        edgeList.add((capabilityManager != null && !capabilityManager.supportsEdgeMode(CameraController.EdgeMode.SHARP))
                ? "Sharp (HQ) [Unsupported]" : "Sharp (HQ)");
        String[] edgeOptions = edgeList.toArray(new String[0]);
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowEdgeMode),
                dialogView.findViewById(R.id.tvEdgeModeVal),
                dialogView.findViewById(R.id.scrollEdgeMode),
                dialogView.findViewById(R.id.chipGroupEdgeMode),
                edgeOptions,
                null,
                findOptionIndex(edgeOptions, currentEdgeMode),
                (index, option) -> {
                    currentEdgeMode = option;
                    prefs.edit().putString("pref_edge_mode", currentEdgeMode).apply();
                    CameraController.EdgeMode mode = getEdgeMode();
                    if (deepSettingsListener != null) deepSettingsListener.onEdgeModeChanged(mode, currentEdgeMode);
                }
        );

        // 6. Anti-Banding (Anti-Flicker) Row
        List<String> abList = new ArrayList<>();
        abList.add((capabilityManager != null && !capabilityManager.supportsAntibandingMode(CameraController.AntibandingMode.AUTO))
                ? "Auto (Flicker Detect) [Unsupported]" : "Auto (Flicker Detect)");
        abList.add((capabilityManager != null && !capabilityManager.supportsAntibandingMode(CameraController.AntibandingMode.HZ_50))
                ? "50 Hz (India/UK/EU) [Unsupported]" : "50 Hz (India/UK/EU)");
        abList.add((capabilityManager != null && !capabilityManager.supportsAntibandingMode(CameraController.AntibandingMode.HZ_60))
                ? "60 Hz (US/Americas) [Unsupported]" : "60 Hz (US/Americas)");
        abList.add((capabilityManager != null && !capabilityManager.supportsAntibandingMode(CameraController.AntibandingMode.OFF))
                ? "OFF [Unsupported]" : "OFF");
        String[] abOptions = abList.toArray(new String[0]);
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowAntibanding),
                dialogView.findViewById(R.id.tvAntibandingVal),
                dialogView.findViewById(R.id.scrollAntibanding),
                dialogView.findViewById(R.id.chipGroupAntibanding),
                abOptions,
                null,
                findOptionIndex(abOptions, currentAntibanding),
                (index, option) -> {
                    currentAntibanding = option;
                    prefs.edit().putString("pref_antibanding", currentAntibanding).apply();
                    CameraController.AntibandingMode mode = getAntibandingMode();
                    if (deepSettingsListener != null) deepSettingsListener.onAntibandingModeChanged(mode, currentAntibanding);
                }
        );

        // 7. Frame Line Color Row
        String[] colorNames = new String[]{"Neon Green", "Laser Amber", "Cyan", "White"};
        int[] colorValues = new int[]{
                Color.parseColor("#00FF66"),
                Color.parseColor("#FF9800"),
                Color.parseColor("#00E5FF"),
                Color.parseColor("#FFFFFF")
        };
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowFrameLineColor),
                dialogView.findViewById(R.id.tvFrameLineColorVal),
                dialogView.findViewById(R.id.scrollFrameLineColor),
                dialogView.findViewById(R.id.chipGroupFrameLineColor),
                colorNames,
                colorValues,
                findOptionIndex(colorNames, currentFrameColorName),
                (index, option) -> {
                    currentFrameColorName = option;
                    currentFrameColor = colorValues[index];
                    prefs.edit()
                            .putString("pref_frame_color_name", currentFrameColorName)
                            .putInt("pref_frame_color_val", currentFrameColor)
                            .apply();
                    if (deepSettingsListener != null) {
                        deepSettingsListener.onFrameLineColorChanged(currentFrameColor, currentFrameColorName);
                    }
                }
        );

        // 6. Look-Around Shading Row
        String[] dimNames = new String[]{"0% Fully Clear", "25% Cinema Shade", "50% Dark Letterbox", "75% Deep Matte"};
        float[] dimValues = new float[]{0.0f, 0.25f, 0.50f, 0.75f};
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowLookAroundDim),
                dialogView.findViewById(R.id.tvLookAroundDimVal),
                dialogView.findViewById(R.id.scrollLookAroundDim),
                dialogView.findViewById(R.id.chipGroupLookAroundDim),
                dimNames,
                null,
                findOptionIndex(dimNames, currentDimName),
                (index, option) -> {
                    currentDimName = option;
                    currentDim = dimValues[index];
                    prefs.edit()
                            .putString("pref_dim_name", currentDimName)
                            .putFloat("pref_dim_val", currentDim)
                            .apply();
                    if (deepSettingsListener != null) {
                        deepSettingsListener.onLookAroundDimChanged(currentDim, currentDimName);
                    }
                }
        );

        // 7. Volume Key Action Row
        String[] volumeOptions = new String[]{"Shutter / Record", "Zoom 1x-5x", "Exposure EV", "Disabled"};
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowVolumeKey),
                dialogView.findViewById(R.id.tvVolumeKeyVal),
                dialogView.findViewById(R.id.scrollVolumeKey),
                dialogView.findViewById(R.id.chipGroupVolumeKey),
                volumeOptions,
                null,
                findOptionIndex(volumeOptions, currentVolumeAction),
                (index, option) -> {
                    currentVolumeAction = option;
                    prefs.edit().putString("pref_volume_action", currentVolumeAction).apply();
                    if (deepSettingsListener != null) deepSettingsListener.onVolumeKeyActionChanged(currentVolumeAction);
                }
        );

        // 8. Tactile Haptics Row
        String[] hapticsOptions = new String[]{"Crisp Ticks (ON)", "Subtle (Soft)", "Disabled (OFF)"};
        setupExpandableRow(
                settingsContainer,
                allTrays,
                dialogView.findViewById(R.id.rowHaptics),
                dialogView.findViewById(R.id.tvHapticsVal),
                dialogView.findViewById(R.id.scrollHaptics),
                dialogView.findViewById(R.id.chipGroupHaptics),
                hapticsOptions,
                null,
                findOptionIndex(hapticsOptions, currentHaptics),
                (index, option) -> {
                    currentHaptics = option;
                    prefs.edit().putString("pref_haptics", currentHaptics).apply();
                    HapticFeedbackManager.getInstance(context).setHapticModeByName(option);
                    HapticFeedbackManager.getInstance(context).performDialTick(dialogView);
                    if (deepSettingsListener != null) deepSettingsListener.onHapticsChanged(currentHaptics);
                }
        );

        dialog.show();
    }

    private void setupExpandableRow(
            ViewGroup rootContainer,
            List<HorizontalScrollView> allTrays,
            View rowHeader,
            TextView tvValue,
            HorizontalScrollView scrollTray,
            LinearLayout chipGroup,
            String[] options,
            int[] customColors,
            int initialSelectedIdx,
            OnChipSelectedCallback callback
    ) {
        if (rowHeader == null || tvValue == null || scrollTray == null || chipGroup == null || options == null) {
            return;
        }

        allTrays.add(scrollTray);

        final int[] selectedIndexHolder = new int[]{Math.max(0, initialSelectedIdx)};
        int activeIdx = selectedIndexHolder[0];

        // Ensure activeIdx is not an unsupported option if possible
        if (activeIdx < options.length && options[activeIdx].contains("[Unsupported]")) {
            for (int k = 0; k < options.length; k++) {
                if (!options[k].contains("[Unsupported]")) {
                    selectedIndexHolder[0] = k;
                    activeIdx = k;
                    break;
                }
            }
        }

        tvValue.setText(options[activeIdx]);
        if (customColors != null && activeIdx < customColors.length) {
            tvValue.setTextColor(customColors[activeIdx]);
        }

        chipGroup.removeAllViews();
        List<TextView> chipViews = new ArrayList<>();

        int dp8 = dpToPx(8);
        int dp14 = dpToPx(14);
        int dp6 = dpToPx(6);

        for (int i = 0; i < options.length; i++) {
            final int index = i;
            TextView chip = new TextView(context);
            chip.setText(options[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            chip.setPadding(dp14, dp6, dp14, dp6);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (i < options.length - 1) {
                lp.setMarginEnd(dp8);
            }
            chip.setLayoutParams(lp);

            boolean isUnsupported = options[i].contains("[Unsupported]");
            if (isUnsupported) {
                chip.setBackgroundResource(R.drawable.bg_option_chip_unselected);
                chip.setTextColor(Color.parseColor("#4DFFFFFF"));
                chip.setClickable(false);
                chip.setFocusable(false);
                chip.setAlpha(0.4f);
            } else {
                updateChipVisual(chip, index == activeIdx, customColors != null ? customColors[index] : -1);

                chip.setOnClickListener(v -> {
                    HapticFeedbackManager.getInstance(context).performDialTick(v);
                    selectedIndexHolder[0] = index;
                    tvValue.setText(options[index]);
                    if (customColors != null && index < customColors.length) {
                        tvValue.setTextColor(customColors[index]);
                    }

                    // Update all chips visual state
                    for (int j = 0; j < chipViews.size(); j++) {
                        if (!options[j].contains("[Unsupported]")) {
                            updateChipVisual(chipViews.get(j), j == index, customColors != null ? customColors[j] : -1);
                        }
                    }

                    callback.onSelected(index, options[index]);

                    // Auto-collapse after brief feedback
                    scrollTray.postDelayed(() -> {
                        if (scrollTray.getVisibility() == View.VISIBLE && rootContainer != null) {
                            TransitionManager.beginDelayedTransition(rootContainer);
                            scrollTray.setVisibility(View.GONE);
                        }
                    }, 350);
                });
            }

            chipViews.add(chip);
            chipGroup.addView(chip);
        }

        rowHeader.setOnClickListener(v -> {
            HapticFeedbackManager.getInstance(context).performDialTick(v);
            boolean isCurrentlyOpen = scrollTray.getVisibility() == View.VISIBLE;

            if (rootContainer != null) {
                TransitionManager.beginDelayedTransition(rootContainer);
            }

            if (isCurrentlyOpen) {
                scrollTray.setVisibility(View.GONE);
            } else {
                // Accordion: Collapse all other trays
                for (HorizontalScrollView otherTray : allTrays) {
                    if (otherTray != scrollTray && otherTray.getVisibility() == View.VISIBLE) {
                        otherTray.setVisibility(View.GONE);
                    }
                }
                scrollTray.setVisibility(View.VISIBLE);
            }
        });
    }

    private void updateChipVisual(TextView chip, boolean isSelected, int customColor) {
        if (isSelected) {
            chip.setBackgroundResource(R.drawable.bg_option_chip_selected);
            if (customColor != -1) {
                chip.setTextColor(customColor);
            } else {
                chip.setTextColor(Color.parseColor("#FF9800"));
            }
        } else {
            chip.setBackgroundResource(R.drawable.bg_option_chip_unselected);
            chip.setTextColor(Color.parseColor("#B3FFFFFF"));
        }
    }

    private int findOptionIndex(String[] options, String target) {
        if (options == null || target == null) return 0;
        for (int i = 0; i < options.length; i++) {
            if (!options[i].contains("[Unsupported]")) {
                if (options[i].equalsIgnoreCase(target) || target.contains(options[i]) || options[i].contains(target)) {
                    return i;
                }
            }
        }
        for (int i = 0; i < options.length; i++) {
            if (!options[i].contains("[Unsupported]")) {
                return i;
            }
        }
        return 0;
    }

    public String getCurrentCodec() { return currentCodec; }
    public String getCurrentBitrate() { return currentBitrate; }
    public String getCurrentColorDepth() { return currentColorDepth; }
    public String getCurrentNoiseReduction() { return currentNoiseReduction; }
    public String getCurrentEdgeMode() { return currentEdgeMode; }
    public String getCurrentAntibanding() { return currentAntibanding; }
    public int getCurrentFrameColor() { return currentFrameColor; }
    public String getCurrentFrameColorName() { return currentFrameColorName; }
    public float getCurrentDim() { return currentDim; }
    public String getCurrentDimName() { return currentDimName; }
    public String getCurrentVolumeAction() { return currentVolumeAction; }
    public String getCurrentHaptics() { return currentHaptics; }

    public CameraController.VideoCodec getVideoCodec() {
        if (currentCodec != null && (currentCodec.contains("HEVC") || currentCodec.contains("H.265"))) {
            return CameraController.VideoCodec.HEVC;
        }
        return CameraController.VideoCodec.H264;
    }

    public CameraController.VideoBitratePreset getVideoBitratePreset() {
        if (currentBitrate != null && currentBitrate.contains("25")) {
            return CameraController.VideoBitratePreset.STANDARD;
        } else if (currentBitrate != null && (currentBitrate.contains("100") || currentBitrate.contains("Cinema"))) {
            return CameraController.VideoBitratePreset.CINEMA_PRO;
        }
        return CameraController.VideoBitratePreset.HIGH;
    }

    public boolean isColorDepth10Bit() {
        return currentColorDepth != null && currentColorDepth.contains("10-bit");
    }

    public CameraController.NoiseReductionMode getNoiseReductionMode() {
        if (currentNoiseReduction != null && currentNoiseReduction.contains("Minimal")) {
            return CameraController.NoiseReductionMode.MINIMAL;
        } else if (currentNoiseReduction != null && (currentNoiseReduction.contains("Cinema") || currentNoiseReduction.contains("HQ"))) {
            return CameraController.NoiseReductionMode.HIGH_QUALITY;
        }
        return CameraController.NoiseReductionMode.FAST;
    }

    public CameraController.EdgeMode getEdgeMode() {
        if (currentEdgeMode != null && currentEdgeMode.contains("Soft")) {
            return CameraController.EdgeMode.CINEMATIC_SOFT;
        } else if (currentEdgeMode != null && currentEdgeMode.contains("Sharp")) {
            return CameraController.EdgeMode.SHARP;
        }
        return CameraController.EdgeMode.NATURAL;
    }

    public CameraController.AntibandingMode getAntibandingMode() {
        if (currentAntibanding != null && currentAntibanding.contains("50 Hz")) {
            return CameraController.AntibandingMode.HZ_50;
        } else if (currentAntibanding != null && currentAntibanding.contains("60 Hz")) {
            return CameraController.AntibandingMode.HZ_60;
        } else if (currentAntibanding != null && currentAntibanding.contains("OFF")) {
            return CameraController.AntibandingMode.OFF;
        }
        return CameraController.AntibandingMode.AUTO;
    }

    private int dpToPx(int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}

