package com.harithkeshan.procamera;

import android.content.Context;
import android.hardware.SensorManager;
import android.view.OrientationEventListener;
import android.view.Surface;

/**
 * Sensor-driven device orientation manager with hysteresis filtering.
 * Accurately detects 0° Portrait, 90° Landscape Right, 180° Reverse Portrait,
 * and 270° Landscape Left without triggering Activity recreations.
 */
public class DeviceOrientationManager {

    public interface OnOrientationChangeListener {
        /**
         * Called when the device transitions into a new orientation quadrant.
         *
         * @param surfaceRotation CameraX / Surface constant (Surface.ROTATION_0, 90, 180, 270)
         * @param uiRotationDegrees Visual rotation angle for HUD UI elements (0f, 270f, 180f, 90f)
         */
        void onOrientationChanged(int surfaceRotation, float uiRotationDegrees);
    }

    private final OrientationEventListener orientationListener;
    private OnOrientationChangeListener listener;

    private int currentQuadrant = 0; // 0, 90, 180, 270
    private int currentSurfaceRotation = Surface.ROTATION_0;
    private float currentUiRotationDegrees = 0f;

    // Hysteresis threshold to prevent jitter near 45°, 135°, 225°, 315°
    private static final int THRESHOLD = 15;

    public DeviceOrientationManager(Context context) {
        orientationListener = new OrientationEventListener(context, SensorManager.SENSOR_DELAY_UI) {
            @Override
            public void onOrientationChanged(int orientation) {
                if (orientation == ORIENTATION_UNKNOWN) {
                    return;
                }

                // Check if device is still within the current quadrant's expanded hysteresis window
                boolean staysInCurrent = false;
                switch (currentQuadrant) {
                    case 0:
                        staysInCurrent = (orientation >= (360 - 45 - THRESHOLD) || orientation <= (45 + THRESHOLD));
                        break;
                    case 90:
                        staysInCurrent = (orientation >= (90 - 45 - THRESHOLD) && orientation <= (90 + 45 + THRESHOLD));
                        break;
                    case 180:
                        staysInCurrent = (orientation >= (180 - 45 - THRESHOLD) && orientation <= (180 + 45 + THRESHOLD));
                        break;
                    case 270:
                        staysInCurrent = (orientation >= (270 - 45 - THRESHOLD) && orientation <= (270 + 45 + THRESHOLD));
                        break;
                }

                int newQuadrant = currentQuadrant;
                if (!staysInCurrent) {
                    // Determine new quadrant based on standard 45° boundaries
                    if (orientation >= 315 || orientation < 45) {
                        newQuadrant = 0;
                    } else if (orientation >= 45 && orientation < 135) {
                        newQuadrant = 90;
                    } else if (orientation >= 135 && orientation < 225) {
                        newQuadrant = 180;
                    } else {
                        newQuadrant = 270;
                    }
                }

                int newSurfaceRotation;
                float newUiRotation;

                switch (newQuadrant) {
                    case 90:
                        // Left-Hand Landscape Hold:
                        // Phone rotated 90° clockwise (Top of phone points to the RIGHT, left edge points UP).
                        // Text/icons rotate -90° (counter-clockwise) so their top points towards the sky (left edge).
                        newSurfaceRotation = Surface.ROTATION_270;
                        newUiRotation = -90f;
                        break;

                    case 180:
                        // Reverse Portrait:
                        // Phone upside down.
                        newSurfaceRotation = Surface.ROTATION_180;
                        newUiRotation = 180f;
                        break;

                    case 270:
                        // Right-Hand Landscape Hold:
                        // Phone rotated 90° counter-clockwise (Top of phone points to the LEFT, shutter on right thumb, right edge points UP).
                        // Text/icons rotate +90° (clockwise) so their top points towards the sky (right edge).
                        newSurfaceRotation = Surface.ROTATION_90;
                        newUiRotation = 90f;
                        break;

                    case 0:
                    default:
                        // Natural Portrait
                        newSurfaceRotation = Surface.ROTATION_0;
                        newUiRotation = 0f;
                        break;
                }

                if (newQuadrant != currentQuadrant || newSurfaceRotation != currentSurfaceRotation) {
                    currentQuadrant = newQuadrant;
                    currentSurfaceRotation = newSurfaceRotation;
                    currentUiRotationDegrees = newUiRotation;
                    if (listener != null) {
                        listener.onOrientationChanged(currentSurfaceRotation, currentUiRotationDegrees);
                    }
                }
            }
        };
    }

    public void setListener(OnOrientationChangeListener listener) {
        this.listener = listener;
        if (listener != null) {
            listener.onOrientationChanged(currentSurfaceRotation, currentUiRotationDegrees);
        }
    }

    public void enable() {
        if (orientationListener.canDetectOrientation()) {
            orientationListener.enable();
        }
    }

    public void disable() {
        orientationListener.disable();
    }

    public int getCurrentSurfaceRotation() {
        return currentSurfaceRotation;
    }

    public float getCurrentUiRotationDegrees() {
        return currentUiRotationDegrees;
    }
}
