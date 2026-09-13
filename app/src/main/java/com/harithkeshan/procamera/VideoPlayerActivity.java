package com.harithkeshan.procamera;

import com.harithkeshan.procamera.R;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

public class VideoPlayerActivity extends AppCompatActivity {

    private PlayerView videoView;
    private ExoPlayer player;
    private Button btnPlayPause;
    private ProgressBar loadingSpinner;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    @OptIn(markerClass = UnstableApi.class)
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

        // Initialize ExoPlayer
        player = new ExoPlayer.Builder(this).build();
        videoView.setPlayer(player);

        // Set video
        if (videoUriString != null) {
            Uri videoUri = Uri.parse(videoUriString);
            MediaItem mediaItem = MediaItem.fromUri(videoUri);
            player.setMediaItem(mediaItem);
            player.prepare();
        }

        // Set custom playback speed for slow motion. 
        // Setting pitch equal to speed disables the computationally heavy pitch correction,
        // which can cause ExoPlayer to hang or fail to play at 0.25x speed.
        player.setPlaybackParameters(new PlaybackParameters(playbackSpeed, playbackSpeed));
        if (playbackSpeed < 1.0f) {
            player.setVolume(0f); // Mute audio for slow motion
        }
        player.play();

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    loadingSpinner.setVisibility(View.GONE);
                    btnPlayPause.setText(player.isPlaying() ? R.string.video_pause : R.string.video_play);
                } else if (playbackState == Player.STATE_ENDED) {
                    btnPlayPause.setText(R.string.video_play);
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                btnPlayPause.setText(isPlaying ? R.string.video_pause : R.string.video_play);
            }
        });

        // Play/Pause button
        btnPlayPause.setOnClickListener(v -> {
            if (player.isPlaying()) {
                player.pause();
            } else {
                if (player.getPlaybackState() == Player.STATE_ENDED) {
                    player.seekTo(0);
                }
                player.play();
            }
        });

        // Back button
        btnBack.setOnClickListener(v -> finish());
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null && player.isPlaying()) {
            player.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (player != null) {
            player.release();
            player = null;
        }
        handler.removeCallbacksAndMessages(null);
    }
}
