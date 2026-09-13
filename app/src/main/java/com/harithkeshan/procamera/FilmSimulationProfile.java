package com.harithkeshan.procamera;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;

public class FilmSimulationProfile {

    public enum ProfileType {
        NATURAL("Standard", "Rec.709 Neutral"),
        KODAK_2383("Kodak 2383", "35mm Cinema Print"),
        TEAL_AND_ORANGE("Teal & Orange", "Hollywood Grade"),
        CINE_LOG("Cine-Log", "Flat High Dynamic Range"),
        FUJI_ETERNA("Fuji Eterna", "Soft Pastel Cinema"),
        MONOCHROME_NOIR("Mono Noir", "High-Contrast B&W");

        public final String displayName;
        public final String description;

        ProfileType(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getDescription() {
            return description;
        }
    }

    private static final float[] IDENTITY_MATRIX = new float[] {
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    };

    public static ColorMatrixColorFilter getColorFilter(ProfileType profile, float intensity) {
        if (profile == ProfileType.NATURAL || intensity <= 0.01f) {
            return null;
        }

        float[] targetMatrix = getMatrixForProfile(profile);
        float[] blendedMatrix = blendMatrices(IDENTITY_MATRIX, targetMatrix, Math.min(1.0f, Math.max(0.0f, intensity)));

        ColorMatrix cm = new ColorMatrix(blendedMatrix);
        return new ColorMatrixColorFilter(cm);
    }

    private static float[] getMatrixForProfile(ProfileType profile) {
        switch (profile) {
            case KODAK_2383:
                // Kodak 2383: Warm golden skin tones, rich teal shadows, deep contrast
                return new float[] {
                    1.22f, -0.05f, -0.02f, 0f, 12f,
                    -0.02f, 1.05f, -0.05f, 0f, 4f,
                    -0.08f, -0.02f, 0.92f, 0f, 18f,
                    0f,     0f,     0f,    1f, 0f
                };

            case TEAL_AND_ORANGE:
                // Teal & Orange: Strong complementary color separation, warm oranges & cool teals
                return new float[] {
                    1.35f, -0.12f, -0.08f, 0f, 15f,
                    -0.05f, 1.08f, -0.10f, 0f, 0f,
                    -0.18f, 0.05f, 1.25f, 0f, 22f,
                    0f,     0f,     0f,    1f, 0f
                };

            case CINE_LOG:
                // Cine-Log: Lifted shadows (+35 offset), compressed highlights, reduced contrast (0.75x)
                return new float[] {
                    0.72f, 0.08f, 0.05f, 0f, 38f,
                    0.05f, 0.72f, 0.08f, 0f, 38f,
                    0.08f, 0.05f, 0.72f, 0f, 38f,
                    0f,    0f,    0f,    1f, 0f
                };

            case FUJI_ETERNA:
                // Fuji Eterna: Soft muted greens, gentle contrast, delicate highlights
                return new float[] {
                    0.92f, 0.04f, -0.02f, 0f, 16f,
                    -0.02f, 0.98f, 0.04f, 0f, 14f,
                    0.02f, -0.04f, 0.90f, 0f, 20f,
                    0f,     0f,     0f,   1f, 0f
                };

            case MONOCHROME_NOIR:
                // Monochrome Noir: High-contrast rich silver-halide B&W
                return new float[] {
                    0.38f, 0.65f, 0.12f, 0f, -15f,
                    0.38f, 0.65f, 0.12f, 0f, -15f,
                    0.38f, 0.65f, 0.12f, 0f, -15f,
                    0f,    0f,    0f,    1f, 0f
                };

            default:
                return IDENTITY_MATRIX;
        }
    }

    private static float[] blendMatrices(float[] m1, float[] m2, float t) {
        float[] out = new float[20];
        for (int i = 0; i < 20; i++) {
            out[i] = m1[i] + (m2[i] - m1[i]) * t;
        }
        return out;
    }
}
