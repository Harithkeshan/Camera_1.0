package com.harithkeshan.procamera;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageButton;
import android.widget.TextView;
import androidx.core.content.ContextCompat;

public class UiPanelController {

    public interface OnDeepSettingsListener {
        void onCodecChanged(String codec);
        void onBitrateChanged(String bitrate);
        void onFrameLineColorChanged(int color, String name);
        void onLookAroundDimChanged(float dim, String name);
    }

    private final Context context;
    private final View dimOverlay;
    private final ImageButton btnSettings;
    private final OnDeepSettingsListener deepSettingsListener;

    private String currentCodec = "H.264 (AVC)";
    private String currentBitrate = "High (50 Mbps)";
    private String currentFrameColorName = "🟢 Neon Green";
    private int currentFrameColor = Color.parseColor("#00FF66");
    private String currentDimName = "25% Cinema Shade";
    private float currentDim = 0.25f;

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
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_deep_settings, null);
        dialog.setContentView(dialogView);

        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setGravity(Gravity.BOTTOM);
        }

        ImageButton btnClose = dialogView.findViewById(R.id.btnCloseSettings);
        btnClose.setOnClickListener(v -> dialog.dismiss());

        // Video Codec Row
        TextView tvCodec = dialogView.findViewById(R.id.tvVideoCodecVal);
        tvCodec.setText(currentCodec);
        dialogView.findViewById(R.id.rowVideoCodec).setOnClickListener(v -> {
            if (currentCodec.contains("H.264")) {
                currentCodec = "HEVC (H.265)";
            } else {
                currentCodec = "H.264 (AVC)";
            }
            tvCodec.setText(currentCodec);
            if (deepSettingsListener != null) deepSettingsListener.onCodecChanged(currentCodec);
        });

        // Bitrate Quality Row
        TextView tvBitrate = dialogView.findViewById(R.id.tvVideoBitrateVal);
        tvBitrate.setText(currentBitrate);
        dialogView.findViewById(R.id.rowVideoBitrate).setOnClickListener(v -> {
            if (currentBitrate.contains("High")) {
                currentBitrate = "Cinema Pro (100 Mbps)";
            } else if (currentBitrate.contains("Cinema")) {
                currentBitrate = "Standard (25 Mbps)";
            } else {
                currentBitrate = "High (50 Mbps)";
            }
            tvBitrate.setText(currentBitrate);
            if (deepSettingsListener != null) deepSettingsListener.onBitrateChanged(currentBitrate);
        });

        // Frame Line Color Row
        TextView tvColor = dialogView.findViewById(R.id.tvFrameLineColorVal);
        tvColor.setText(currentFrameColorName);
        tvColor.setTextColor(currentFrameColor);
        dialogView.findViewById(R.id.rowFrameLineColor).setOnClickListener(v -> {
            if (currentFrameColorName.contains("Green")) {
                currentFrameColorName = "🟠 Laser Amber";
                currentFrameColor = Color.parseColor("#FF9800");
            } else if (currentFrameColorName.contains("Amber")) {
                currentFrameColorName = "🔵 Cyan";
                currentFrameColor = Color.parseColor("#00E5FF");
            } else if (currentFrameColorName.contains("Cyan")) {
                currentFrameColorName = "⚪ White";
                currentFrameColor = Color.parseColor("#FFFFFF");
            } else {
                currentFrameColorName = "🟢 Neon Green";
                currentFrameColor = Color.parseColor("#00FF66");
            }
            tvColor.setText(currentFrameColorName);
            tvColor.setTextColor(currentFrameColor);
            if (deepSettingsListener != null) deepSettingsListener.onFrameLineColorChanged(currentFrameColor, currentFrameColorName);
        });

        // Look-Around Dimmer Row
        TextView tvDim = dialogView.findViewById(R.id.tvLookAroundDimVal);
        tvDim.setText(currentDimName);
        dialogView.findViewById(R.id.rowLookAroundDim).setOnClickListener(v -> {
            if (currentDimName.contains("25%")) {
                currentDimName = "50% Dark Letterbox";
                currentDim = 0.50f;
            } else if (currentDimName.contains("50%")) {
                currentDimName = "0% Fully Clear";
                currentDim = 0.0f;
            } else {
                currentDimName = "25% Cinema Shade";
                currentDim = 0.25f;
            }
            tvDim.setText(currentDimName);
            if (deepSettingsListener != null) deepSettingsListener.onLookAroundDimChanged(currentDim, currentDimName);
        });

        dialog.show();
    }
}
