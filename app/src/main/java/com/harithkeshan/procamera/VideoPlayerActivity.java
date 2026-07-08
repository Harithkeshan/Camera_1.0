package com.harithkeshan.procamera;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;

import com.harithkeshan.procamera.R;

public class VideoPlayerActivity extends AppCompatActivity {

    private VideoView videoView;
    private Button btnPlayPause;
    private ProgressBar loadingSpinner;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean isPlaying = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_video_player);

        videoView      = findViewById(R.id.videoView);
        btnPlayPause   = findViewById(R.id.btnPlayPause);
        loadingSpinner = findViewById(R.id.loadingSpinner);
        final Button btnBack = findViewById(R.id.btnBack);
        final TextView tvSlowMoLabel = findViewById(R.id.tvSlowMoLabel);

        // Get data from intent
        final String videoUriString = getIntent().getStringExtra("videoUri");
        final int captureFps = getIntent().getIntExtra("captureFps", 30);

        // Calculate slow motion speed
        // 60FPS -> 0.5x, 120FPS -> 0.25x
        final float playbackSpeed = 30.0f / (float) captureFps;

        if (captureFps == 120) {
            tvSlowMoLabel.setText(R.string.slow_mo_4x);
        } else if (captureFps == 60) {
            tvSlowMoLabel.setText(R.string.slow_mo_2x);
        } else {
            tvSlowMoLabel.setText(R.string.normal_speed);
        }

        // Set video
        if (videoUriString != null) {
            Uri videoUri = Uri.parse(videoUriString);
            videoView.setVideoURI(videoUri);
        }

        videoView.setOnPreparedListener(mp -> {
            // Hide loading spinner
            loadingSpinner.setVisibility(View.GONE);

            // Set playback speed for slow motion
            mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(playbackSpeed));
            mp.start();
            isPlaying = true;
            btnPlayPause.setText(R.string.video_pause);
        });

        videoView.setOnCompletionListener(mp -> {
            isPlaying = false;
            btnPlayPause.setText(R.string.video_play);
        });

        // Play/Pause button
        btnPlayPause.setOnClickListener(v -> {
            if (isPlaying) {
                videoView.pause();
                isPlaying = false;
                btnPlayPause.setText(R.string.video_play);
            } else {
                videoView.start();
                isPlaying = true;
                btnPlayPause.setText(R.string.video_pause);
            }
        });

        // Back button
        btnBack.setOnClickListener(v -> finish());
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (videoView != null && videoView.isPlaying()) {
            videoView.pause();
            isPlaying = false;
            btnPlayPause.setText(R.string.video_play);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}
