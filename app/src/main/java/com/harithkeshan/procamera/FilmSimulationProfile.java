package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.net.Uri;
import android.util.Log;

import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages professional 3D LUT film simulation profiles.
 * Backed by authentic Adobe .cube 3D LUT assets (33x33x33) with support
 * for importing custom user .cube files from storage.
 */
public class FilmSimulationProfile {

    private static final String TAG = "FilmSimulationProfile";

    public enum ProfileType {
        NATURAL("Standard", "Rec.709 Neutral", "luts/natural.cube"),
        KODAK_2383("Kodak 2383", "35mm Cinema Print", "luts/kodak_2383.cube"),
        TEAL_AND_ORANGE("Teal & Orange", "Hollywood Grade", "luts/teal_and_orange.cube"),
        CINE_LOG("Cine-Log", "Flat High Dynamic Range", "luts/cine_log.cube"),
        FUJI_ETERNA("Fuji Eterna", "Soft Pastel Cinema", "luts/fuji_eterna.cube"),
        MONOCHROME_NOIR("Mono Noir", "High-Contrast B&W", "luts/monochrome_noir.cube"),
        CUSTOM("Custom LUT", "Imported .cube File", null);

        public final String displayName;
        public final String description;
        public final String assetPath;

        ProfileType(String displayName, String description, String assetPath) {
            this.displayName = displayName;
            this.description = description;
            this.assetPath = assetPath;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getDescription() {
            return description;
        }
    }

    private static final Map<ProfileType, LutCubeParser.LutData> LUT_CACHE = new ConcurrentHashMap<>();
    private static volatile LutCubeParser.LutData customLutData = null;
    private static volatile String customLutName = null;

    public static void preloadLuts(Context context) {
        if (context == null) return;
        final Context appCtx = context.getApplicationContext();
        new Thread(() -> {
            for (ProfileType type : ProfileType.values()) {
                if (type != ProfileType.CUSTOM && type.assetPath != null) {
                    getLutData(appCtx, type);
                }
            }
        }, "LutPreloadThread").start();
    }

    /**
     * Retrieves the 3D LUT data for the specified profile type.
     */
    public static synchronized LutCubeParser.LutData getLutData(Context context, ProfileType profile) {
        if (profile == ProfileType.CUSTOM) {
            return customLutData;
        }

        if (LUT_CACHE.containsKey(profile)) {
            return LUT_CACHE.get(profile);
        }

        if (context == null || profile.assetPath == null) {
            return null;
        }

        try (InputStream is = context.getAssets().open(profile.assetPath)) {
            LutCubeParser.LutData data = LutCubeParser.parse(is, profile.displayName);
            LUT_CACHE.put(profile, data);
            return data;
        } catch (Exception e) {
            Log.e(TAG, "Failed to load LUT asset for " + profile + ": " + e.getMessage(), e);
            return null;
        }
    }

    /**
     * Loads a user-selected custom .cube file from a content Uri.
     */
    public static boolean loadCustomLut(Context context, Uri uri, String displayName) {
        if (context == null || uri == null) return false;

        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) return false;
            String name = (displayName != null && !displayName.isEmpty()) ? displayName : "Custom LUT";
            customLutData = LutCubeParser.parse(is, name);
            customLutName = customLutData.title;
            LUT_CACHE.put(ProfileType.CUSTOM, customLutData);
            Log.i(TAG, "Successfully loaded custom .cube LUT: " + customLutName);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to load custom .cube from " + uri + ": " + e.getMessage(), e);
            return false;
        }
    }

    public static void clearCustomLut() {
        customLutData = null;
        customLutName = null;
        LUT_CACHE.remove(ProfileType.CUSTOM);
    }

    public static String getCustomLutName() {
        return customLutName;
    }

    public static boolean hasCustomLut() {
        return customLutData != null;
    }

    /**
     * Applies the active 3D LUT to a Bitmap (for photo capture).
     */
    public static void applyToBitmap(Context context, Bitmap bitmap, ProfileType profile, float intensity) {
        if (profile == ProfileType.NATURAL || intensity <= 0.001f) return;
        LutCubeParser.LutData lut = getLutData(context, profile);
        if (lut != null) {
            LutCubeParser.applyToBitmap(bitmap, lut, intensity);
        }
    }

    /**
     * @deprecated Maintained for legacy compatibility during refactor.
     * The app now uses hardware OpenGL ES 3D LUT shaders instead of 2D ColorMatrix.
     */
    @Deprecated
    public static ColorMatrixColorFilter getColorFilter(ProfileType profile, float intensity) {
        return null;
    }
}
