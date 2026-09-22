package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class QMenuController {

    public enum Mode {
        PHOTO("PHOTO"),
        VIDEO("VIDEO"),
        PRO("PRO"),
        CINEMA("CINEMA"),
        SLO_MO("SLO-MO"),
        TIMELAPSE("TIMELAPSE");

        public final String label;
        Mode(String label) { this.label = label; }
    }

    public static class TileConfig {
        public final String id;
        public final String label;
        public int iconRes;
        public String currentValue;
        public final List<String> options;

        public TileConfig(String id, String label, int iconRes, String currentValue, List<String> options) {
            this.id = id;
            this.label = label;
            this.iconRes = iconRes;
            this.currentValue = currentValue;
            this.options = options;
        }
    }

    public interface OnSettingChangeListener {
        void onSettingChanged(Mode mode, String settingId, String newValue);
    }

    private final Context context;
    private final View qmenuRootView;
    private final TextView tvQMenuTitle;
    private final TextView tvQMenuModeSub;
    private final ViewPager2 viewPager;
    private final View dotPage1;
    private final View dotPage2;
    private final View dotPage3;
    private final OnSettingChangeListener listener;

    private Mode currentMode = Mode.VIDEO;
    private float currentUiRotation = 0f;
    private final Map<Mode, List<TileConfig>> modeConfigurations = new HashMap<>();

    public QMenuController(Context context, View qmenuRootView, OnSettingChangeListener listener) {
        this.context = context;
        this.qmenuRootView = qmenuRootView;
        this.listener = listener;

        this.tvQMenuTitle = qmenuRootView.findViewById(R.id.tvQMenuTitle);
        this.tvQMenuModeSub = qmenuRootView.findViewById(R.id.tvQMenuModeSub);
        this.viewPager = qmenuRootView.findViewById(R.id.viewPagerQMenu);
        this.dotPage1 = qmenuRootView.findViewById(R.id.dotPage1);
        this.dotPage2 = qmenuRootView.findViewById(R.id.dotPage2);
        this.dotPage3 = qmenuRootView.findViewById(R.id.dotPage3);

        initModeConfigs();
        setupViewPager();
    }

    private void initModeConfigs() {
        // 1. PHOTO MODE
        List<TileConfig> photoTiles = new ArrayList<>();
        // Page 1
        photoTiles.add(new TileConfig("format", "Format", R.drawable.ic_shutter_photo, "JPEG", List.of("JPEG", "RAW (DNG)", "RAW + JPEG")));
        photoTiles.add(new TileConfig("ratio", "Aspect Ratio", R.drawable.ic_frame_guide, "4:3 (Full)", List.of("4:3 (Full)", "16:9", "1:1 Square", "3:2")));
        photoTiles.add(new TileConfig("timer", "Self Timer", R.drawable.ic_timer_stopwatch, "OFF", List.of("OFF", "3s", "5s", "10s")));
        photoTiles.add(new TileConfig("flash", "Flash", R.drawable.ic_flash_auto, "Auto", List.of("Auto", "Flash ON", "Flash OFF", "Always ON")));
        photoTiles.add(new TileConfig("lut", "Film Look", R.drawable.ic_film_lut, "Natural", List.of("Natural", "Kodak 2383", "Teal & Orange", "Fuji Eterna", "Mono Noir")));
        photoTiles.add(new TileConfig("hdr", "HDR", R.drawable.ic_hdr, "Auto HDR", List.of("Auto HDR", "HDR ON", "HDR OFF")));
        // Page 2
        photoTiles.add(new TileConfig("grid", "Grid Lines", R.drawable.ic_grid_guidelines, "Rule of 3rds", List.of("Rule of 3rds", "Phi Grid", "Fibonacci", "Golden Triangle", "Diagonal Phi", "OFF")));
        photoTiles.add(new TileConfig("level", "Horizon Level", R.drawable.ic_horizon_gyro, "Level ON", List.of("Level ON", "OFF")));
        photoTiles.add(new TileConfig("center_mark", "Center Mark", R.drawable.ic_center_mark, "OFF", List.of("Center ON", "OFF")));
        photoTiles.add(new TileConfig("face_af", "Tracking AF", R.drawable.ic_face_eye_af, "OFF", List.of("OFF", "Face Track ON", "Center Point")));
        photoTiles.add(new TileConfig("scope", "Scopes", R.drawable.ic_histogram, "RGB Histo", List.of("RGB Histo", "Waveform", "Luma Only", "OFF")));
        modeConfigurations.put(Mode.PHOTO, photoTiles);

        // 2. VIDEO MODE
        List<TileConfig> videoTiles = new ArrayList<>();
        // Page 1
        videoTiles.add(new TileConfig("res", "Resolution", R.drawable.ic_resolution_4k, "4K UHD", List.of("4K UHD", "1080p FHD", "720p HD")));
        videoTiles.add(new TileConfig("fps", "Frame Rate", R.drawable.ic_fps_gauge, "60 FPS", List.of("60 FPS", "30 FPS", "24 FPS Cinema")));
        videoTiles.add(new TileConfig("guide", "Frame Box", R.drawable.ic_frame_guide, "16:9 Cinema", List.of("16:9 Cinema", "2.39:1 Anamorphic", "4:3 Full", "1:1 Square")));
        videoTiles.add(new TileConfig("ois", "Stabilize", R.drawable.ic_stabilization_ois, "OIS Active", List.of("OIS Active", "Standard EIS", "OFF")));
        videoTiles.add(new TileConfig("lut", "Film Look", R.drawable.ic_film_lut, "Natural", List.of("Natural", "Kodak 2383", "Teal & Orange", "Fuji Eterna", "Cine-Log", "Mono Noir")));
        videoTiles.add(new TileConfig("torch", "Torch", R.drawable.ic_torch, "OFF", List.of("OFF", "Torch ON")));
        // Page 2
        videoTiles.add(new TileConfig("audio", "Audio Mic", R.drawable.ic_audio_mic, "Stereo Int", List.of("Stereo Internal", "External / BT", "Mute")));
        videoTiles.add(new TileConfig("grid", "Grid Lines", R.drawable.ic_grid_guidelines, "Rule of 3rds", List.of("Rule of 3rds", "Phi Grid", "Fibonacci", "Golden Triangle", "Diagonal Phi", "OFF")));
        videoTiles.add(new TileConfig("level", "Horizon Level", R.drawable.ic_horizon_gyro, "Level ON", List.of("Level ON", "OFF")));
        videoTiles.add(new TileConfig("center_mark", "Center Mark", R.drawable.ic_center_mark, "OFF", List.of("Center ON", "OFF")));
        videoTiles.add(new TileConfig("face_af", "Tracking AF", R.drawable.ic_face_eye_af, "OFF", List.of("OFF", "Face Track ON", "Center Point")));
        videoTiles.add(new TileConfig("vu_meter", "Audio VU", R.drawable.ic_vu_meter, "VU ON", List.of("VU ON", "OFF")));
        // Page 3 (Overflow from 12 tiles)
        videoTiles.add(new TileConfig("scope", "Scopes", R.drawable.ic_histogram, "RGB Histo", List.of("RGB Histo", "Waveform", "Luma Only", "OFF")));
        modeConfigurations.put(Mode.VIDEO, videoTiles);

        // 3. PRO MODE
        List<TileConfig> proTiles = new ArrayList<>();
        // Page 1
        proTiles.add(new TileConfig("res_fps", "Res & FPS", R.drawable.ic_resolution_4k, "4K 60fps", List.of(
                "4K 60fps", "4K 30fps", "4K 24fps",
                "1080p 120fps", "1080p 60fps", "1080p 30fps", "1080p 24fps",
                "720p 120fps", "720p 60fps", "720p 30fps"
        )));
        proTiles.add(new TileConfig("peaking", "Focus Peaking", R.drawable.ic_focus_peaking, "OFF", List.of("OFF", "Peaking Green", "Peaking Red", "Peaking Cyan")));
        proTiles.add(new TileConfig("zebra", "Zebra Stripe", R.drawable.ic_zebra_stripes, "OFF", List.of("OFF", "70% Skin", "100% Highlight")));
        proTiles.add(new TileConfig("guide", "Frame Box", R.drawable.ic_frame_guide, "16:9 Cinema", List.of("16:9 Cinema", "2.39:1 Cinema", "4:3 Full", "1:1 Square")));
        proTiles.add(new TileConfig("lut", "Color Profile", R.drawable.ic_film_lut, "Natural", List.of("Natural", "Kodak 2383", "Teal & Orange", "Cine-Log", "Mono Noir")));
        proTiles.add(new TileConfig("audio", "Audio Input", R.drawable.ic_audio_mic, "Stereo Int", List.of("Stereo Internal", "External / BT", "Mute")));
        // Page 2
        proTiles.add(new TileConfig("grid", "Grid Lines", R.drawable.ic_grid_guidelines, "Rule of 3rds", List.of("Rule of 3rds", "Phi Grid", "Fibonacci", "Golden Triangle", "Diagonal Phi", "OFF")));
        proTiles.add(new TileConfig("level", "Horizon Level", R.drawable.ic_horizon_gyro, "Level ON", List.of("Level ON", "OFF")));
        proTiles.add(new TileConfig("center_mark", "Center Mark", R.drawable.ic_center_mark, "OFF", List.of("Center ON", "OFF")));
        proTiles.add(new TileConfig("torch", "Torch Light", R.drawable.ic_torch, "OFF", List.of("OFF", "Torch ON")));
        proTiles.add(new TileConfig("ois", "Stabilization", R.drawable.ic_stabilization_ois, "OIS Active", List.of("OIS Active", "OFF (Tripod)")));
        proTiles.add(new TileConfig("vu_meter", "Audio VU", R.drawable.ic_vu_meter, "VU ON", List.of("VU ON", "OFF")));
        // Page 3 (Overflow from 12 tiles)
        proTiles.add(new TileConfig("scope", "Scopes", R.drawable.ic_histogram, "RGB Histo", List.of("RGB Histo", "Waveform", "Luma Only", "OFF")));
        modeConfigurations.put(Mode.PRO, proTiles);

        // 4. CINEMA MODE
        List<TileConfig> cinemaTiles = new ArrayList<>();
        // Page 1
        cinemaTiles.add(new TileConfig("aperture", "Aperture Iris", R.drawable.ic_aperture_iris, "f/1.4 Blur", List.of("f/1.4 (Max Blur)", "f/2.0", "f/2.8", "f/4.0", "OFF (Sharp)")));
        cinemaTiles.add(new TileConfig("lut", "3D Film LUT", R.drawable.ic_film_lut, "Kodak 2383", List.of("Kodak 2383", "Teal & Orange", "Fuji Eterna", "Cine-Log", "Mono Noir", "Natural")));
        cinemaTiles.add(new TileConfig("guide", "Cinema Frame", R.drawable.ic_frame_guide, "2.39:1", List.of("2.39:1 Anamorphic", "16:9 Cinema", "4:3 Full")));
        cinemaTiles.add(new TileConfig("res_fps", "Res & FPS", R.drawable.ic_resolution_4k, "4K 24fps", List.of(
                "4K 24fps", "4K 30fps", "4K 60fps",
                "1080p 24fps", "1080p 30fps", "1080p 60fps", "1080p 120fps",
                "720p 120fps", "720p 60fps", "720p 30fps"
        )));
        cinemaTiles.add(new TileConfig("face_af", "Eye-AF Track", R.drawable.ic_face_eye_af, "OFF", List.of("OFF", "Eye-AF Lock", "Center Point")));
        cinemaTiles.add(new TileConfig("torch", "Soft Light", R.drawable.ic_torch, "OFF", List.of("OFF", "Soft Light ON")));
        // Page 2
        cinemaTiles.add(new TileConfig("audio", "Audio Mic", R.drawable.ic_audio_mic, "Stereo Int", List.of("Stereo Internal", "External / BT", "Mute")));
        cinemaTiles.add(new TileConfig("grid", "Grid Lines", R.drawable.ic_grid_guidelines, "Phi Grid", List.of("Phi Grid", "Rule of 3rds", "Fibonacci", "Golden Triangle", "Diagonal Phi", "OFF")));
        cinemaTiles.add(new TileConfig("level", "Horizon Level", R.drawable.ic_horizon_gyro, "Level ON", List.of("Level ON", "OFF")));
        cinemaTiles.add(new TileConfig("center_mark", "Center Mark", R.drawable.ic_center_mark, "OFF", List.of("Center ON", "OFF")));
        cinemaTiles.add(new TileConfig("ois", "Stabilize", R.drawable.ic_stabilization_ois, "Cinema OIS", List.of("Cinema OIS", "OFF")));
        cinemaTiles.add(new TileConfig("vu_meter", "Audio VU", R.drawable.ic_vu_meter, "VU ON", List.of("VU ON", "OFF")));
        // Page 3 (Overflow from 12 tiles)
        cinemaTiles.add(new TileConfig("scope", "Scopes", R.drawable.ic_histogram, "Waveform", List.of("Waveform", "RGB Histo", "Luma Only", "OFF")));
        modeConfigurations.put(Mode.CINEMA, cinemaTiles);

        // 5. SLO-MO MODE
        List<TileConfig> slomoTiles = new ArrayList<>();
        slomoTiles.add(new TileConfig("res", "Resolution", R.drawable.ic_resolution_4k, "720p HD", List.of("720p HD", "1080p FHD")));
        slomoTiles.add(new TileConfig("speed", "Slo-Mo Speed", R.drawable.ic_slomo_speed, "120 FPS (4x)", List.of("120 FPS (4x)", "240 FPS (8x)", "60 FPS (2x)")));
        slomoTiles.add(new TileConfig("torch", "Torch Light", R.drawable.ic_torch, "OFF", List.of("OFF", "Torch Boost ON")));
        slomoTiles.add(new TileConfig("ois", "Stabilize", R.drawable.ic_stabilization_ois, "Action OIS", List.of("Action OIS", "OFF")));
        slomoTiles.add(new TileConfig("guide", "Frame Box", R.drawable.ic_frame_guide, "16:9 Cinema", List.of("16:9 Cinema", "2.39:1 Anamorphic", "4:3 Full")));
        slomoTiles.add(new TileConfig("grid", "Grid", R.drawable.ic_grid_guidelines, "Rule of 3rds", List.of("Rule of 3rds", "Phi Grid", "Fibonacci", "Golden Triangle", "Diagonal Phi", "OFF")));
        slomoTiles.add(new TileConfig("level", "Horizon Level", R.drawable.ic_horizon_gyro, "Level ON", List.of("Level ON", "OFF")));
        slomoTiles.add(new TileConfig("center_mark", "Center Mark", R.drawable.ic_center_mark, "OFF", List.of("Center ON", "OFF")));
        slomoTiles.add(new TileConfig("scope", "Scopes", R.drawable.ic_histogram, "OFF", List.of("RGB Histo", "Waveform", "Luma Only", "OFF")));
        modeConfigurations.put(Mode.SLO_MO, slomoTiles);

        // 6. TIMELAPSE MODE
        List<TileConfig> lapseTiles = new ArrayList<>();
        // Page 1
        lapseTiles.add(new TileConfig("speed", "Interval Speed", R.drawable.ic_timelapse_clock, "3s (90x)", List.of(
                "1s (30x) · Fast Traffic",
                "3s (90x) · Street & Walk",
                "5s (150x) · Sunset & Sky",
                "10s (300x) · Stars & Shadows",
                "30s (900x) · Night Drift"
        )));
        lapseTiles.add(new TileConfig("res", "Resolution", R.drawable.ic_resolution_4k, "4K UHD", List.of("4K UHD", "1080p FHD", "720p HD")));
        lapseTiles.add(new TileConfig("guide", "Frame Box", R.drawable.ic_frame_guide, "16:9 Cinema", List.of("16:9 Cinema", "2.39:1 Anamorphic", "4:3 Full", "1:1 Square")));
        lapseTiles.add(new TileConfig("ae_smooth", "AE Smooth", R.drawable.ic_fps_gauge, "Anti-Flicker ON", List.of("Anti-Flicker ON", "AE Lock Fixed", "Auto AE")));
        lapseTiles.add(new TileConfig("duration", "Clip Length", R.drawable.ic_timer_stopwatch, "Unlimited", List.of(
                "Unlimited",
                "10s Clip (300 frames)",
                "30s Clip (900 frames)",
                "60s Clip (1800 frames)"
        )));
        lapseTiles.add(new TileConfig("level", "Horizon Level", R.drawable.ic_horizon_gyro, "Level ON", List.of("Level ON", "OFF")));
        // Page 2
        lapseTiles.add(new TileConfig("grid", "Grid Guides", R.drawable.ic_grid_guidelines, "Rule of 3rds", List.of("Rule of 3rds", "Phi Grid", "Fibonacci", "Golden Triangle", "Diagonal Phi", "OFF")));
        lapseTiles.add(new TileConfig("center_mark", "Center Mark", R.drawable.ic_center_mark, "OFF", List.of("Center ON", "OFF")));
        lapseTiles.add(new TileConfig("torch", "Torch Light", R.drawable.ic_torch, "OFF", List.of("OFF", "Torch ON")));
        lapseTiles.add(new TileConfig("screen_dim", "Display Dim", R.drawable.ic_display_dim, "After 10s", List.of(
                "After 10s (Eco)",
                "After 30s",
                "After 1 min",
                "OFF"
        )));
        lapseTiles.add(new TileConfig("scope", "Scopes", R.drawable.ic_histogram, "OFF", List.of("RGB Histo", "Waveform", "Luma Only", "OFF")));
        modeConfigurations.put(Mode.TIMELAPSE, lapseTiles);
    }

    private void setupViewPager() {
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                dotPage1.setBackgroundResource(position == 0 ? R.drawable.bg_mode_pill_active : R.drawable.bg_hud_chip);
                dotPage1.setAlpha(position == 0 ? 1.0f : 0.4f);

                dotPage2.setBackgroundResource(position == 1 ? R.drawable.bg_mode_pill_active : R.drawable.bg_hud_chip);
                dotPage2.setAlpha(position == 1 ? 1.0f : 0.4f);

                if (dotPage3 != null) {
                    dotPage3.setBackgroundResource(position == 2 ? R.drawable.bg_mode_pill_active : R.drawable.bg_hud_chip);
                    dotPage3.setAlpha(position == 2 ? 1.0f : 0.4f);
                }
            }
        });
        updateMode(Mode.VIDEO);
    }

    private DeviceCapabilityManager capabilityManager;
    private AudioDeviceManager audioDeviceManager;
    private String selectedResolution = "4K UHD";

    public void setAudioDeviceManager(AudioDeviceManager audioDeviceManager) {
        this.audioDeviceManager = audioDeviceManager;
        updateMode(this.currentMode);
    }

    public void setCapabilityManager(DeviceCapabilityManager capabilityManager) {
        this.capabilityManager = capabilityManager;
        updateMode(this.currentMode);
    }

    public void setSelectedResolution(String res) {
        this.selectedResolution = res;
        setTileValue(this.currentMode, "res", res);
        updateMode(this.currentMode);
    }

    public void setTileValue(Mode mode, String settingId, String newValue) {
        List<TileConfig> list = modeConfigurations.get(mode);
        if (list != null) {
            for (TileConfig tc : list) {
                if (tc.id.equals(settingId)) {
                    tc.currentValue = newValue;
                    break;
                }
            }
        }
    }

    public TileConfig getTile(Mode mode, String settingId) {
        List<TileConfig> list = modeConfigurations.get(mode);
        if (list != null) {
            for (TileConfig tc : list) {
                if (tc.id.equals(settingId)) {
                    return tc;
                }
            }
        }
        return null;
    }

    public void updateTileValue(Mode mode, String settingId, String newValue) {
        TileConfig tile = getTile(mode, settingId);
        if (tile != null) {
            tile.currentValue = newValue;
        }
    }

    private TileConfig adaptTileForCapabilities(TileConfig original) {
        if ("lut".equals(original.id)) {
            List<String> lutOptions = new ArrayList<>(original.options);
            if (FilmSimulationProfile.hasCustomLut()) {
                if (!lutOptions.contains("Custom LUT")) {
                    lutOptions.add("Custom LUT");
                }
            }
            return new TileConfig(original.id, original.label, original.iconRes, original.currentValue, lutOptions);
        }

        if (capabilityManager == null) return original;

        switch (original.id) {
            case "res": {
                List<String> resOptions = new ArrayList<>();
                List<String> rawRes = List.of("4K UHD", "1080p FHD", "720p HD");
                String currentVal = original.currentValue;
                for (String r : rawRes) {
                    if (capabilityManager.isResolutionSupported(r)) {
                        resOptions.add(r);
                    } else {
                        resOptions.add(r + " [Unsupported]");
                    }
                }
                if (!capabilityManager.isResolutionSupported(currentVal)) {
                    if (capabilityManager.is1080pSupported()) currentVal = "1080p FHD";
                    else if (capabilityManager.is720pSupported()) currentVal = "720p HD";
                }
                original.currentValue = currentVal;
                return new TileConfig(original.id, original.label, original.iconRes, currentVal, resOptions);
            }
            case "fps": {
                List<String> fpsOptions = new ArrayList<>();
                List<String> rawFps = List.of("120 FPS", "60 FPS", "30 FPS", "24 FPS Cinema");
                for (String f : rawFps) {
                    if (capabilityManager.isFpsSupportedForResolution(selectedResolution, f)) {
                        fpsOptions.add(f);
                    } else {
                        fpsOptions.add(f + " [Unsupported]");
                    }
                }
                String currentVal = capabilityManager.getFallbackFpsForResolution(selectedResolution, original.currentValue);
                original.currentValue = currentVal;
                return new TileConfig(original.id, original.label, original.iconRes, currentVal, fpsOptions);
            }
            case "res_fps": {
                List<String> validCombinations = new ArrayList<>();
                boolean can4k60 = capabilityManager.is4kSupported() && capabilityManager.is60FpsSupported();
                if (capabilityManager.is4kSupported()) {
                    validCombinations.add(can4k60 ? "4K 60fps" : "4K 60fps [Unsupported]");
                    validCombinations.add("4K 30fps");
                    validCombinations.add("4K 24fps");
                } else {
                    validCombinations.add("4K 60fps [Unsupported]");
                    validCombinations.add("4K 30fps [Unsupported]");
                    validCombinations.add("4K 24fps [Unsupported]");
                }

                // 1080p options
                if (capabilityManager.is120FpsSupported()) validCombinations.add("1080p 120fps");
                else validCombinations.add("1080p 120fps [Unsupported]");

                if (capabilityManager.is60FpsSupported()) validCombinations.add("1080p 60fps");
                else validCombinations.add("1080p 60fps [Unsupported]");

                validCombinations.add("1080p 30fps");
                validCombinations.add("1080p 24fps");

                // 720p options
                if (capabilityManager.is720pSupported()) {
                    if (capabilityManager.is120FpsSupported()) validCombinations.add("720p 120fps");
                    else validCombinations.add("720p 120fps [Unsupported]");

                    if (capabilityManager.is60FpsSupported()) validCombinations.add("720p 60fps");
                    else validCombinations.add("720p 60fps [Unsupported]");

                    validCombinations.add("720p 30fps");
                }

                String currentVal = original.currentValue;
                boolean is4k = currentVal.contains("4K");
                boolean is720 = currentVal.contains("720");
                boolean is120 = currentVal.contains("120");
                boolean is60 = currentVal.contains("60");

                boolean isSupported;
                if (is4k) {
                    isSupported = capabilityManager.is4kSupported() && (!is60 || can4k60);
                } else if (is720) {
                    isSupported = capabilityManager.is720pSupported()
                            && (!is120 || capabilityManager.is120FpsSupported())
                            && (!is60 || capabilityManager.is60FpsSupported());
                } else {
                    isSupported = capabilityManager.is1080pSupported()
                            && (!is120 || capabilityManager.is120FpsSupported())
                            && (!is60 || capabilityManager.is60FpsSupported());
                }

                if (currentVal.contains("[Unsupported]") || !isSupported) {
                    currentVal = capabilityManager.is4kSupported() ? "4K 30fps" : "1080p 30fps";
                }
                original.currentValue = currentVal;
                return new TileConfig(original.id, original.label, original.iconRes, currentVal, validCombinations);
            }
            case "flash":
            case "torch": {
                if (!capabilityManager.hasFlashUnit()) {
                    return new TileConfig(original.id, original.label, original.iconRes, "OFF (No Flash)", List.of("OFF (No Flash Unit)"));
                }
                return original;
            }
            case "ois": {
                if (!capabilityManager.supportsVideoStabilization()) {
                    return new TileConfig(original.id, original.label, original.iconRes, "OFF (No EIS)", List.of("OFF (No Hardware EIS)"));
                }
                if (!capabilityManager.supportsOIS() && capabilityManager.supportsEIS()) {
                    List<String> eisOptions = new ArrayList<>();
                    for (String opt : original.options) {
                        if (opt.contains("OIS Active")) {
                            if (!eisOptions.contains("Standard EIS")) eisOptions.add("Standard EIS");
                        } else if (opt.contains("OIS")) {
                            eisOptions.add(opt.replace("OIS", "EIS"));
                        } else {
                            if (!eisOptions.contains(opt)) eisOptions.add(opt);
                        }
                    }
                    String currentVal = original.currentValue;
                    if (currentVal.contains("OIS Active")) {
                        currentVal = "Standard EIS";
                    } else if (currentVal.contains("OIS")) {
                        currentVal = currentVal.replace("OIS", "EIS");
                    }
                    if (!eisOptions.contains(currentVal)) {
                        currentVal = eisOptions.get(0);
                    }
                    original.currentValue = currentVal;
                    return new TileConfig(original.id, original.label, original.iconRes, currentVal, eisOptions);
                }
                return original;
            }
            case "peaking": {
                if (!capabilityManager.supportsManualFocus()) {
                    return new TileConfig(original.id, original.label, original.iconRes, "Fixed Focus", List.of("Fixed Focus (No AF/MF)"));
                }
                return original;
            }
            case "format": {
                if (capabilityManager != null && capabilityManager.isFrontCamera()) {
                    original.currentValue = "JPEG";
                    List<String> formatOptions = List.of("JPEG", "RAW (DNG) [Unsupported]", "RAW + JPEG [Unsupported]");
                    return new TileConfig(original.id, original.label, original.iconRes, "JPEG", formatOptions);
                }
                return original;
            }
            case "audio": {
                if (audioDeviceManager != null && audioDeviceManager.isExternalMicConnected()) {
                    String extDesc = audioDeviceManager.getConnectedMicDescription();
                    List<String> audioOptions = List.of("Stereo Internal", "External / BT (" + extDesc + ")", "Mute");
                    String curVal = original.currentValue;
                    if (curVal.contains("External") || curVal.contains("BT")) {
                        curVal = "External / BT (" + extDesc + ")";
                    }
                    original.currentValue = curVal;
                    return new TileConfig(original.id, original.label, original.iconRes, curVal, audioOptions);
                }
                return original;
            }
            default:
                return original;
        }
    }

    public void updateMode(Mode newMode) {
        boolean isSameMode = (this.currentMode == newMode);
        int currentPage = (viewPager != null && isSameMode) ? viewPager.getCurrentItem() : 0;
        this.currentMode = newMode;
        tvQMenuModeSub.setText(" • " + newMode.label);

        List<TileConfig> allTiles = modeConfigurations.get(newMode);
        if (allTiles == null) return;

        boolean isLandscape = (Math.abs(currentUiRotation) == 90f);
        int columns = isLandscape ? 4 : 3;
        int rows = 2;
        int tilesPerPage = columns * rows;

        if (viewPager != null) {
            viewPager.setOrientation(isLandscape ? ViewPager2.ORIENTATION_VERTICAL : ViewPager2.ORIENTATION_HORIZONTAL);
        }

        List<List<TileConfig>> pages = new ArrayList<>();
        for (int i = 0; i < allTiles.size(); i += tilesPerPage) {
            int end = Math.min(i + tilesPerPage, allTiles.size());
            List<TileConfig> page = new ArrayList<>();
            for (int j = i; j < end; j++) {
                page.add(adaptTileForCapabilities(allTiles.get(j)));
            }
            pages.add(page);
        }

        dotPage1.setVisibility(pages.size() >= 1 ? View.VISIBLE : View.GONE);
        dotPage2.setVisibility(pages.size() >= 2 ? View.VISIBLE : View.GONE);
        if (dotPage3 != null) {
            dotPage3.setVisibility(pages.size() >= 3 ? View.VISIBLE : View.GONE);
        }

        viewPager.setAdapter(new QMenuPagerAdapter(pages, columns, rows, tilesPerPage));
        viewPager.setCurrentItem(Math.min(currentPage, Math.max(0, pages.size() - 1)), false);
    }

    public boolean isVisible() {
        return qmenuRootView.getVisibility() == View.VISIBLE;
    }

    public void setUiRotation(float rotation) {
        boolean wasLandscape = (Math.abs(this.currentUiRotation) == 90f);
        boolean nowLandscape = (Math.abs(rotation) == 90f);
        this.currentUiRotation = rotation;

        if (wasLandscape != nowLandscape) {
            updateMode(this.currentMode);
        } else {
            animateTileRotation(rotation);
        }
    }

    private void animateTileRotation(float rotation) {
        if (viewPager == null) return;
        for (int p = 0; p < viewPager.getChildCount(); p++) {
            View child = viewPager.getChildAt(p);
            if (child instanceof RecyclerView) {
                RecyclerView rv = (RecyclerView) child;
                for (int i = 0; i < rv.getChildCount(); i++) {
                    View pageRoot = rv.getChildAt(i);
                    GridLayout grid = pageRoot.findViewById(R.id.gridPageRoot);
                    if (grid != null) {
                        for (int t = 0; t < grid.getChildCount(); t++) {
                            View tile = grid.getChildAt(t);
                            View icon = tile.findViewById(R.id.tileIcon);
                            View value = tile.findViewById(R.id.tileValue);
                            View label = tile.findViewById(R.id.tileLabel);
                            if (icon != null) icon.animate().rotation(rotation).setDuration(240).start();
                            if (value != null) value.animate().rotation(rotation).setDuration(240).start();
                            if (label != null) label.animate().rotation(rotation).setDuration(240).start();
                        }
                    }
                }
            }
        }
    }

    public void toggle() {
        if (isVisible()) {
            hide();
        } else {
            show();
        }
    }

    public void show() {
        qmenuRootView.setVisibility(View.VISIBLE);
        qmenuRootView.setAlpha(0f);
        qmenuRootView.setScaleX(0.92f);
        qmenuRootView.setScaleY(0.92f);
        qmenuRootView.setTranslationY(60f);
        qmenuRootView.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(240)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f))
                .start();
    }

    public void hide() {
        qmenuRootView.animate()
                .alpha(0f)
                .scaleX(0.94f)
                .scaleY(0.94f)
                .translationY(50f)
                .setDuration(180)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.5f))
                .withEndAction(() -> {
                    qmenuRootView.setVisibility(View.GONE);
                }).start();
    }

    // Method 3 In-Place Tactile Micro-Wheel Popup
    private void showMethod3WheelPopup(View anchorTile, TileConfig config) {
        View popupView = LayoutInflater.from(context).inflate(R.layout.dialog_deep_settings, null);
        // Instead of full dialog, create a sleek popup window attached to the anchor
        ViewGroup optionsContainer = new android.widget.LinearLayout(context);
        ((android.widget.LinearLayout) optionsContainer).setOrientation(android.widget.LinearLayout.VERTICAL);
        optionsContainer.setBackgroundResource(R.drawable.bg_tile_wheel_popup);
        optionsContainer.setPadding(8, 8, 8, 8);

        PopupWindow popupWindow = new PopupWindow(optionsContainer,
                Math.max(anchorTile.getWidth() + 80, 200),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popupWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popupWindow.setElevation(24f);

        for (String option : config.options) {
            View itemView = LayoutInflater.from(context).inflate(R.layout.item_wheel_option, optionsContainer, false);
            TextView tv = itemView.findViewById(R.id.optionText);
            View indicator = itemView.findViewById(R.id.optionIndicator);
            tv.setText(option);

            boolean isUnsupported = option.contains("[Unsupported]") || option.contains("No Flash") || option.contains("No EIS") || option.contains("No AF/MF");

            // Dynamic Slo-Mo capability interlock
            if (currentMode == Mode.SLO_MO && capabilityManager != null) {
                if ("speed".equals(config.id)) {
                    TileConfig resTile = getTile(Mode.SLO_MO, "res");
                    String activeRes = resTile != null ? resTile.currentValue : "1080p FHD";
                    if (!capabilityManager.isFpsSupportedForResolution(activeRes, option)) {
                        isUnsupported = true;
                    }
                } else if ("res".equals(config.id)) {
                    TileConfig speedTile = getTile(Mode.SLO_MO, "speed");
                    String activeSpeed = speedTile != null ? speedTile.currentValue : "120 FPS (4x)";
                    if (!capabilityManager.isFpsSupportedForResolution(option, activeSpeed)) {
                        isUnsupported = true;
                    }
                }
            }

            boolean isSelected = !isUnsupported && (option.equals(config.currentValue) || option.startsWith(config.currentValue));

            if (isUnsupported) {
                String label = option;
                if (currentMode == Mode.SLO_MO && "speed".equals(config.id)) {
                    label = option + " (720p only)";
                } else if (!label.contains("[Unsupported]")) {
                    label = label + " [Unsupported]";
                }
                tv.setText(label);
                tv.setTextColor(Color.parseColor("#4DFFFFFF"));
                tv.setTypeface(null, android.graphics.Typeface.NORMAL);
                indicator.setVisibility(View.INVISIBLE);
                itemView.setClickable(false);
                itemView.setFocusable(false);
            } else if (isSelected) {
                tv.setTextColor(ContextCompat.getColor(context, R.color.brand_amber));
                tv.setTypeface(null, android.graphics.Typeface.BOLD);
                indicator.setVisibility(View.VISIBLE);
                itemView.setOnClickListener(v -> handleOptionSelection(config, option, popupWindow, v));
            } else {
                tv.setTextColor(Color.WHITE);
                indicator.setVisibility(View.INVISIBLE);
                itemView.setOnClickListener(v -> handleOptionSelection(config, option, popupWindow, v));
            }

            optionsContainer.addView(itemView);
        }

        // Show directly above or below the anchor tile
        int[] location = new int[2];
        anchorTile.getLocationOnScreen(location);
        popupWindow.showAtLocation(anchorTile, Gravity.NO_GRAVITY, location[0], location[1] - (config.options.size() * 44 + 40));
    }

    private void handleOptionSelection(TileConfig config, String option, PopupWindow popupWindow, View v) {
        HapticFeedbackManager.getInstance(context).performDialTick(v);
        setTileValue(currentMode, config.id, option);

        if ("res".equals(config.id)) {
            this.selectedResolution = option;
            if (capabilityManager != null) {
                if (currentMode == Mode.SLO_MO) {
                    TileConfig speedTile = getTile(Mode.SLO_MO, "speed");
                    if (speedTile != null && !capabilityManager.isFpsSupportedForResolution(option, speedTile.currentValue)) {
                        String fallbackSpeed = capabilityManager.getFallbackSpeedForResolution(option);
                        setTileValue(Mode.SLO_MO, "speed", fallbackSpeed);
                        if (listener != null) {
                            listener.onSettingChanged(Mode.SLO_MO, "speed", fallbackSpeed);
                        }
                    }
                } else {
                    TileConfig fpsTile = getTile(currentMode, "fps");
                    if (fpsTile != null) {
                        String fallbackFps = capabilityManager.getFallbackFpsForResolution(option, fpsTile.currentValue);
                        setTileValue(currentMode, "fps", fallbackFps);
                    }
                }
            }
        } else if ("speed".equals(config.id) && currentMode == Mode.SLO_MO) {
            if (capabilityManager != null) {
                TileConfig resTile = getTile(Mode.SLO_MO, "res");
                if (resTile != null && !capabilityManager.isFpsSupportedForResolution(resTile.currentValue, option)) {
                    String fallbackRes = capabilityManager.getFallbackResolutionForFps(option);
                    setTileValue(Mode.SLO_MO, "res", fallbackRes);
                    this.selectedResolution = fallbackRes;
                    if (listener != null) {
                        listener.onSettingChanged(Mode.SLO_MO, "res", fallbackRes);
                    }
                }
            }
        } else if ("res_fps".equals(config.id)) {
            if (option.contains("4K")) this.selectedResolution = "4K UHD";
            else if (option.contains("720p")) this.selectedResolution = "720p HD";
            else this.selectedResolution = "1080p FHD";
        }

        config.currentValue = option;
        popupWindow.dismiss();
        updateMode(currentMode);
        if (listener != null) {
            listener.onSettingChanged(currentMode, config.id, option);
        }
    }

    private class QMenuPagerAdapter extends RecyclerView.Adapter<QMenuPagerAdapter.PageViewHolder> {

        private final List<List<TileConfig>> pages;
        private final int columns;
        private final int rows;
        private final int tilesPerPage;

        public QMenuPagerAdapter(List<List<TileConfig>> pages, int columns, int rows, int tilesPerPage) {
            this.pages = pages;
            this.columns = columns;
            this.rows = rows;
            this.tilesPerPage = tilesPerPage;
        }

        @NonNull
        @Override
        public PageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.page_qmenu_grid, parent, false);
            return new PageViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull PageViewHolder holder, int position) {
            holder.bind(pages.get(position));
        }

        @Override
        public int getItemCount() {
            return pages.size();
        }

        class PageViewHolder extends RecyclerView.ViewHolder {
            private final GridLayout grid;

            public PageViewHolder(@NonNull View itemView) {
                super(itemView);
                grid = itemView.findViewById(R.id.gridPageRoot);
            }

            public void bind(List<TileConfig> tiles) {
                grid.removeAllViews();
                grid.setColumnCount(columns);
                grid.setRowCount(rows);
                LayoutInflater inflater = LayoutInflater.from(context);

                for (int i = 0; i < tilesPerPage; i++) {
                    int row = i / columns;
                    int col = i % columns;

                    if (i < tiles.size()) {
                        TileConfig config = tiles.get(i);
                        View tileView = inflater.inflate(R.layout.item_qmenu_tile, grid, false);
                        ImageView icon = tileView.findViewById(R.id.tileIcon);
                        TextView value = tileView.findViewById(R.id.tileValue);
                        TextView label = tileView.findViewById(R.id.tileLabel);

                        icon.setImageResource(config.iconRes);
                        value.setText(config.currentValue);
                        label.setText(config.label);

                        icon.setRotation(currentUiRotation);
                        value.setRotation(currentUiRotation);
                        label.setRotation(currentUiRotation);

                        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
                        params.width = 0;
                        params.height = 0;
                        params.columnSpec = GridLayout.spec(col, 1, 1f);
                        params.rowSpec = GridLayout.spec(row, 1, 1f);
                        params.setMargins(6, 4, 6, 4);
                        tileView.setLayoutParams(params);

                        tileView.setOnClickListener(v -> {
                            HapticFeedbackManager.getInstance(context).performDialTick(v);
                            showMethod3WheelPopup(v, config);
                        });
                        grid.addView(tileView);
                    } else {
                        // Invisible placeholder view to preserve exact grid proportions on last page
                        View emptyView = new View(context);
                        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
                        params.width = 0;
                        params.height = 0;
                        params.columnSpec = GridLayout.spec(col, 1, 1f);
                        params.rowSpec = GridLayout.spec(row, 1, 1f);
                        params.setMargins(6, 4, 6, 4);
                        emptyView.setLayoutParams(params);
                        emptyView.setVisibility(View.INVISIBLE);
                        grid.addView(emptyView);
                    }
                }
            }
        }
    }
}
