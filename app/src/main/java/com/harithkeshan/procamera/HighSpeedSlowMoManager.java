package com.harithkeshan.procamera;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Rect;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.channels.FileChannel;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * HighSpeedSlowMoManager (Option B)
 *
 * Implements genuine hardware slow-motion capture using Android Camera2's
 * CameraConstrainedHighSpeedCaptureSession and MediaRecorder.
 *
 * It uses a single-surface preview burst (to avoid Qualcomm CamX buffer starvation errors)
 * and a dual-surface recording burst (where both preview and recorder surfaces receive the high-speed burst).
 */
public class HighSpeedSlowMoManager {

    private static final String TAG = "HighSpeedSlowMoManager";

    public interface Callback {
        void onSessionReady();
        void onRecordingStarted();
        void onRecordingStopped(Uri savedUri);
        void onError(String message);
        void onCameraClosed();
    }

    private final Context context;
    private final Callback callback;
    private final Handler mainHandler;

    private HandlerThread backgroundThread;
    private Handler backgroundHandler;

    private CameraManager cameraManager;
    private String cameraId;
    private CameraCharacteristics cameraCharacteristics;
    private CameraDevice cameraDevice;
    private CameraConstrainedHighSpeedCaptureSession highSpeedSession;

    private SurfaceView surfaceView;
    private SurfaceHolder surfaceHolder;
    private Surface previewSurface;
    private Surface recorderSurface;

    private MediaRecorder mediaRecorder;
    private File currentTempVideoFile;

    private int targetWidth = 1280;
    private int targetHeight = 720;
    private int targetFps = 120;
    private Range<Integer> previewFpsRange;
    private Range<Integer> recordFpsRange;

    private boolean isRecording = false;
    private boolean isTorchOn = false;
    private float currentZoomRatio = 1.0f;
    private int sensorOrientation = 90;

    private final Object stateLock = new Object();

    public HighSpeedSlowMoManager(@NonNull Context context, @NonNull Callback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.cameraManager = (CameraManager) this.context.getSystemService(Context.CAMERA_SERVICE);
    }

    private void startBackgroundThread() {
        if (backgroundThread == null) {
            backgroundThread = new HandlerThread("HighSpeedCameraThread");
            backgroundThread.start();
            backgroundHandler = new Handler(backgroundThread.getLooper());
        }
    }

    private void stopBackgroundThread() {
        if (backgroundThread != null) {
            backgroundThread.quitSafely();
            try {
                backgroundThread.join();
            } catch (InterruptedException ignored) {}
            backgroundThread = null;
            backgroundHandler = null;
        }
    }

    public void start(@NonNull SurfaceView surfaceView, @NonNull String resolution, int requestedFps) {
        synchronized (stateLock) {
            this.surfaceView = surfaceView;
            parseResolutionAndFps(resolution, requestedFps);
            startBackgroundThread();

            this.surfaceHolder = surfaceView.getHolder();
            this.surfaceHolder.addCallback(new SurfaceHolder.Callback() {
                @Override
                public void surfaceCreated(@NonNull SurfaceHolder holder) {
                    if (backgroundHandler != null) {
                        backgroundHandler.post(() -> openCameraAndConfigure());
                    }
                }

                @Override
                public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {}

                @Override
                public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                    stop();
                }
            });

            if (this.surfaceHolder.getSurface() != null && this.surfaceHolder.getSurface().isValid()) {
                if (backgroundHandler != null) {
                    backgroundHandler.post(() -> openCameraAndConfigure());
                }
            }
        }
    }

    private void parseResolutionAndFps(String resolution, int requestedFps) {
        if (requestedFps >= 240) {
            // 240 FPS is universally supported at 720p on Snapdragon high-speed configurations
            targetWidth = 1280;
            targetHeight = 720;
            targetFps = 240;
        } else if (resolution.contains("1080") || resolution.contains("FHD")) {
            targetWidth = 1920;
            targetHeight = 1080;
            targetFps = (requestedFps > 0) ? requestedFps : 120;
        } else {
            targetWidth = 1280;
            targetHeight = 720;
            targetFps = (requestedFps > 0) ? requestedFps : 120;
        }
    }

    private void openCameraAndConfigure() {
        try {
            if (cameraManager == null) return;
            String[] cameraIds = cameraManager.getCameraIdList();
            cameraId = null;
            for (String id : cameraIds) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(id);
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id;
                    cameraCharacteristics = chars;
                    break;
                }
            }

            if (cameraId == null && cameraIds.length > 0) {
                cameraId = cameraIds[0];
                cameraCharacteristics = cameraManager.getCameraCharacteristics(cameraId);
            }

            if (cameraId == null || cameraCharacteristics == null) {
                notifyError("No back camera found for High Speed Slo-Mo");
                return;
            }

            Integer sensorOri = cameraCharacteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensorOrientation = (sensorOri != null) ? sensorOri : 90;

            StreamConfigurationMap map = cameraCharacteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null) {
                notifyError("Stream configuration map unavailable");
                return;
            }

            // Verify high-speed configuration
            Size[] highSpeedSizes = map.getHighSpeedVideoSizes();
            boolean sizeSupported = false;
            if (highSpeedSizes != null) {
                for (Size s : highSpeedSizes) {
                    if (s.getWidth() == targetWidth && s.getHeight() == targetHeight) {
                        sizeSupported = true;
                        break;
                    }
                }
                if (!sizeSupported && highSpeedSizes.length > 0) {
                    Size fallback = highSpeedSizes[0];
                    targetWidth = fallback.getWidth();
                    targetHeight = fallback.getHeight();
                    sizeSupported = true;
                }
            }

            if (!sizeSupported) {
                notifyError("High-speed recording not supported for " + targetWidth + "x" + targetHeight);
                return;
            }

            // Find matching high-speed FPS ranges (preview prefers [30, targetFps], record prefers [targetFps, targetFps])
            Range<Integer>[] fpsRanges = map.getHighSpeedVideoFpsRangesFor(new Size(targetWidth, targetHeight));
            previewFpsRange = null;
            recordFpsRange = null;
            if (fpsRanges != null) {
                for (Range<Integer> r : fpsRanges) {
                    if (r.getUpper() == targetFps) {
                        if (r.getLower() == 30) {
                            previewFpsRange = r;
                        } else if (r.getLower() == targetFps) {
                            recordFpsRange = r;
                        }
                    }
                }
                if (previewFpsRange == null) {
                    previewFpsRange = recordFpsRange;
                }
                if (recordFpsRange == null) {
                    recordFpsRange = previewFpsRange;
                }
                if (previewFpsRange == null && fpsRanges.length > 0) {
                    previewFpsRange = fpsRanges[0];
                    recordFpsRange = fpsRanges[0];
                    targetFps = previewFpsRange.getUpper();
                }
            }

            if (previewFpsRange == null) {
                notifyError("No high-speed FPS range found for " + targetFps + " FPS");
                return;
            }

            Log.i(TAG, "Configuring High-Speed Slo-Mo: " + targetWidth + "x" + targetHeight + " (preview: " + previewFpsRange + ", record: " + recordFpsRange + ")");

            mainHandler.post(() -> {
                if (surfaceHolder != null) {
                    surfaceHolder.setFixedSize(targetWidth, targetHeight);
                }
            });

            cameraManager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice camera) {
                    synchronized (stateLock) {
                        cameraDevice = camera;
                        createPreviewHighSpeedSession();
                    }
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice camera) {
                    synchronized (stateLock) {
                        camera.close();
                        cameraDevice = null;
                    }
                }

                @Override
                public void onError(@NonNull CameraDevice camera, int error) {
                    synchronized (stateLock) {
                        camera.close();
                        cameraDevice = null;
                        notifyError("Camera device error: " + error);
                    }
                }

                @Override
                public void onClosed(@NonNull CameraDevice camera) {
                    mainHandler.post(callback::onCameraClosed);
                }
            }, backgroundHandler);

        } catch (SecurityException | CameraAccessException e) {
            Log.e(TAG, "Error opening high-speed camera", e);
            notifyError("Failed to open high-speed camera: " + e.getMessage());
        }
    }

    /**
     * Phase 1: Preview Only Session.
     * Configures a single Surface (previewSurface) so the preview burst targets 100% of configured surfaces,
     * preventing buffer starvation device errors.
     */
    private void createPreviewHighSpeedSession() {
        try {
            if (cameraDevice == null || surfaceHolder == null) return;

            previewSurface = surfaceHolder.getSurface();
            if (previewSurface == null || !previewSurface.isValid()) {
                Log.w(TAG, "Preview surface not valid yet");
                return;
            }

            List<Surface> surfaces = Collections.singletonList(previewSurface);

            cameraDevice.createConstrainedHighSpeedCaptureSession(surfaces, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(@NonNull CameraCaptureSession session) {
                    synchronized (stateLock) {
                        highSpeedSession = (CameraConstrainedHighSpeedCaptureSession) session;
                        try {
                            applyRepeatingPreviewBurst();
                            mainHandler.post(callback::onSessionReady);
                        } catch (Exception e) {
                            Log.e(TAG, "Failed to start preview burst", e);
                            notifyError("Failed to start preview: " + e.getMessage());
                        }
                    }
                }

                @Override
                public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                    notifyError("High-speed preview configuration failed");
                }
            }, backgroundHandler);

        } catch (Exception e) {
            Log.e(TAG, "Failed to create constrained high speed preview session", e);
            notifyError("High-speed session failed: " + e.getMessage());
        }
    }

    private void applyRepeatingPreviewBurst() throws CameraAccessException {
        if (highSpeedSession == null || cameraDevice == null || previewSurface == null) return;
        CaptureRequest.Builder builder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
        builder.addTarget(previewSurface);
        builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, previewFpsRange);
        builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
        builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
        builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);

        if (isTorchOn) {
            builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH);
        } else {
            builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF);
        }

        applyZoom(builder);

        List<CaptureRequest> burstList = highSpeedSession.createHighSpeedRequestList(builder.build());
        highSpeedSession.setRepeatingBurst(burstList, null, backgroundHandler);
    }

    /**
     * Phase 2: Dual Surface Recording Session.
     * Prepares MediaRecorder and creates a high-speed session with [previewSurface, recorderSurface].
     * Both surfaces are targeted in the burst list, perfectly satisfying Qualcomm CamX HAL requirements.
     */
    public void startRecording() {
        if (backgroundHandler == null) return;
        backgroundHandler.post(() -> {
            synchronized (stateLock) {
                if (isRecording || cameraDevice == null) return;
                try {
                    prepareMediaRecorder();

                    List<Surface> surfaces = Arrays.asList(previewSurface, recorderSurface);

                    cameraDevice.createConstrainedHighSpeedCaptureSession(surfaces, new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(@NonNull CameraCaptureSession session) {
                            synchronized (stateLock) {
                                highSpeedSession = (CameraConstrainedHighSpeedCaptureSession) session;
                                try {
                                    CaptureRequest.Builder recordBuilder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
                                    recordBuilder.addTarget(previewSurface);
                                    recordBuilder.addTarget(recorderSurface);
                                    recordBuilder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, recordFpsRange != null ? recordFpsRange : previewFpsRange);
                                    recordBuilder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO);
                                    recordBuilder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON);
                                    recordBuilder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO);

                                    if (isTorchOn) {
                                        recordBuilder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_TORCH);
                                    } else {
                                        recordBuilder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF);
                                    }
                                    applyZoom(recordBuilder);

                                    List<CaptureRequest> recordBurst = highSpeedSession.createHighSpeedRequestList(recordBuilder.build());
                                    highSpeedSession.setRepeatingBurst(recordBurst, null, backgroundHandler);

                                    mediaRecorder.start();
                                    isRecording = true;
                                    mainHandler.post(callback::onRecordingStarted);
                                } catch (Exception e) {
                                    Log.e(TAG, "Failed to start high-speed recording burst", e);
                                    notifyError("Failed to start recording: " + e.getMessage());
                                }
                            }
                        }

                        @Override
                        public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                            notifyError("High-speed recording session configuration failed");
                        }
                    }, backgroundHandler);

                } catch (Exception e) {
                    Log.e(TAG, "Failed to prepare high-speed recording", e);
                    notifyError("Failed to record: " + e.getMessage());
                }
            }
        });
    }

    public void stopRecording() {
        if (backgroundHandler == null) return;
        backgroundHandler.post(() -> {
            synchronized (stateLock) {
                if (!isRecording) return;
                try {
                    mediaRecorder.stop();
                    mediaRecorder.reset();
                    mediaRecorder.release();
                    mediaRecorder = null;
                    isRecording = false;

                    // Revert to single preview surface session
                    createPreviewHighSpeedSession();

                    // Transfer file to MediaStore gallery
                    Uri savedUri = saveVideoToGallery(currentTempVideoFile);
                    if (currentTempVideoFile != null && currentTempVideoFile.exists()) {
                        currentTempVideoFile.delete();
                    }

                    mainHandler.post(() -> callback.onRecordingStopped(savedUri));

                } catch (Exception e) {
                    Log.e(TAG, "Error stopping high-speed recording", e);
                    isRecording = false;
                    notifyError("Failed to stop recording: " + e.getMessage());
                }
            }
        });
    }

    private void prepareMediaRecorder() throws Exception {
        if (mediaRecorder != null) {
            try {
                mediaRecorder.release();
            } catch (Exception ignored) {}
        }
        mediaRecorder = new MediaRecorder();
        mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        mediaRecorder.setVideoSize(targetWidth, targetHeight);

        int bitrate = (targetWidth >= 1920) ? 40_000_000 : 25_000_000;
        mediaRecorder.setVideoEncodingBitRate(bitrate);

        // Container playback frame rate is 30 FPS!
        mediaRecorder.setVideoFrameRate(30);
        // Sensor capture rate is 120 or 240 FPS!
        mediaRecorder.setCaptureRate(targetFps);

        File cacheDir = new File(context.getCacheDir(), "slomo_temp");
        if (!cacheDir.exists()) cacheDir.mkdirs();
        currentTempVideoFile = new File(cacheDir, "HS_TEMP_" + System.currentTimeMillis() + ".mp4");
        mediaRecorder.setOutputFile(currentTempVideoFile.getAbsolutePath());
        mediaRecorder.setOrientationHint(sensorOrientation);
        mediaRecorder.prepare();
        recorderSurface = mediaRecorder.getSurface();
    }

    private Uri saveVideoToGallery(File tempFile) {
        if (tempFile == null || !tempFile.exists() || tempFile.length() == 0) return null;
        try {
            ContentResolver resolver = context.getContentResolver();
            String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            String videoFileName = "SLOMO_" + timeStamp + ".mp4";

            ContentValues values = new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME, videoFileName);
            values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            values.put(MediaStore.Video.Media.DATE_ADDED, System.currentTimeMillis() / 1000);
            values.put(MediaStore.Video.Media.DATE_TAKEN, System.currentTimeMillis());

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ProCameraApp");
                values.put(MediaStore.Video.Media.IS_PENDING, 1);
            }

            Uri videoUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
            if (videoUri != null) {
                try (FileInputStream in = new FileInputStream(tempFile);
                     FileChannel inChannel = in.getChannel();
                     ParcelFileDescriptor pfd = resolver.openFileDescriptor(videoUri, "w");
                     FileChannel outChannel = new FileOutputStream(pfd.getFileDescriptor()).getChannel()) {
                    inChannel.transferTo(0, inChannel.size(), outChannel);
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear();
                    values.put(MediaStore.Video.Media.IS_PENDING, 0);
                    resolver.update(videoUri, values, null, null);
                }
                return videoUri;
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to save slow motion video to gallery", e);
        }
        return null;
    }

    public void setTorch(boolean enabled) {
        this.isTorchOn = enabled;
        if (backgroundHandler != null) {
            backgroundHandler.post(() -> {
                synchronized (stateLock) {
                    try {
                        if (highSpeedSession != null && !isRecording) {
                            applyRepeatingPreviewBurst();
                        }
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    public void setZoomRatio(float zoomRatio) {
        this.currentZoomRatio = Math.max(1.0f, zoomRatio);
        if (backgroundHandler != null) {
            backgroundHandler.post(() -> {
                synchronized (stateLock) {
                    try {
                        if (highSpeedSession != null && !isRecording) {
                            applyRepeatingPreviewBurst();
                        }
                    } catch (Exception ignored) {}
                }
            });
        }
    }

    private void applyZoom(CaptureRequest.Builder builder) {
        if (cameraCharacteristics == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Range<Float> zoomRange = cameraCharacteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (zoomRange != null) {
                float clampedZoom = Math.max(zoomRange.getLower(), Math.min(currentZoomRatio, zoomRange.getUpper()));
                builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clampedZoom);
                return;
            }
        }

        // Fallback: SCALER_CROP_REGION
        Rect activeArray = cameraCharacteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        if (activeArray != null && currentZoomRatio > 1.0f) {
            int cropWidth = (int) (activeArray.width() / currentZoomRatio);
            int cropHeight = (int) (activeArray.height() / currentZoomRatio);
            int cropLeft = (activeArray.width() - cropWidth) / 2;
            int cropTop = (activeArray.height() - cropHeight) / 2;
            Rect cropRect = new Rect(cropLeft, cropTop, cropLeft + cropWidth, cropTop + cropHeight);
            builder.set(CaptureRequest.SCALER_CROP_REGION, cropRect);
        }
    }

    public boolean isRecording() {
        return isRecording;
    }

    public void stop() {
        synchronized (stateLock) {
            if (isRecording && mediaRecorder != null) {
                try {
                    mediaRecorder.stop();
                    mediaRecorder.reset();
                    mediaRecorder.release();
                } catch (Exception ignored) {}
                mediaRecorder = null;
                isRecording = false;
            }
            if (highSpeedSession != null) {
                try {
                    highSpeedSession.close();
                } catch (Exception ignored) {}
                highSpeedSession = null;
            }
            if (cameraDevice != null) {
                try {
                    cameraDevice.close();
                } catch (Exception ignored) {}
                cameraDevice = null;
            }
            stopBackgroundThread();
        }
    }

    private void notifyError(String message) {
        mainHandler.post(() -> callback.onError(message));
    }
}
