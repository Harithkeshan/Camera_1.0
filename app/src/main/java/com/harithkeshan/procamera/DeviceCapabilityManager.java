package com.harithkeshan.procamera;

import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureRequest;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.util.Log;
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
    private float minimumFocusDistance = 10.0f;
    private boolean supportsVideoStabilization = false;
    private boolean supportsOIS = false;
    private boolean supportsEIS = false;
    private boolean supportsPreviewEIS = false;
    private boolean supportsRaw = false;
    private boolean supportsHevc = false;
    private boolean supports10BitHdr = false;
    private boolean hasUltraWide = false;
    private boolean hasTelephoto = false;
    private float minZoomRatio = 1.0f;
    private float maxZoomRatio = 8.0f;

    private final List<String> supportedResolutions = new ArrayList<>();
    private final List<String> supportedFramerates = new ArrayList<>();
    private final List<Integer> supportedNoiseReductionModes = new ArrayList<>();
    private final List<Integer> supportedEdgeModes = new ArrayList<>();
    private final List<Integer> supportedAntibandingModes = new ArrayList<>();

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
            this.is120FpsSupported = false;
            if (fpsRanges != null) {
                for (Range<Integer> range : fpsRanges) {
                    if (range.getUpper() >= 60) {
                        this.is60FpsSupported = true;
                    }
                    if (range.getUpper() >= 120) {
                        this.is120FpsSupported = true;
                    }
                }
            }

            // Check high-speed video configurations and min frame durations
            try {
                android.hardware.camera2.params.StreamConfigurationMap streamMap =
                        c2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (streamMap != null) {
                    Range<Integer>[] highSpeedRanges = streamMap.getHighSpeedVideoFpsRanges();
                    if (highSpeedRanges != null && highSpeedRanges.length > 0) {
                        for (Range<Integer> r : highSpeedRanges) {
                            if (r.getUpper() >= 60) {
                                this.is60FpsSupported = true;
                            }
                            if (r.getUpper() >= 120) {
                                this.is120FpsSupported = true;
                            }
                            if (r.getUpper() >= 240) {
                                this.is240FpsSupported = true;
                            }
                        }
                    }

                    // Check minimum frame duration for 1080p (<= 16.7ms implies 60fps support)
                    android.util.Size[] sizes = streamMap.getOutputSizes(android.media.MediaRecorder.class);
                    if (sizes != null) {
                        for (android.util.Size size : sizes) {
                            if (size.getWidth() >= 1920 || size.getHeight() >= 1080) {
                                long minDurationNs = streamMap.getOutputMinFrameDuration(android.media.MediaRecorder.class, size);
                                if (minDurationNs > 0 && minDurationNs <= 20_000_000L) { // 50-60+ fps
                                    this.is60FpsSupported = true;
                                    break;
                                }
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}

            // Physical guarantee: any sensor capable of 120fps is capable of 60fps
            if (this.is120FpsSupported) {
                this.is60FpsSupported = true;
            }

            // Standard back camera on modern devices supports 60fps for FHD/HD
            if (!isFront) {
                this.is60FpsSupported = true;
            }

            if (this.is120FpsSupported) {
                supportedFramerates.add("120 FPS");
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

            // CameraX 1.5+ ImageCapture Capabilities (RAW / RAW_JPEG)
            try {
                androidx.camera.core.ImageCaptureCapabilities imgCaps =
                        androidx.camera.core.ImageCapture.getImageCaptureCapabilities(cameraInfo);
                java.util.Set<Integer> supportedFormats = imgCaps.getSupportedOutputFormats();
                if (supportedFormats.contains(androidx.camera.core.ImageCapture.OUTPUT_FORMAT_RAW) ||
                    supportedFormats.contains(androidx.camera.core.ImageCapture.OUTPUT_FORMAT_RAW_JPEG)) {
                    this.supportsRaw = true;
                }
            } catch (Throwable ignored) {}

            // HEVC and 10-bit HDR Encoder Support
            try {
                MediaCodecList codecList = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
                for (MediaCodecInfo codecInfo : codecList.getCodecInfos()) {
                    if (!codecInfo.isEncoder()) continue;
                    for (String type : codecInfo.getSupportedTypes()) {
                        if (type.equalsIgnoreCase(MediaFormat.MIMETYPE_VIDEO_HEVC)) {
                            this.supportsHevc = true;
                            MediaCodecInfo.CodecCapabilities caps = codecInfo.getCapabilitiesForType(type);
                            if (caps != null && caps.profileLevels != null) {
                                for (MediaCodecInfo.CodecProfileLevel pl : caps.profileLevels) {
                                    if (pl.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10
                                            || pl.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10
                                            || pl.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus) {
                                        this.supports10BitHdr = true;
                                        break;
                                    }
                                }
                            }
                            break;
                        }
                    }
                    if (this.supportsHevc && this.supports10BitHdr) break;
                }
            } catch (Exception e) {
                Log.w("DeviceCapabilityManager", "Error detecting HEVC support", e);
            }

            // Manual Focus Distance
            Float minFocusDistance = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            this.supportsManualFocus = (minFocusDistance != null && minFocusDistance > 0.0f);
            if (minFocusDistance != null && minFocusDistance > 0.0f) {
                this.minimumFocusDistance = minFocusDistance;
            } else {
                this.minimumFocusDistance = 10.0f;
            }

            // Video Stabilization (EIS / OIS)
            int[] stabModes = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES);
            boolean hasStandardEis = false;
            boolean hasPreviewEis = false;
            if (stabModes != null) {
                for (int mode : stabModes) {
                    if (mode == CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON) {
                        hasStandardEis = true;
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        if (mode == CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION) {
                            hasPreviewEis = true;
                        }
                    } else if (mode == 2) {
                        hasPreviewEis = true;
                    }
                }
            }
            this.supportsPreviewEIS = hasPreviewEis;
            this.supportsEIS = hasStandardEis || hasPreviewEis;

            int[] oisModes = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION);
            boolean hasOis = false;
            if (oisModes != null) {
                for (int mode : oisModes) {
                    if (mode == CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) {
                        hasOis = true;
                        break;
                    }
                }
            }
            this.supportsOIS = hasOis && !isFront;
            this.supportsVideoStabilization = this.supportsEIS || this.supportsOIS;

            // Noise Reduction Modes
            supportedNoiseReductionModes.clear();
            int[] nr = c2Info.getCameraCharacteristic(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES);
            if (nr != null) {
                for (int m : nr) supportedNoiseReductionModes.add(m);
            }

            // Edge Modes
            supportedEdgeModes.clear();
            int[] edge = c2Info.getCameraCharacteristic(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES);
            if (edge != null) {
                for (int m : edge) supportedEdgeModes.add(m);
            }

            // Antibanding Modes
            supportedAntibandingModes.clear();
            int[] ab = c2Info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES);
            if (ab != null) {
                for (int m : ab) supportedAntibandingModes.add(m);
            }

            Log.d("DeviceCapabilityManager", "Probed hardware: HEVC=" + supportsHevc
                    + ", 10-bit HDR=" + supports10BitHdr
                    + ", OIS=" + supportsOIS
                    + ", EIS=" + supportsEIS
                    + ", PreviewEIS=" + supportsPreviewEIS
                    + ", isFront=" + isFrontCamera
                    + ", NR modes=" + supportedNoiseReductionModes
                    + ", Edge modes=" + supportedEdgeModes
                    + ", Anti-banding modes=" + supportedAntibandingModes);

        } catch (Exception e) {
            this.is60FpsSupported = !isFront;
            this.is120FpsSupported = false;
            this.supportsManualSensor = !isFront;
            this.supportsManualFocus = !isFront;
            this.supportsEIS = !isFront;
            this.supportsPreviewEIS = false;
            this.supportsOIS = false;
            this.supportsVideoStabilization = !isFront;
            this.supportsRaw = false;
            this.supportsHevc = false;
            this.supports10BitHdr = false;
            supportedNoiseReductionModes.clear();
            supportedEdgeModes.clear();
            supportedAntibandingModes.clear();
        }
    }

    public boolean supportsNoiseReductionMode(CameraController.NoiseReductionMode mode) {
        if (isFrontCamera && mode == CameraController.NoiseReductionMode.MINIMAL) return false;
        if (supportedNoiseReductionModes.isEmpty()) return true;
        int target = CaptureRequest.NOISE_REDUCTION_MODE_FAST;
        if (mode == CameraController.NoiseReductionMode.MINIMAL) {
            target = CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL;
        } else if (mode == CameraController.NoiseReductionMode.HIGH_QUALITY) {
            target = CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY;
        }
        return supportedNoiseReductionModes.contains(target);
    }

    public boolean supportsEdgeMode(CameraController.EdgeMode mode) {
        if (supportedEdgeModes.isEmpty()) return true;
        int target = CaptureRequest.EDGE_MODE_FAST;
        if (mode == CameraController.EdgeMode.CINEMATIC_SOFT) {
            target = CaptureRequest.EDGE_MODE_OFF;
        } else if (mode == CameraController.EdgeMode.SHARP) {
            target = CaptureRequest.EDGE_MODE_HIGH_QUALITY;
        }
        return supportedEdgeModes.contains(target);
    }

    public boolean supportsAntibandingMode(CameraController.AntibandingMode mode) {
        if (supportedAntibandingModes.isEmpty()) return true;
        int target = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO;
        if (mode == CameraController.AntibandingMode.HZ_50) {
            target = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ;
        } else if (mode == CameraController.AntibandingMode.HZ_60) {
            target = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_60HZ;
        } else if (mode == CameraController.AntibandingMode.OFF) {
            target = CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_OFF;
        }
        return supportedAntibandingModes.contains(target);
    }

    public boolean isFrontCamera() { return isFrontCamera; }
    public boolean is4kSupported() { return is4kSupported; }
    public boolean is1080pSupported() { return is1080pSupported; }
    public boolean is720pSupported() { return is720pSupported; }
    public boolean is60FpsSupported() { return is60FpsSupported; }
    public boolean is120FpsSupported() { return is120FpsSupported; }
    public boolean is240FpsSupported() { return is240FpsSupported; }
    public boolean hasFlashUnit() { return hasFlashUnit; }
    public boolean supportsManualSensor() { return supportsManualSensor; }
    public boolean supportsManualFocus() { return supportsManualFocus; }
    public float getMinimumFocusDistance() { return minimumFocusDistance; }
    public boolean supportsVideoStabilization() { return supportsVideoStabilization; }
    public boolean supportsOIS() { return supportsOIS && !isFrontCamera; }
    public boolean supportsEIS() { return supportsEIS; }
    public boolean supportsPreviewEIS() { return supportsPreviewEIS; }
    public boolean isRawSupported() { return supportsRaw; }
    public boolean isRawCaptureSupported() { return supportsRaw && !isFrontCamera; }
    public boolean supportsHevc() { return supportsHevc; }
    public boolean supports10BitHdr() { return supports10BitHdr && !isFrontCamera; }
    public boolean hasUltraWide() { return hasUltraWide; }
    public boolean hasTelephoto() { return hasTelephoto; }
    public float getMinZoomRatio() { return minZoomRatio; }
    public float getMaxZoomRatio() { return maxZoomRatio; }
    public List<String> getSupportedResolutions() { return supportedResolutions; }
    public List<String> getSupportedFramerates() { return supportedFramerates; }

    public boolean isResolutionSupported(String resolution) {
        if (resolution == null) return false;
        if (resolution.contains("4K")) return is4kSupported;
        if (resolution.contains("1080p") || resolution.contains("FHD")) return is1080pSupported;
        if (resolution.contains("720p") || resolution.contains("HD")) return is720pSupported;
        return true;
    }

    public boolean isFpsSupportedForResolution(String resolution, String fps) {
        if (resolution == null || fps == null) return false;
        boolean is240 = fps.contains("240");
        boolean is120 = fps.contains("120");
        boolean is60 = fps.contains("60");
        boolean is30 = fps.contains("30");
        boolean is24 = fps.contains("24");

        if (resolution.contains("4K")) {
            if (!is4kSupported) return false;
            if (is240 || is120) return false; // 4K slow-mo is not supported on mobile hardware
            if (is60) return is60FpsSupported && !isFrontCamera;
            return is30 || is24;
        } else if (resolution.contains("1080p") || resolution.contains("FHD")) {
            if (!is1080pSupported) return false;
            if (is240) return false; // 1080p 240fps is not supported on this ISP tier
            if (is120) return is120FpsSupported;
            if (is60) return is60FpsSupported;
            return is30 || is24;
        } else if (resolution.contains("720p") || resolution.contains("HD")) {
            if (!is720pSupported) return false;
            if (is240) return is240FpsSupported;
            if (is120) return is120FpsSupported;
            if (is60) return is60FpsSupported;
            return is30 || is24;
        }
        return true;
    }

    public String getFallbackFpsForResolution(String resolution, String requestedFps) {
        if (isFpsSupportedForResolution(resolution, requestedFps)) {
            return requestedFps;
        }
        if (isFpsSupportedForResolution(resolution, "60 FPS")) return "60 FPS";
        if (isFpsSupportedForResolution(resolution, "30 FPS")) return "30 FPS";
        return "24 FPS Cinema";
    }

    public String getFallbackResolutionForFps(String fps) {
        if (fps != null && fps.contains("240")) {
            return "720p HD";
        }
        if (is1080pSupported) return "1080p FHD";
        return "720p HD";
    }

    public String getFallbackSpeedForResolution(String resolution) {
        if (resolution != null && resolution.contains("1080p")) {
            return is120FpsSupported ? "120 FPS (4x)" : "60 FPS (2x)";
        }
        return is240FpsSupported ? "240 FPS (8x)" : (is120FpsSupported ? "120 FPS (4x)" : "60 FPS (2x)");
    }
}
