package com.harithkeshan.procamera;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.ImageButton;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.core.content.ContextCompat;

public class UiPanelController {

    private static final int ANIMATION_SLIDE_IN_MS = 260;
    private static final int ANIMATION_SLIDE_OUT_MS = 220;

    private final Context context;
    private final ScrollView settingsPanel;
    private final LinearLayout proPanel;
    private final View dimOverlay;
    private final ImageButton btnSettings;
    private final Button btnPro;
    
    private final Runnable onProPanelClosed;
    private final Runnable resetToAutoSettings;

    private boolean settingsPanelVisible = false;
    private boolean proPanelVisible = false;

    public UiPanelController(Context context, ScrollView settingsPanel, LinearLayout proPanel, 
                             View dimOverlay, ImageButton btnSettings, Button btnPro,
                             Runnable resetToAutoSettings, Runnable onProPanelClosed) {
        this.context = context;
        this.settingsPanel = settingsPanel;
        this.proPanel = proPanel;
        this.dimOverlay = dimOverlay;
        this.btnSettings = btnSettings;
        this.btnPro = btnPro;
        this.resetToAutoSettings = resetToAutoSettings;
        this.onProPanelClosed = onProPanelClosed;

        setupDimOverlayTouch();
    }

    public boolean isSettingsPanelVisible() {
        return settingsPanelVisible;
    }

    public boolean isProPanelVisible() {
        return proPanelVisible;
    }

    public void toggleSettingsPanel() {
        if (proPanelVisible) closeProPanel();
        if (settingsPanelVisible) closeSettingsPanel();
        else openSettingsPanel();
    }

    public void toggleProPanel() {
        if (settingsPanelVisible) closeSettingsPanel();
        if (proPanelVisible) closeProPanel();
        else openProPanel();
    }

    public void openSettingsPanel() {
        settingsPanel.setVisibility(View.VISIBLE);
        TranslateAnimation anim = new TranslateAnimation(-settingsPanel.getWidth(), 0, 0, 0);
        anim.setDuration(ANIMATION_SLIDE_IN_MS);
        anim.setFillAfter(true);
        settingsPanel.startAnimation(anim);
        dimOverlay.setVisibility(View.VISIBLE);
        settingsPanelVisible = true;
        btnSettings.setBackgroundTintList(ContextCompat.getColorStateList(context, android.R.color.holo_orange_dark));
    }

    public void closeSettingsPanel() {
        TranslateAnimation anim = new TranslateAnimation(0, -settingsPanel.getWidth(), 0, 0);
        anim.setDuration(ANIMATION_SLIDE_OUT_MS);
        anim.setFillAfter(false);
        anim.setAnimationListener(new Animation.AnimationListener() {
            @Override public void onAnimationStart(Animation a) {}
            @Override public void onAnimationRepeat(Animation a) {}
            @Override public void onAnimationEnd(Animation a) {
                settingsPanel.setVisibility(View.GONE);
                if (!proPanelVisible) dimOverlay.setVisibility(View.GONE);
            }
        });
        settingsPanel.startAnimation(anim);
        settingsPanelVisible = false;
        btnSettings.setBackgroundTintList(null);
    }

    public void openProPanel() {
        proPanel.setVisibility(View.VISIBLE);
        TranslateAnimation anim = new TranslateAnimation(0, 0, proPanel.getHeight(), 0);
        anim.setDuration(ANIMATION_SLIDE_IN_MS);
        anim.setFillAfter(true);
        proPanel.startAnimation(anim);
        dimOverlay.setVisibility(View.GONE); // dimOverlay not used for Pro panel
        proPanelVisible = true;
        btnPro.setBackgroundTintList(ContextCompat.getColorStateList(context, android.R.color.holo_orange_dark));
    }

    public void closeProPanel() {
        TranslateAnimation anim = new TranslateAnimation(0, 0, 0, proPanel.getHeight());
        anim.setDuration(ANIMATION_SLIDE_OUT_MS);
        anim.setFillAfter(false);
        anim.setAnimationListener(new Animation.AnimationListener() {
            @Override public void onAnimationStart(Animation a) {}
            @Override public void onAnimationRepeat(Animation a) {}
            @Override public void onAnimationEnd(Animation a) {
                proPanel.setVisibility(View.GONE);
                if (settingsPanelVisible) dimOverlay.setVisibility(View.VISIBLE);
                if (resetToAutoSettings != null) resetToAutoSettings.run();
                if (onProPanelClosed != null) onProPanelClosed.run();
            }
        });
        proPanel.startAnimation(anim);
        proPanelVisible = false;
        btnPro.setBackgroundTintList(ContextCompat.getColorStateList(context, android.R.color.darker_gray));
    }

    private void setupDimOverlayTouch() {
        dimOverlay.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                if (settingsPanelVisible) {
                    float x = event.getRawX();
                    int[] loc = new int[2];
                    settingsPanel.getLocationOnScreen(loc);
                    if (x > loc[0] + settingsPanel.getWidth()) {
                        closeSettingsPanel();
                        return true;
                    }
                }
                if (proPanelVisible) {
                    float y = event.getRawY();
                    int[] loc = new int[2];
                    proPanel.getLocationOnScreen(loc);
                    if (y < loc[1]) {
                        closeProPanel();
                        return true;
                    }
                }
            }
            return false;
        });
    }
}

