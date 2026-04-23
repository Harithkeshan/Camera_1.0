package com.example.procamera;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import androidx.exifinterface.media.ExifInterface;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;

import androidx.camera.core.CameraControl;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.ExposureState;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageProxy;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TimeLapseManager
 * Handles the full time-lapse pipeline:
 *   1. Captures JPEG frames at a chosen interval using CameraX ImageCapture
 *   2. Gently ramps exposure compensation between frames (Samsung-style AE smoothing)
 *   3. After recording stops, stitches all frames into an MP4 using MediaMuxer
 *      with orientation correction and 9:16 cropping to match the preview.
 *   4. Saves the final MP4 to the Gallery under Movies/ProCameraApp
 */
public class TimeLapseManager {

    private static final String TAG = "TimeLapseManager";

    /**
     * Processes the image for luma analysis using a subsampled loop for efficiency.
     * NOTE: Does NOT close the imageProxy; caller is responsible.
     */
    @OptIn(markerClass = ExperimentalGetImage.class)
    public void processImageForLuma(@NonNull ImageProxy imageProxy) {
        if (!isRecording) return;

        android.media.Image lumaImg = imageProxy.getImage();
        if (lumaImg != null) {
            java.nio.ByteBuffer yPlane = lumaImg.getPlanes()[0].getBuffer();
            int width = imageProxy.getWidth();
            int height = imageProxy.getHeight();
            int rowStride = lumaImg.getPlanes()[0].getRowStride();
            
            long sum = 0;
            int count = 0;
            
            // Subsample every 16th pixel both horizontally and vertically
            // This reduces the number of reads by 256x, which is much safer for the analysis thread.
            for (int y = 0; y < height; y += 16) {
                for (int x = 0; x < width; x += 16) {
                    sum += (yPlane.get(y * rowStride + x) & 0xFF);
                    count++;
                }
            }
            if (count > 0) feedLuma((double) sum / count);
        }
    }

    // ── Interval presets (milliseconds) ──────────────────────────
    public static final int INTERVAL_FAST   = 1_000;   // 1 sec  → 30× faster
    public static final int INTERVAL_NORMAL = 3_000;   // 3 sec  → 90× faster
    public static final int INTERVAL_SLOW   = 10_000;  // 10 sec → 300× faster

    // Output playback FPS for the final video
    private static final int OUTPUT_FPS = 30;

    // ── State ────────────────────────────────────────────────────
    public enum TLMode { FAST, NORMAL, SLOW, CUSTOM }

    private TLMode currentMode    = TLMode.NORMAL;
    private int    customInterval = INTERVAL_NORMAL;  // used when mode == CUSTOM
    private boolean isRecording   = false;

    // ── Dependencies ─────────────────────────────────────────────
    private final Context        context;
    private       ImageCapture   imageCapture;
    private       CameraControl  cameraControl;
    private       CameraInfo     cameraInfo;

    // ── Internal plumbing ────────────────────────────────────────
    private final Handler          mainHandler   = new Handler(Looper.getMainLooper());
    private final ExecutorService  diskExecutor  = Executors.newSingleThreadExecutor();
    private       Runnable         captureRunnable;
    private final List<File>       capturedFrames = new ArrayList<>();
    private       File             framesDir;

    // Exposure ramping
    private int    targetExposureIndex = 0;

    // Frame counter for UI updates
    private int frameCount = 0;

    // Tracks whether a takePicture() call is currently in progress
    private volatile boolean captureInFlight = false;

    // ── Callback interface ───────────────────────────────────────
    public interface Callback {
        /** Called on main thread each time a frame is captured */
        void onFrameCaptured(int frameCount);
        /** Called on main thread when stitching starts */
        void onStitchingStarted();
        /** Called on main thread when the final video is saved */
        void onComplete(Uri savedUri);
        /** Called on main thread on any error */
        void onError(String message);
    }

    private Callback callback;

    // ── Constructor ──────────────────────────────────────────────
    public TimeLapseManager(Context context) {
        this.context = context.getApplicationContext();
    }

    // ── Public API ───────────────────────────────────────────────

    /** Must be called after startCamera() so we have a live ImageCapture use-case */
    public void setImageCapture(ImageCapture imageCapture) {
        this.imageCapture = imageCapture;
    }

    /** Pass camera references so we can do exposure ramping */
    public void setCameraRefs(CameraControl control, CameraInfo info) {
        this.cameraControl = control;
        this.cameraInfo    = info;
    }

    public void setCallback(Callback callback) {
        this.callback = callback;
    }

    public void setMode(TLMode mode) {
        this.currentMode = mode;
    }

    /**
     * Sets a custom interval in seconds (1–60).
     * Automatically switches mode to CUSTOM.
     */
    public void setCustomIntervalSeconds(int seconds) {
        this.customInterval = Math.max(1, Math.min(60, seconds)) * 1000;
        this.currentMode = TLMode.CUSTOM;
    }

    public boolean isRecording() {
        return isRecording;
    }

    /**
     * Returns the hint string shown below the interval buttons.
     * e.g. "Every 3 sec · 90× faster"
     */
    public TLMode getMode() {
        return currentMode;
    }

    public int getCustomIntervalMs() {
        return customInterval;
    }

    public int getFrameCount() {
        return frameCount;
    }

    /**
     * Returns the hint string shown below the interval buttons based on current state.
     */
    public String getHint() {
        int intervalSec;
        switch (currentMode) {
            case FAST:   intervalSec = 1;  break;
            case SLOW:   intervalSec = 10; break;
            case CUSTOM: intervalSec = customInterval / 1000; break;
            default:     intervalSec = 3;  break; // NORMAL
        }
        int multiplier = intervalSec * OUTPUT_FPS;
        return "Every " + intervalSec + " sec · " + multiplier + "× faster";
    }

    /** Starts capturing frames. Call this when user taps START TIME-LAPSE */
    public void start() {
        if (isRecording || imageCapture == null) return;

        isRecording  = true;
        frameCount   = 0;
        capturedFrames.clear();

        // Fresh temp directory for this session's frames
        framesDir = new File(context.getExternalFilesDir(null), "tl_frames_" + System.currentTimeMillis());
        //noinspection ResultOfMethodCallIgnored
        framesDir.mkdirs();

        // Snapshot current exposure so we can ramp from it
        if (cameraInfo != null) {
            ExposureState es = cameraInfo.getExposureState();
            if (es.isExposureCompensationSupported()) {
                targetExposureIndex = es.getExposureCompensationIndex();
            }
        }

        scheduleNextCapture();
    }

    /** Stops capturing and triggers stitching */
    @SuppressWarnings("BusyWait")
    public void stop() {
        if (!isRecording) return;
        isRecording = false;
        if (captureRunnable != null) mainHandler.removeCallbacks(captureRunnable);

        // Wait for any in-flight capture to finish on the disk thread before stitching.
        diskExecutor.execute(() -> {
            int waited = 0;
            while (captureInFlight && waited < 3000) {
                try { Thread.sleep(50); } catch (InterruptedException ignored) {}
                waited += 50;
            }

            mainHandler.post(() -> {
                if (capturedFrames.isEmpty()) {
                    if (callback != null) callback.onError("No frames captured");
                    return;
                }
                if (callback != null) callback.onStitchingStarted();
                diskExecutor.execute(TimeLapseManager.this::stitchFramesToVideo);
            });
        });
    }

    // ── Private: capture scheduling ──────────────────────────────

    private void scheduleNextCapture() {
        if (!isRecording) return;
        captureRunnable = this::captureFrame;
        mainHandler.postDelayed(captureRunnable, getIntervalMs());
    }

    private int getIntervalMs() {
        switch (currentMode) {
            case FAST:   return INTERVAL_FAST;
            case SLOW:   return INTERVAL_SLOW;
            case CUSTOM: return customInterval;
            default:     return INTERVAL_NORMAL;
        }
    }

    private void captureFrame() {
        if (!isRecording || imageCapture == null) return;

        smoothRampExposure();

        File frameFile = new File(framesDir, String.format(Locale.US, "frame_%05d.jpg", frameCount));
        ImageCapture.OutputFileOptions options =
                new ImageCapture.OutputFileOptions.Builder(frameFile).build();

        captureInFlight = true;
        imageCapture.takePicture(options, diskExecutor, new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(@androidx.annotation.NonNull ImageCapture.OutputFileResults results) {
                captureInFlight = false;
                capturedFrames.add(frameFile);
                frameCount++;
                mainHandler.post(() -> {
                    if (callback != null) callback.onFrameCaptured(frameCount);
                });
                scheduleNextCapture();
            }

            @Override
            public void onError(@androidx.annotation.NonNull ImageCaptureException exception) {
                captureInFlight = false;
                Log.e(TAG, "Frame capture failed: " + exception.getMessage());
                scheduleNextCapture();
            }
        });
    }

    private void smoothRampExposure() {
        if (cameraControl == null || cameraInfo == null) return;
        ExposureState es = cameraInfo.getExposureState();
        if (!es.isExposureCompensationSupported()) return;

        int current = es.getExposureCompensationIndex();
        if (current < targetExposureIndex) {
            cameraControl.setExposureCompensationIndex(current + 1);
        } else if (current > targetExposureIndex) {
            cameraControl.setExposureCompensationIndex(current - 1);
        }
    }

    public void feedLuma(double luma) {
        if (cameraInfo == null) return;
        ExposureState es = cameraInfo.getExposureState();
        if (!es.isExposureCompensationSupported()) return;

        int lower = es.getExposureCompensationRange().getLower();
        int upper = es.getExposureCompensationRange().getUpper();

        double error = 128.0 - luma;
        int adjustment = (int) (error / 50.0);
        targetExposureIndex = Math.max(lower, Math.min(upper, es.getExposureCompensationIndex() + adjustment));
    }

    // ── Private: stitch frames into MP4 ──────────────────────────

    private void stitchFramesToVideo() {
        if (capturedFrames.isEmpty()) return;

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        File outputFile  = new File(context.getExternalFilesDir(null), "TL_" + timestamp + ".mp4");

        MediaCodec encoder = null;
        MediaMuxer muxer   = null;

        try {
            // ── 1. Get orientation and dimensions from first valid frame ──
            ExifInterface exif = new ExifInterface(capturedFrames.get(0).getAbsolutePath());
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int rotationDegrees = 0;
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:  rotationDegrees = 90; break;
                case ExifInterface.ORIENTATION_ROTATE_180: rotationDegrees = 180; break;
                case ExifInterface.ORIENTATION_ROTATE_270: rotationDegrees = 270; break;
            }

            // Target 9:16 portrait (matches PreviewView with fillCenter)
            int width = 1080;
            int height = 1920;
            float targetRatio = 9f / 16f;

            // ── 2. Find a working encoder + YUV color format ──
            String[] encoderNameHolder = {null};
            int colorFormat = findWorkingAvcEncoder(encoderNameHolder);
            String encoderName = encoderNameHolder[0];
            Log.d(TAG, "Configuring encoder=" + encoderName + " colorFormat=" + colorFormat + " resolution=" + width + "x" + height);

            MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat);
            format.setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000); // 8 Mbps
            format.setInteger(MediaFormat.KEY_FRAME_RATE, OUTPUT_FPS);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

            encoder = MediaCodec.createByCodecName(encoderName);
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            muxer = new MediaMuxer(outputFile.getAbsolutePath(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
            boolean[] muxerStarted = {false};
            int[]     trackIndex   = {-1};

            long frameDurationUs = 1_000_000L / OUTPUT_FPS;
            long presentationUs  = 0;

            // ── 3. Feed each frame ────────────
            for (File frameFile : capturedFrames) {
                if (!frameFile.exists() || frameFile.length() == 0) continue;
                
                Bitmap bmp = BitmapFactory.decodeFile(frameFile.getAbsolutePath());
                if (bmp == null) continue;
                
                // Correct orientation and center-crop to 9:16
                bmp = processBitmapForTimeLapse(bmp, rotationDegrees, targetRatio);
                
                // Final scale to exact encoder dimensions
                if (bmp.getWidth() != width || bmp.getHeight() != height) {
                    Bitmap scaled = Bitmap.createScaledBitmap(bmp, width, height, true);
                    bmp.recycle();
                    bmp = scaled;
                }

                int inputIndex = encoder.dequeueInputBuffer(10_000);
                if (inputIndex >= 0) {
                    ByteBuffer inputBuf = encoder.getInputBuffer(inputIndex);
                    if (inputBuf != null) {
                        inputBuf.clear();
                        bitmapToYuv(bmp, inputBuf, width, height, colorFormat);
                        encoder.queueInputBuffer(inputIndex, 0, width * height * 3 / 2, presentationUs, 0);
                        presentationUs += frameDurationUs;
                    }
                }
                bmp.recycle();
                drainEncoder(encoder, muxer, bufferInfo, false, trackIndex, muxerStarted);
            }

            // ── 4. Flush encoder and finalize ─────────────────────────────
            int inputIndex = encoder.dequeueInputBuffer(10_000);
            if (inputIndex >= 0) {
                encoder.queueInputBuffer(inputIndex, 0, 0, presentationUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            }
            drainEncoder(encoder, muxer, bufferInfo, true, trackIndex, muxerStarted);

            encoder.stop();
            encoder.release();
            encoder = null;
            if (muxerStarted[0]) muxer.stop();
            muxer.release();
            muxer = null;

            Uri savedUri = copyToGallery(outputFile, "TL_" + timestamp + ".mp4");
            //noinspection ResultOfMethodCallIgnored
            outputFile.delete();
            cleanupFrames();
            mainHandler.post(() -> { if (callback != null) callback.onComplete(savedUri); });

        } catch (Exception e) {
            Log.e(TAG, "Stitch failed: " + e.getMessage(), e);
            try { if (encoder != null) { encoder.stop(); encoder.release(); } } catch (Exception ignored) {}
            try { if (muxer   != null) { muxer.stop();   muxer.release();   } } catch (Exception ignored) {}
            cleanupFrames();
            mainHandler.post(() -> { if (callback != null) callback.onError("Stitch failed: " + e.getMessage()); });
        }
    }

    /**
     * Corrects rotation based on EXIF and crops to target aspect ratio (center-crop).
     */
    private Bitmap processBitmapForTimeLapse(Bitmap src, int rotationDegrees, float targetRatio) {
        // 1. Rotate
        Bitmap rotated;
        if (rotationDegrees != 0) {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            rotated = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), matrix, true);
            src.recycle();
        } else {
            rotated = src;
        }

        // 2. Center Crop to targetRatio (9:16)
        int width = rotated.getWidth();
        int height = rotated.getHeight();
        float srcRatio = (float) width / height;

        int cropW = width;
        int cropH = height;
        int x = 0;
        int y = 0;

        if (srcRatio > targetRatio) {
            // Source is wider than target (e.g. 4:3 sensor in portrait vs 9:16 target)
            cropW = Math.round(height * targetRatio);
            x = (width - cropW) / 2;
        } else if (srcRatio < targetRatio) {
            // Source is taller than target
            cropH = Math.round(width / targetRatio);
            y = (height - cropH) / 2;
        }

        Bitmap cropped = Bitmap.createBitmap(rotated, x, y, cropW, cropH);
        if (cropped != rotated) rotated.recycle();
        
        return cropped;
    }

    @SuppressWarnings("deprecation")
    private int findWorkingAvcEncoder(String[] encoderNameHolder) {
        int[] preferredFormats = {
                android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
                android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
                android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
        };

        android.media.MediaCodecList list = new android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS);

        for (int pass = 0; pass < 2; pass++) {
            for (android.media.MediaCodecInfo info : list.getCodecInfos()) {
                if (!info.isEncoder()) continue;
                String name = info.getName().toLowerCase(java.util.Locale.US);
                boolean isSoftware = name.contains("google") || name.contains("android") || name.contains(".sw.");
                
                if (pass == 0 && isSoftware) continue;
                if (pass == 1 && !isSoftware) continue;

                for (String type : info.getSupportedTypes()) {
                    if (!type.equalsIgnoreCase(android.media.MediaFormat.MIMETYPE_VIDEO_AVC)) continue;
                    android.media.MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(type);
                    java.util.Set<Integer> supported = new java.util.HashSet<>();
                    for (int fmt : caps.colorFormats) supported.add(fmt);

                    for (int fmt : preferredFormats) {
                        if (supported.contains(fmt)) {
                            encoderNameHolder[0] = info.getName();
                            return fmt;
                        }
                    }
                }
            }
        }
        encoderNameHolder[0] = "OMX.google.h264.encoder";
        return android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar;
    }

    @SuppressWarnings("deprecation")
    private void bitmapToYuv(Bitmap bmp, ByteBuffer out, int width, int height, int colorFormat) {
        int[] argb = new int[width * height];
        bmp.getPixels(argb, 0, width, 0, 0, width, height);

        byte[] yArr = new byte[width * height];
        byte[] uArr = new byte[width * height / 4];
        byte[] vArr = new byte[width * height / 4];

        int yIdx = 0, uvIdx = 0;
        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                int px = argb[row * width + col];
                int r = (px >> 16) & 0xff;
                int g = (px >>  8) & 0xff;
                int b =  px        & 0xff;
                yArr[yIdx++] = (byte) (((66 * r + 129 * g + 25 * b + 128) >> 8) + 16);
                if (row % 2 == 0 && col % 2 == 0) {
                    uArr[uvIdx] = (byte) (((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128);
                    vArr[uvIdx] = (byte) (((112 * r - 94 * g - 18 * b + 128) >> 8) + 128);
                    uvIdx++;
                }
            }
        }

        int fmtSemi = android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar;
        int fmtPackedSemi = android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedSemiPlanar;

        if (colorFormat == fmtSemi || colorFormat == fmtPackedSemi) {
            out.put(yArr);
            for (int i = 0; i < uvIdx; i++) {
                if (colorFormat == fmtSemi) {
                    out.put(uArr[i]); out.put(vArr[i]);
                } else {
                    out.put(vArr[i]); out.put(uArr[i]);
                }
            }
        } else {
            out.put(yArr);
            out.put(uArr, 0, uvIdx);
            out.put(vArr, 0, uvIdx);
        }
    }

    private void drainEncoder(MediaCodec encoder, MediaMuxer muxer, MediaCodec.BufferInfo info,
                              boolean endOfStream, int[] trackRef, boolean[] startedRef) {
        final int TIMEOUT_US = 10_000;
        while (true) {
            int outIndex = encoder.dequeueOutputBuffer(info, TIMEOUT_US);
            if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) break;
            } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!startedRef[0]) {
                    trackRef[0] = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                    startedRef[0] = true;
                }
            } else if (outIndex >= 0) {
                ByteBuffer outBuf = encoder.getOutputBuffer(outIndex);
                if (outBuf != null && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (startedRef[0] && trackRef[0] >= 0) {
                        outBuf.position(info.offset);
                        outBuf.limit(info.offset + info.size);
                        muxer.writeSampleData(trackRef[0], outBuf, info);
                    }
                }
                encoder.releaseOutputBuffer(outIndex, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        }
    }

    private Uri copyToGallery(File file, String displayName) throws Exception {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_MOVIES + "/ProCameraApp");

        Uri uri = context.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new Exception("Failed to create MediaStore entry");

        try (FileInputStream in = new FileInputStream(file);
             OutputStream out = context.getContentResolver().openOutputStream(uri)) {
            if (out == null) throw new Exception("Could not open output stream");
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
        }
        return uri;
    }

    private void cleanupFrames() {
        for (File f : capturedFrames) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
        capturedFrames.clear();
        if (framesDir != null) {
            //noinspection ResultOfMethodCallIgnored
            framesDir.delete();
        }
    }

    public void release() {
        stop();
        diskExecutor.shutdownNow();
    }
}