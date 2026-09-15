package com.harithkeshan.procamera;

import android.hardware.camera2.CameraCharacteristics;
import android.util.Range;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.camera2.interop.Camera2CameraInfo;
import androidx.camera.camera2.interop.ExperimentalCamera2Interop;
import androidx.camera.core.CameraInfo;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;

import java.util.ArrayList;
import java.util.List;

public class DeviceCapabilityManager {

    private boolean isFrontCamera = false;
    private boolean is4kSupported = false;
    private boolean is1080pSupported = true;
    private boolean is720pSupported = true;
    private boolean is60FpsSupported = false;
    private boolean is120FpsSupported = false;
    private boolean is240FpsSupported = false;
    private boolean hasFlashUnit = false;
    private boolean supportsManualSensor = false;
    private boolean supportsManualFocus = false;
    private boolean supportsVideoStabilization = false;
    private boolean supportsRaw = false;
    private boolean hasUltraWide = false;
    private boolean hasTelephoto = false;
    private float minZoomRatio = 1.0f;
    private float maxZoomRatio = 8.0f;

    private final List<String> supportedResolutions = new ArrayList<>();
    private final List<String> supportedFramerates = new ArrayList<>();

    @OptIn(markerClass = ExperimentalCamera2Interop.class)
    public void updateCapabilities(@NonNull CameraInfo cameraInfo, boolean isFront, boolean hasPhysicalUltraWide, boolean hasPhysicalTelephoto) {
        this.isFrontCamera = isFront;
        this.hasUltraWide = hasPhysicalUltraWide;
        this.hasTelephoto = hasPhysicalTelephoto;

        // 1. Flash unit
        this.hasFlashUnit = !isFront && cameraInfo.hasFlashUnit();

        // 2. Zoom bounds
        if (cameraInfo.getZoomState().getValue() != null) {
            this.minZoomRatio = cameraInfo.getZoomState().getValue().getMinZoomRatio();
            this.maxZoomRatio = cameraInfo.getZoomState().getValue().getMaxZoomRatio();
        } else {
            this.minZoomRatio = hasPhysicalUltraWide ? 0.5f : 1.0f;
            this.maxZoomRatio = 8.0f;
        }

        if (this.minZoomRatio <= 0.75f) {
            this.hasUltraWide = true;
        }

        // 3. Supported Video Qualities via CameraX QualitySelector
        supportedResolutions.clear();
        try {
            List<Quality> supportedQualities = QualitySelector.getSupportedQualities(cameraInfo);
            this.is4kSupported = supportedQualities.contains(Quality.UHD);
            this.is1080pSupported = supportedQualities.contains(Quality.FHD);
            this.is720pSupported = supportedQualities.contains(Quality.HD);
        } catch (Exception e) {
            this.is4kSupported = !isFront;
            this.is1080pSupported = true;
            this.is720pSupported = true;
        }

        if (is4kSupported) supportedResolutions.add("4K UHD");
        if (is1080pSupported) supportedResolutions.add("1080p FHD");
        if (is720pSupported) supportedResolutions.add("720p HD");
        if (supportedResolutions.isEmpty()) supportedResolutions.add("1080p FHD");

        // 4. Camera2 Characteristics
        supportedFramerates.clear();
        supportedFramerates.add("24 FPS");
        supportedFramerates.add("30 FPS");

        try {
            Camera2CameraInfo c2Info = Camera2CameraInfo.from(cameraInfo);
            
            // FPS ranges
            Range<Integer>[] fpsRanges = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
            this.is60FpsSupported = false;
            if (fpsRanges != null) {
                for (Range<Integer> range : fpsRanges) {
                    if (range.getUpper() >= 60) {
                        this.is60FpsSupported = true;
                        break;
                    }
                }
            }
            if (this.is60FpsSupported) {
                supportedFramerates.add("60 FPS");
            }

            // Manual Sensor Capability (ISO / Shutter exposure) & RAW
            int[] capabilities = c2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
            this.supportsManualSensor = false;
            this.supportsRaw = false;
            if (capabilities != null) {
                for (int cap : capabilities) {
                    if (cap == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) {
                        this.supportsManualSensor = true;
                    }
                    if (cap == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) {
                        this.supportsRaw = true;
                    }
                }
            }

            // Manual Focus Distance
            Float minFocusDistance = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            this.supportsManualFocus = (minFocusDistance != null && minFocusDistance > 0.0f);

            // Video Stabilization (EIS / OIS)
            int[] stabModes = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
            int[] oisModes = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION);
            this.supportsVideoStabilization = (stabModes != null && stabModes.length > 1) || (oisModes != null && oisModes.length > 1);

        } catch (Exception e) {
            this.is60FpsSupported = !isFront;
            this.supportsManualSensor = !isFront;
            this.supportsManualFocus = !isFront;
            this.supportsVideoStabilization = !isFront;
            this.supportsRaw = false;
        }
    }

    public boolean isFrontCamera() { return isFrontCamera; }
    public boolean is4kSupported() { return is4kSupported; }
    public boolean is1080pSupported() { return is1080pSupported; }
    public boolean is720pSupported() { return is720pSupported; }
    public boolean is60FpsSupported() { return is60FpsSupported; }
    public boolean hasFlashUnit() { return hasFlashUnit; }
    public boolean supportsManualSensor() { return supportsManualSensor; }
    public boolean supportsManualFocus() { return supportsManualFocus; }
    public boolean supportsVideoStabilization() { return supportsVideoStabilization; }
    public boolean isRawSupported() { return supportsRaw; }
    public boolean hasUltraWide() { return hasUltraWide; }
    public boolean hasTelephoto() { return hasTelephoto; }
    public float getMinZoomRatio() { return minZoomRatio; }
    public float getMaxZoomRatio() { return maxZoomRatio; }
    public List<String> getSupportedResolutions() { return supportedResolutions; }
    public List<String> getSupportedFramerates() { return supportedFramerates; }
}
