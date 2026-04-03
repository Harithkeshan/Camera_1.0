package com.example.procamera;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;

public class VideoPlayerActivity extends AppCompatActivity {

    private VideoView videoView;
    private Button btnPlayPause, btnBack;
    private TextView tvSlowMoLabel;
    private Handler handler = new Handler(Looper.getMainLooper());
    private boolean isPlaying = false;
    private float playbackSpeed = 1.0f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_video_player);

        videoView    = findViewById(R.id.videoView);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnBack      = findViewById(R.id.btnBack);
        tvSlowMoLabel = findViewById(R.id.tvSlowMoLabel);

        // Get data from intent
        String videoUriString = getIntent().getStringExtra("videoUri");
        int captureFps = getIntent().getIntExtra("captureFps", 30);

        // Calculate slow motion speed
        // 60FPS → 0.5x, 120FPS → 0.25x
        playbackSpeed = 30.0f / captureFps;

        String speedLabel;
        if (captureFps == 120) {
            speedLabel = "4x Slow Motion (120FPS)";
        } else if (captureFps == 60) {
            speedLabel = "2x Slow Motion (60FPS)";
        } else {
            speedLabel = "Normal Speed";
        }
        tvSlowMoLabel.setText(speedLabel);

        // Set video
        Uri videoUri = Uri.parse(videoUriString);
        videoView.setVideoURI(videoUri);

        videoView.setOnPreparedListener(mp -> {
            // Set playback speed for slow motion
            mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(playbackSpeed));
            mp.start();
            isPlaying = true;
            btnPlayPause.setText("⏸ Pause");
        });

        videoView.setOnCompletionListener(mp -> {
            isPlaying = false;
            btnPlayPause.setText("▶ Play");
        });

        // Play/Pause button
        btnPlayPause.setOnClickListener(v -> {
            if (isPlaying) {
                videoView.pause();
                isPlaying = false;
                btnPlayPause.setText("▶ Play");
            } else {
                videoView.start();
                isPlaying = true;
                btnPlayPause.setText("⏸ Pause");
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
            btnPlayPause.setText("▶ Play");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}