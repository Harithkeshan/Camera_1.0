package com.harithkeshan.procamera;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.camera.view.PreviewView;

public class CinematicLutOverlayView extends View {

    private FilmSimulationProfile.ProfileType currentProfile = FilmSimulationProfile.ProfileType.NATURAL;
    private float intensity = 1.0f;
    private final Paint lutPaint = new Paint();
    private PreviewView targetPreviewView;

    public CinematicLutOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public CinematicLutOverlayView(Context context) {
        super(context);
        init();
    }

    private void init() {
        lutPaint.setAntiAlias(true);
    }

    public void setTargetPreviewView(PreviewView previewView) {
        this.targetPreviewView = previewView;
        applyToPreview();
    }

    public void setProfile(FilmSimulationProfile.ProfileType profile, float intensity) {
        this.currentProfile = profile;
        this.intensity = intensity;
        applyToPreview();
        invalidate();
    }

    public void setIntensity(float intensity) {
        this.intensity = intensity;
        applyToPreview();
        invalidate();
    }

    public FilmSimulationProfile.ProfileType getProfile() {
        return currentProfile;
    }

    public float getIntensity() {
        return intensity;
    }

    private void applyToPreview() {
        if (targetPreviewView == null) return;

        android.graphics.ColorMatrixColorFilter filter = FilmSimulationProfile.getColorFilter(currentProfile, intensity);
        if (filter != null) {
            lutPaint.setColorFilter(filter);
            targetPreviewView.setLayerType(View.LAYER_TYPE_HARDWARE, lutPaint);
        } else {
            targetPreviewView.setLayerType(View.LAYER_TYPE_NONE, null);
        }
    }
}
