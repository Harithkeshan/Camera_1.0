package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.transition.TransitionManager;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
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
        void onFrameLineColorChanged(int color, String name);
        void onLookAroundDimChanged(float dim, String name);
    }

    private interface OnChipSelectedCallback {
        void onSelected(int index, String option);
    }

    private final Context context;
    private final View dimOverlay;
    private final ImageButton btnSettings;
    private final OnDeepSettingsListener deepSettingsListener;

    private String currentCodec = "H.264 (AVC)";
    private String currentBitrate = "High (50 Mbps)";
    private String currentColorDepth = "10-bit HDR / Log (1.07B)";
    private String currentNoiseReduction = "Balanced (Fast)";
    private String currentFrameColorName = "Neon Green";
    private int currentFrameColor = Color.parseColor("#00FF66");
    private String currentDimName = "25% Cinema Shade";
    private float currentDim = 0.25f;
    private String currentVolumeAction = "Shutter / Record";
    private String currentHaptics = "Crisp Ticks (ON)";

    public UiPanelController(Context context, View dimOverlay, ImageButton btnSettings, OnDeepSettingsListener deepSettingsListener) {
        this.context = context;
        this.dimOverlay = dimOverlay;
        this.btnSettings = btnSettings;
        this.deepSettingsListener = deepSettingsListener;

        if (btnSettings != null) {
            btnSettings.setOnClickListener(v -> showDeepSettingsDialog());
        }
    }

    public void showDeepSettingsDialog() {
        BottomSheetDialog bottomSheetDialog = new BottomSheetDialog(context, R.style.TransparentBottomSheetDialog);
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_deep_settings, null);
        bottomSheetDialog.setContentView(dialogView);

        DisplayMetrics displayMetrics = context.getResources().getDisplayMetrics();
        int screenHeight = displayMetrics.heightPixels;

        View bottomSheetInternal = bottomSheetDialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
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
                                        bottomSheetDialog.dismiss();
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
        String[] codecOptions = new String[]{"H.264 (AVC)", "HEVC (H.265)"};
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
                    if (deepSettingsListener != null) deepSettingsListener.onCodecChanged(currentCodec);
                }
        );

        // 2. Video Bitrate Row
        String[] bitrateOptions = new String[]{"Standard (25 Mbps)", "High (50 Mbps)", "Cinema Pro (100 Mbps)"};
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
                    if (deepSettingsListener != null) deepSettingsListener.onBitrateChanged(currentBitrate);
                }
        );

        // 3. Color Bit Depth / Dynamic Range Row
        String[] depthOptions = new String[]{"8-bit Standard (16.7M)", "10-bit HDR / Log (1.07B)"};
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
                    boolean is10Bit = option.contains("10-bit");
                    if (deepSettingsListener != null) deepSettingsListener.onColorDepthChanged(currentColorDepth, is10Bit);
                }
        );

        // 4. Sensor Noise Reduction Row
        String[] nrOptions = new String[]{"Minimal (Film Grain)", "Balanced (Fast)", "Cinema Denoise (HQ)"};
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

        // 3. Frame Line Color Row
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
                    if (deepSettingsListener != null) {
                        deepSettingsListener.onFrameLineColorChanged(currentFrameColor, currentFrameColorName);
                    }
                }
        );

        // 4. Look-Around Shading Row
        String[] dimNames = new String[]{"0% Fully Clear", "25% Cinema Shade", "50% Dark Letterbox"};
        float[] dimValues = new float[]{0.0f, 0.25f, 0.50f};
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
                    if (deepSettingsListener != null) {
                        deepSettingsListener.onLookAroundDimChanged(currentDim, currentDimName);
                    }
                }
        );

        // 5. Volume Key Action Row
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
                }
        );

        // 6. Tactile Haptics Row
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
                }
        );

        bottomSheetDialog.show();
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

            updateChipVisual(chip, index == activeIdx, customColors != null ? customColors[index] : -1);

            chip.setOnClickListener(v -> {
                selectedIndexHolder[0] = index;
                tvValue.setText(options[index]);
                if (customColors != null && index < customColors.length) {
                    tvValue.setTextColor(customColors[index]);
                }

                // Update all chips visual state
                for (int j = 0; j < chipViews.size(); j++) {
                    updateChipVisual(chipViews.get(j), j == index, customColors != null ? customColors[j] : -1);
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

            chipViews.add(chip);
            chipGroup.addView(chip);
        }

        rowHeader.setOnClickListener(v -> {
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
            if (options[i].equalsIgnoreCase(target) || target.contains(options[i]) || options[i].contains(target)) {
                return i;
            }
        }
        return 0;
    }

    private int dpToPx(int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }
}
