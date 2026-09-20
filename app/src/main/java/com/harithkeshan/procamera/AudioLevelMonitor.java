package com.harithkeshan.procamera;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

/**
 * AudioLevelMonitor: Lightweight audio sampler for real-time VU meter monitoring during preview.
 * Samples stereo 16-bit PCM audio and dispatches RMS/dB values to the UI thread.
 */
public class AudioLevelMonitor {

    private static final String TAG = "AudioLevelMonitor";
    private static final int SAMPLE_RATE = 44100;

    public interface Listener {
        void onAudioLevel(float levelL, float levelR, float db);
    }

    private final Context context;
    private final Listener listener;
    private final Handler mainHandler;

    private AudioRecord audioRecord;
    private Thread recordingThread;
    private volatile boolean isRunning = false;
    private volatile boolean isPaused = false;
    private volatile boolean isMuted = false;
    private boolean isStereo = true;
    private int bufferSize;

    public AudioLevelMonitor(@NonNull Context context, @NonNull Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public synchronized void start() {
        if (isRunning) return;

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Audio permission not granted; cannot start AudioLevelMonitor");
            return;
        }

        try {
            int channelConfig = AudioFormat.CHANNEL_IN_STEREO;
            bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, channelConfig, AudioFormat.ENCODING_PCM_16BIT);
            if (bufferSize <= 0) {
                channelConfig = AudioFormat.CHANNEL_IN_MONO;
                isStereo = false;
                bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, channelConfig, AudioFormat.ENCODING_PCM_16BIT);
            } else {
                isStereo = true;
            }

            int readChunk = Math.max(bufferSize, 2048);
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    channelConfig,
                    AudioFormat.ENCODING_PCM_16BIT,
                    readChunk * 2
            );

            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                Log.w(TAG, "AudioRecord failed to initialize");
                releaseAudioRecord();
                return;
            }

            audioRecord.startRecording();
            isRunning = true;
            isPaused = false;

            recordingThread = new Thread(this::sampleAudioLoop, "AudioLevelMonitorThread");
            recordingThread.setPriority(Thread.NORM_PRIORITY - 1);
            recordingThread.start();
            Log.d(TAG, "AudioLevelMonitor started (stereo=" + isStereo + ")");

        } catch (Exception e) {
            Log.e(TAG, "Failed to start AudioRecord", e);
            releaseAudioRecord();
        }
    }

    public synchronized void pause() {
        isPaused = true;
    }

    public synchronized void resume() {
        isPaused = false;
        if (!isRunning) {
            start();
        }
    }

    public synchronized void setMuted(boolean muted) {
        this.isMuted = muted;
        if (muted) {
            mainHandler.post(() -> listener.onAudioLevel(0f, 0f, -60f));
        }
    }

    public synchronized void stop() {
        isRunning = false;
        isPaused = false;
        if (recordingThread != null) {
            try {
                recordingThread.interrupt();
                recordingThread.join(300);
            } catch (InterruptedException ignored) {}
            recordingThread = null;
        }
        releaseAudioRecord();
    }

    private void releaseAudioRecord() {
        if (audioRecord != null) {
            try {
                if (audioRecord.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                    audioRecord.stop();
                }
                audioRecord.release();
            } catch (Exception ignored) {}
            audioRecord = null;
        }
    }

    private void sampleAudioLoop() {
        short[] buffer = new short[1024];

        while (isRunning && !Thread.currentThread().isInterrupted()) {
            if (isPaused || isMuted || audioRecord == null) {
                try {
                    Thread.sleep(60);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }

            int read = audioRecord.read(buffer, 0, buffer.length);
            if (read > 0) {
                double sumL = 0;
                double sumR = 0;
                int countL = 0;
                int countR = 0;

                if (isStereo) {
                    for (int i = 0; i < read - 1; i += 2) {
                        sumL += buffer[i] * buffer[i];
                        sumR += buffer[i + 1] * buffer[i + 1];
                        countL++;
                        countR++;
                    }
                } else {
                    for (int i = 0; i < read; i++) {
                        sumL += buffer[i] * buffer[i];
                        countL++;
                    }
                    sumR = sumL;
                    countR = countL;
                }

                double rmsL = (countL > 0) ? Math.sqrt(sumL / countL) : 0;
                double rmsR = (countR > 0) ? Math.sqrt(sumR / countR) : 0;
                double maxRms = Math.max(rmsL, rmsR);

                // Convert to dB (-60dB to 0dB)
                float db = -60f;
                if (maxRms > 1) {
                    db = (float) (20.0 * Math.log10(maxRms / 32767.0));
                    db = Math.max(-60f, Math.min(0f, db));
                }

                // Map -50dB..0dB linearly to 0.0..1.0
                float levelL = calculateNormalizedLevel(rmsL);
                float levelR = calculateNormalizedLevel(rmsR);

                final float fLevelL = levelL;
                final float fLevelR = levelR;
                final float fDb = db;

                mainHandler.post(() -> listener.onAudioLevel(fLevelL, fLevelR, fDb));
            }

            try {
                // ~30 updates per second for smooth ballistics
                Thread.sleep(33);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private float calculateNormalizedLevel(double rms) {
        if (rms <= 1) return 0f;
        double db = 20.0 * Math.log10(rms / 32767.0);
        // Range: -50dB (silence) to 0dB (clipping)
        double normalized = (db + 50.0) / 50.0;
        return (float) Math.max(0.0, Math.min(1.0, normalized));
    }
}
