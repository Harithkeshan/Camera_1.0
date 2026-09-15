package com.harithkeshan.procamera;

import android.content.Context;
import android.os.Build;
import android.os.CombinedVibration;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.HapticFeedbackConstants;
import android.view.View;

public class HapticFeedbackManager {

    public enum HapticMode {
        CRISP,   // Sharp mechanical clicks (ON)
        SUBTLE,  // Gentle soft ticks
        OFF      // Disabled
    }

    private static HapticFeedbackManager instance;
    private final Context context;
    private final Vibrator vibrator;
    private HapticMode currentMode = HapticMode.CRISP;

    public static synchronized HapticFeedbackManager getInstance(Context context) {
        if (instance == null) {
            instance = new HapticFeedbackManager(context.getApplicationContext());
        }
        return instance;
    }

    private HapticFeedbackManager(Context context) {
        this.context = context;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vibratorManager = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            this.vibrator = (vibratorManager != null) ? vibratorManager.getDefaultVibrator() : null;
        } else {
            this.vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        }
    }

    public void setHapticMode(HapticMode mode) {
        this.currentMode = mode;
    }

    public void setHapticModeByName(String name) {
        if (name == null) return;
        if (name.contains("Subtle") || name.contains("Soft")) {
            this.currentMode = HapticMode.SUBTLE;
        } else if (name.contains("Disabled") || name.contains("OFF")) {
            this.currentMode = HapticMode.OFF;
        } else {
            this.currentMode = HapticMode.CRISP;
        }
    }

    public HapticMode getHapticMode() {
        return this.currentMode;
    }

    /**
     * Mechanical Shutter / Record Impact
     */
    public void performShutterClick(View view) {
        if (currentMode == HapticMode.OFF) return;

        if (view != null) {
            view.performHapticFeedback(
                    HapticFeedbackConstants.CONFIRM,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            );
        }

        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                int effectId = (currentMode == HapticMode.CRISP)
                        ? VibrationEffect.EFFECT_HEAVY_CLICK
                        : VibrationEffect.EFFECT_CLICK;
                vibrator.vibrate(VibrationEffect.createPredefined(effectId));
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int amplitude = (currentMode == HapticMode.CRISP) ? 255 : 120;
                vibrator.vibrate(VibrationEffect.createOneShot(22, amplitude));
            } else {
                vibrator.vibrate(20);
            }
        }
    }

    /**
     * Rotary Dial Tick / Micro Wheel Step
     */
    public void performDialTick(View view) {
        if (currentMode == HapticMode.OFF) return;

        if (view != null) {
            view.performHapticFeedback(
                    HapticFeedbackConstants.CLOCK_TICK,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            );
        }

        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int duration = (currentMode == HapticMode.CRISP) ? 10 : 6;
                int amplitude = (currentMode == HapticMode.CRISP) ? 200 : 70;
                vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude));
            } else {
                vibrator.vibrate(8);
            }
        }
    }

    /**
     * Lens Switch (0.6x, 1x, 2x, 3x) / Camera Flip
     */
    public void performLensSwitch(View view) {
        if (currentMode == HapticMode.OFF) return;

        if (view != null) {
            view.performHapticFeedback(
                    HapticFeedbackConstants.KEYBOARD_TAP,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            );
        }

        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(
                        currentMode == HapticMode.CRISP ? VibrationEffect.EFFECT_CLICK : VibrationEffect.EFFECT_TICK
                ));
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int amplitude = (currentMode == HapticMode.CRISP) ? 200 : 100;
                vibrator.vibrate(VibrationEffect.createOneShot(14, amplitude));
            } else {
                vibrator.vibrate(12);
            }
        }
    }

    /**
     * Mode Carousel Switch (Photo -> Video -> Pro...)
     */
    public void performModeChange(View view) {
        performDialTick(view);
    }
}
