package com.harithkeshan.procamera;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.annotation.NonNull;
import androidx.camera.core.ImageProxy;

import java.nio.ByteBuffer;

/**
 * Real-time hardware-friendly exposure analyzer for:
 * 1. RGB + Luma 256-bin Histogram with clipping/crush detection
 * 2. 0-100 IRE Horizontal Waveform Monitor
 *
 * Runs non-blocking on the camera analysis thread with zero per-frame object allocations.
 */
public class ExposureScopesProcessor {

    public enum ScopeMode {
        RGB_HISTO,
        WAVEFORM,
        LUMA,
        OFF
    }

    public static class ScopeData {
        public ScopeMode mode = ScopeMode.RGB_HISTO;
        public final int[] rBins = new int[256];
        public final int[] gBins = new int[256];
        public final int[] bBins = new int[256];
        public final int[] lumaBins = new int[256];
        public int maxHistoCount = 1;
        public boolean hasHighlightClip = false;
        public boolean hasShadowCrush = false;

        // Waveform matrix: [WAVE_COLS][WAVE_ROWS]
        // WAVE_COLS = horizontal column partitions
        // WAVE_ROWS = vertical IRE levels (0 = 0 IRE black crush, 63 = 100 IRE clipping)
        public static final int WAVE_COLS = 64;
        public static final int WAVE_ROWS = 64;
        public final int[][] waveDensity = new int[WAVE_COLS][WAVE_ROWS];
        public int maxWaveDensity = 1;

        /**
         * When non-null, the scope is active but cannot process frames.
         * The view should display this reason string instead of scope data.
         */
        public String unavailableReason = null;

        public boolean isUnavailable() {
            return unavailableReason != null;
        }

        public void reset() {
            for (int i = 0; i < 256; i++) {
                rBins[i] = 0;
                gBins[i] = 0;
                bBins[i] = 0;
                lumaBins[i] = 0;
            }
            maxHistoCount = 1;
            hasHighlightClip = false;
            hasShadowCrush = false;

            for (int c = 0; c < WAVE_COLS; c++) {
                for (int r = 0; r < WAVE_ROWS; r++) {
                    waveDensity[c][r] = 0;
                }
            }
            maxWaveDensity = 1;
            unavailableReason = null;
        }

        public void copyFrom(ScopeData other) {
            this.mode = other.mode;
            System.arraycopy(other.rBins, 0, this.rBins, 0, 256);
            System.arraycopy(other.gBins, 0, this.gBins, 0, 256);
            System.arraycopy(other.bBins, 0, this.bBins, 0, 256);
            System.arraycopy(other.lumaBins, 0, this.lumaBins, 0, 256);
            this.maxHistoCount = other.maxHistoCount;
            this.hasHighlightClip = other.hasHighlightClip;
            this.hasShadowCrush = other.hasShadowCrush;
            this.unavailableReason = other.unavailableReason;

            for (int c = 0; c < WAVE_COLS; c++) {
                System.arraycopy(other.waveDensity[c], 0, this.waveDensity[c], 0, WAVE_ROWS);
            }
            this.maxWaveDensity = other.maxWaveDensity;
        }
    }

    public interface OnScopeDataListener {
        void onScopeDataUpdated(ScopeData data);
    }

    private volatile ScopeMode currentMode = ScopeMode.RGB_HISTO;
    private volatile String unavailableReason = null; // non-null = block frame processing & show message
    private OnScopeDataListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Double-buffered scope data to prevent GC allocations
    private final ScopeData workerData = new ScopeData();
    private final ScopeData publishData = new ScopeData();

    private long lastProcessTime = 0;
    private static final long MIN_PROCESS_INTERVAL_MS = 40; // ~25 fps throttle for optimal CPU efficiency
    private static final int SUBSAMPLE_STEP = 6; // Fast ~160x120 sampling
    private boolean isProcessing = false;

    public ExposureScopesProcessor() {}

    public void setListener(OnScopeDataListener listener) {
        this.listener = listener;
    }

    public void setScopeMode(ScopeMode mode) {
        this.currentMode = mode;
        if (mode == ScopeMode.OFF && listener != null) {
            mainHandler.post(() -> {
                workerData.reset();
                workerData.mode = ScopeMode.OFF;
                publishData.copyFrom(workerData);
                if (listener != null) listener.onScopeDataUpdated(publishData);
            });
        }
    }

    public void setScopeModeByString(String modeStr) {
        if (modeStr == null || modeStr.contains("OFF")) {
            setScopeMode(ScopeMode.OFF);
        } else if (modeStr.contains("Waveform")) {
            setScopeMode(ScopeMode.WAVEFORM);
        } else if (modeStr.contains("Luma")) {
            setScopeMode(ScopeMode.LUMA);
        } else {
            setScopeMode(ScopeMode.RGB_HISTO);
        }
    }

    public ScopeMode getScopeMode() {
        return currentMode;
    }

    public boolean isScopeActive() {
        return currentMode != ScopeMode.OFF;
    }

    /**
     * Marks scopes as unavailable with a user-visible reason (e.g. "Scopes unavailable in 10-bit mode").
     * Frame processing is blocked; the listener is notified immediately so the view can show the message.
     */
    public void setUnavailable(String reason) {
        this.unavailableReason = reason;
        if (listener != null) {
            mainHandler.post(() -> {
                workerData.reset();
                workerData.mode = currentMode;
                workerData.unavailableReason = reason;
                publishData.copyFrom(workerData);
                if (listener != null) listener.onScopeDataUpdated(publishData);
            });
        }
    }

    /**
     * Clears the unavailable state; normal frame processing resumes.
     */
    public void clearUnavailable() {
        this.unavailableReason = null;
    }

    public boolean isUnavailable() {
        return unavailableReason != null;
    }

    /**
     * Non-blocking analyzer call on the camera background analysis thread.
     */
    public void processImage(@NonNull ImageProxy imageProxy) {
        ScopeMode mode = currentMode;
        if (mode == ScopeMode.OFF || listener == null) return;
        if (unavailableReason != null) return; // blocked: hardware doesn't support 8-bit analysis here

        long now = SystemClock.uptimeMillis();
        if (now - lastProcessTime < MIN_PROCESS_INTERVAL_MS || isProcessing) {
            return;
        }

        isProcessing = true;
        try {
            ImageProxy.PlaneProxy[] planes = imageProxy.getPlanes();
            if (planes == null || planes.length < 3) return;

            ImageProxy.PlaneProxy yPlane = planes[0];
            ImageProxy.PlaneProxy uPlane = planes[1];
            ImageProxy.PlaneProxy vPlane = planes[2];

            ByteBuffer yBuffer = yPlane.getBuffer();
            ByteBuffer uBuffer = uPlane.getBuffer();
            ByteBuffer vBuffer = vPlane.getBuffer();

            int yRowStride = yPlane.getRowStride();
            int uRowStride = uPlane.getRowStride();
            int vRowStride = vPlane.getRowStride();
            int uPixelStride = uPlane.getPixelStride();
            int vPixelStride = vPlane.getPixelStride();

            int width = imageProxy.getWidth();
            int height = imageProxy.getHeight();

            workerData.reset();
            workerData.mode = mode;

            int sampledPixels = 0;
            int highClipCount = 0;
            int lowCrushCount = 0;

            final int cols = ScopeData.WAVE_COLS;
            final int rows = ScopeData.WAVE_ROWS;

            // Absolute indexed buffer reads: doesn't mutate buffer.position()
            int yCap = yBuffer.capacity();
            int uCap = uBuffer.capacity();
            int vCap = vBuffer.capacity();

            for (int y = 0; y < height; y += SUBSAMPLE_STEP) {
                int yRowOffset = y * yRowStride;
                int uvRowOffset = (y / 2) * uRowStride;
                int vRowOffset = (y / 2) * vRowStride;

                for (int x = 0; x < width; x += SUBSAMPLE_STEP) {
                    int yIndex = yRowOffset + x;
                    if (yIndex >= yCap) continue;
                    int yVal = yBuffer.get(yIndex) & 0xFF;

                    sampledPixels++;
                    workerData.lumaBins[yVal]++;

                    if (yVal >= 252) highClipCount++;
                    else if (yVal <= 3) lowCrushCount++;

                    // Horizontal Waveform calculation
                    if (mode == ScopeMode.WAVEFORM) {
                        int colIdx = (x * cols) / width;
                        if (colIdx >= cols) colIdx = cols - 1;
                        int rowIdx = (yVal * rows) / 256;
                        if (rowIdx >= rows) rowIdx = rows - 1;
                        workerData.waveDensity[colIdx][rowIdx]++;
                    }

                    // RGB conversion for RGB Histogram
                    if (mode == ScopeMode.RGB_HISTO) {
                        int uvColOffset = (x / 2);
                        int uIndex = uvRowOffset + (uvColOffset * uPixelStride);
                        int vIndex = vRowOffset + (uvColOffset * vPixelStride);

                        if (uIndex >= uCap || vIndex >= vCap) continue;

                        int uVal = (uBuffer.get(uIndex) & 0xFF) - 128;
                        int vVal = (vBuffer.get(vIndex) & 0xFF) - 128;

                        // Integer fixed-point BT.601 color matrix
                        int r = yVal + ((1436 * vVal) >> 10);
                        int g = yVal - ((352 * uVal + 731 * vVal) >> 10);
                        int b = yVal + ((1815 * uVal) >> 10);

                        if (r < 0) r = 0; else if (r > 255) r = 255;
                        if (g < 0) g = 0; else if (g > 255) g = 255;
                        if (b < 0) b = 0; else if (b > 255) b = 255;

                        workerData.rBins[r]++;
                        workerData.gBins[g]++;
                        workerData.bBins[b]++;
                    }
                }
            }

            // Calculate peak values for scaling curves
            int maxHisto = 1;
            if (mode == ScopeMode.RGB_HISTO) {
                // Ignore extremes 0 and 255 when autoscaling height to avoid flatlining the midtones
                for (int i = 1; i < 255; i++) {
                    if (workerData.rBins[i] > maxHisto) maxHisto = workerData.rBins[i];
                    if (workerData.gBins[i] > maxHisto) maxHisto = workerData.gBins[i];
                    if (workerData.bBins[i] > maxHisto) maxHisto = workerData.bBins[i];
                }
            } else {
                for (int i = 1; i < 255; i++) {
                    if (workerData.lumaBins[i] > maxHisto) maxHisto = workerData.lumaBins[i];
                }
            }
            workerData.maxHistoCount = Math.max(1, maxHisto);

            // Clip / Crush thresholds: > 0.8% of sampled pixels
            int clipThreshold = Math.max(10, sampledPixels / 120);
            workerData.hasHighlightClip = highClipCount > clipThreshold;
            workerData.hasShadowCrush = lowCrushCount > clipThreshold;

            if (mode == ScopeMode.WAVEFORM) {
                int maxDensity = 1;
                for (int c = 0; c < cols; c++) {
                    for (int r = 0; r < rows; r++) {
                        if (workerData.waveDensity[c][r] > maxDensity) {
                            maxDensity = workerData.waveDensity[c][r];
                        }
                    }
                }
                workerData.maxWaveDensity = Math.max(1, maxDensity);
            }

            lastProcessTime = now;

            // Dispatch update to UI thread
            mainHandler.post(() -> {
                publishData.copyFrom(workerData);
                if (listener != null) {
                    listener.onScopeDataUpdated(publishData);
                }
            });

        } catch (Exception e) {
            android.util.Log.e("ExposureScopesProcessor", "Error processing scopes", e);
        } finally {
            isProcessing = false;
        }
    }
}
