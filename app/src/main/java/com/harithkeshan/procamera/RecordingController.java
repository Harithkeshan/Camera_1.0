package com.harithkeshan.procamera;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Log;

import androidx.camera.video.FileOutputOptions;
import androidx.camera.video.Recorder;
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class RecordingController {

    public interface Callbacks {
        void onRecordingStarted();
        void onRecordingStopped();
        void onSavingStarted();
        void onSaveComplete(Uri uri, int fps);
        void onMergeComplete(Uri uri, int fps);
        void onError(String message);
        default void onSegmentFinalized(int totalClips, boolean isFinalStop) {}
    }

    public interface AudioLevelListener {
        void onAudioLevel(float levelL, float levelR, float db);
    }

    private static final int BUFFER_SIZE_BYTES = 1024 * 1024;
    private static final long VIDEO_FRAME_OFFSET_US = 33333;

    private final Context context;
    private final Callbacks callbacks;
    private final Handler timerHandler;

    private VideoCapture<Recorder> videoCapture;
    private Recording recording = null;
    private final List<Uri> recordedClips = new ArrayList<>();
    private boolean isMerging = false;
    private boolean isPaused = false;
    private boolean isSlowMotion = false;
    private boolean isMuted = false;
    private AudioLevelListener audioLevelListener;

    public void setAudioLevelListener(AudioLevelListener listener) {
        this.audioLevelListener = listener;
    }

    public RecordingController(Context context, Callbacks callbacks) {
        this.context = context;
        this.callbacks = callbacks;
        this.timerHandler = new Handler(Looper.getMainLooper());
    }

    public void setSlowMotion(boolean slowMotion) {
        this.isSlowMotion = slowMotion;
    }

    public boolean isSlowMotion() {
        return isSlowMotion;
    }

    public void setMuted(boolean muted) {
        this.isMuted = muted;
    }

    public boolean isMuted() {
        return isMuted;
    }

    public void setVideoCapture(VideoCapture<Recorder> videoCapture) {
        this.videoCapture = videoCapture;
    }

    public boolean isRecording() {
        return recording != null;
    }

    public boolean isPaused() {
        return isPaused;
    }

    public boolean isMerging() {
        return isMerging;
    }
    
    public boolean hasClips() {
        return !recordedClips.isEmpty();
    }

    // Tracks if this was the "final" stop (not a camera-switch stop)
    private boolean isFinalStop = false;
    private int pendingFps = 0;
    private File currentOutputFile = null;

    public void startRecording() {
        if (videoCapture == null) return;
        isFinalStop = false;
        isPaused = false;

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String fileName = "clip_" + recordedClips.size() + "_" + timestamp + ".mp4";
        currentOutputFile = new File(context.getExternalFilesDir(null), fileName);
        FileOutputOptions outputOptions = new FileOutputOptions.Builder(currentOutputFile).build();

        boolean hasAudioPermission = ActivityCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;

        try {
            if (hasAudioPermission && !isSlowMotion && !isMuted) {
                recording = videoCapture.getOutput()
                        .prepareRecording(context, outputOptions)
                        .withAudioEnabled()
                        .start(ContextCompat.getMainExecutor(context), this::handleVideoRecordEvent);
            } else {
                recording = videoCapture.getOutput()
                        .prepareRecording(context, outputOptions)
                        .start(ContextCompat.getMainExecutor(context), this::handleVideoRecordEvent);
            }
        } catch (Exception e) {
            if (callbacks != null) callbacks.onError("Recording start failed: " + e.getMessage());
        }
    }

    private void handleVideoRecordEvent(VideoRecordEvent videoRecordEvent) {
        if (videoRecordEvent instanceof VideoRecordEvent.Start) {
            if (callbacks != null) callbacks.onRecordingStarted();
        } else if (videoRecordEvent instanceof VideoRecordEvent.Pause) {
            isPaused = true;
        } else if (videoRecordEvent instanceof VideoRecordEvent.Resume) {
            isPaused = false;
        } else if (videoRecordEvent instanceof VideoRecordEvent.Status) {
            VideoRecordEvent.Status statusEvent = (VideoRecordEvent.Status) videoRecordEvent;
            androidx.camera.video.AudioStats audioStats = statusEvent.getRecordingStats().getAudioStats();
            if (audioLevelListener != null && audioStats != null) {
                if (isMuted || audioStats.getAudioState() == androidx.camera.video.AudioStats.AUDIO_STATE_DISABLED) {
                    audioLevelListener.onAudioLevel(0f, 0f, -60f);
                } else {
                    double amplitude = audioStats.getAudioAmplitude();
                    float db = -60f;
                    if (amplitude > 0.0005) {
                        db = (float) (20.0 * Math.log10(amplitude));
                        db = Math.max(-60f, Math.min(0f, db));
                    }
                    float normLevel = (float) Math.max(0.0, Math.min(1.0, (db + 50.0) / 50.0));
                    audioLevelListener.onAudioLevel(normLevel, normLevel, db);
                }
            }
        } else if (videoRecordEvent instanceof VideoRecordEvent.Finalize) {
            VideoRecordEvent.Finalize finalizeEvent = (VideoRecordEvent.Finalize) videoRecordEvent;
            if (!finalizeEvent.hasError()) {
                if (currentOutputFile != null) {
                    recordedClips.add(Uri.fromFile(currentOutputFile));
                }
                android.util.Log.d("RecordingController", "Clip finalized. Total clips: " + recordedClips.size() + ", isFinalStop: " + isFinalStop);
            } else {
                android.util.Log.w("RecordingController", "Clip finalized with error: " + finalizeEvent.getError() + ", cause: " + finalizeEvent.getCause());
                if (currentOutputFile != null && currentOutputFile.exists() && currentOutputFile.length() > 0) {
                    recordedClips.add(Uri.fromFile(currentOutputFile));
                }
            }
            recording = null;
            isPaused = false;

            if (isFinalStop) {
                android.util.Log.d("RecordingController", "Final stop. Clips to process: " + recordedClips.size());
                if (recordedClips.size() == 1) {
                    saveSingleClip(recordedClips.get(0), pendingFps);
                } else if (recordedClips.size() > 1) {
                    mergeClips(pendingFps);
                } else {
                    if (callbacks != null) callbacks.onError("No video recorded.");
                }
            } else {
                if (callbacks != null) {
                    callbacks.onSegmentFinalized(recordedClips.size(), false);
                }
            }
        }
    }

    public void pauseRecording() {
        if (recording != null && !isPaused) {
            recording.pause();
            isPaused = true;
        }
    }

    public void resumeRecording() {
        if (recording != null && isPaused) {
            recording.resume();
            isPaused = false;
        }
    }

    public void stopRecording(int currentFps) {
        stopCurrentSegment(currentFps, true);
    }

    public void stopCurrentSegment(int currentFps, boolean isFinal) {
        if (recording != null) {
            isFinalStop = isFinal;
            pendingFps = currentFps;
            recording.stop();
            if (isFinal && callbacks != null) {
                callbacks.onSavingStarted();
                callbacks.onRecordingStopped();
            }
        }
    }

    public void finishSessionImmediately(int currentFps) {
        if (recording != null) {
            isFinalStop = true;
            pendingFps = currentFps;
            recording.stop();
            if (callbacks != null) {
                callbacks.onSavingStarted();
                callbacks.onRecordingStopped();
            }
        } else if (!recordedClips.isEmpty()) {
            isFinalStop = true;
            pendingFps = currentFps;
            if (callbacks != null) {
                callbacks.onSavingStarted();
                callbacks.onRecordingStopped();
            }
            if (recordedClips.size() == 1) {
                saveSingleClip(recordedClips.get(0), currentFps);
            } else {
                mergeClips(currentFps);
            }
        }
    }

    private void saveSingleClip(Uri clipUri, int currentFps) {
        new Thread(() -> {
            try {
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                String prefix = isSlowMotion ? "SLOMO_" : "VID_";
                String fileName = prefix + timestamp + ".mp4";
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
                long nowSeconds = System.currentTimeMillis() / 1000;
                long nowMillis = System.currentTimeMillis();
                values.put(MediaStore.MediaColumns.DATE_ADDED, nowSeconds);
                values.put(MediaStore.MediaColumns.DATE_MODIFIED, nowSeconds);

                File targetFile = null;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ProCameraApp");
                    values.put(MediaStore.Video.VideoColumns.DATE_TAKEN, nowMillis);
                    values.put(MediaStore.Video.Media.IS_PENDING, 1);
                } else {
                    File moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES);
                    File appDir = new File(moviesDir, "ProCameraApp");
                    if (!appDir.exists()) appDir.mkdirs();
                    targetFile = new File(appDir, fileName);
                    values.put(MediaStore.MediaColumns.DATA, targetFile.getAbsolutePath());
                }
                
                File clipFile = new File(clipUri.getPath());
                if (!clipFile.exists() || clipFile.length() == 0) {
                    Log.w("RecordingController", "Clip file is missing or empty: " + clipUri);
                    return;
                }

                ContentResolver contentResolver = context.getContentResolver();
                Uri newUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                if (newUri != null) {
                    boolean remuxSuccess = false;
                    File tempRemuxed = null;
                    if (isSlowMotion && currentFps > 30) {
                        try {
                            tempRemuxed = new File(context.getExternalFilesDir(null), "slomo_" + timestamp + ".mp4");
                            MediaMuxer muxer = new MediaMuxer(tempRemuxed.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                            MediaExtractor extractor = new MediaExtractor();
                            try (FileInputStream fis = new FileInputStream(clipFile)) {
                                extractor.setDataSource(fis.getFD());
                            }
                            
                            try (FileInputStream fis = new FileInputStream(clipFile)) {
                                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                                mmr.setDataSource(fis.getFD());
                                String rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                                if (rot != null) {
                                    muxer.setOrientationHint(Integer.parseInt(rot));
                                }
                                mmr.release();
                            } catch (Exception ignored) {}
                            
                            int videoTrackIndex = -1;
                            for (int i = 0; i < extractor.getTrackCount(); i++) {
                                MediaFormat format = extractor.getTrackFormat(i);
                                String mime = format.getString(MediaFormat.KEY_MIME);
                                if (mime != null && mime.startsWith("video/")) {
                                    extractor.selectTrack(i);
                                    double stretch = (double) currentFps / 30.0;
                                    if (stretch < 1.0) stretch = 1.0;
                                    int playbackFps = Math.max(1, (int) Math.round(30.0 / stretch));
                                    format.setInteger(MediaFormat.KEY_FRAME_RATE, playbackFps);
                                    videoTrackIndex = muxer.addTrack(format);
                                    break;
                                }
                            }
                            
                            if (videoTrackIndex >= 0) {
                                muxer.start();
                                ByteBuffer buffer = ByteBuffer.allocate(BUFFER_SIZE_BYTES);
                                MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
                                double stretch = (double) currentFps / 30.0;
                                if (stretch < 1.0) stretch = 1.0;
                                long frameDeltaUs = Math.round(33333.3333 * stretch);
                                long frameIndex = 0;
                                
                                while (true) {
                                    int sampleSize = extractor.readSampleData(buffer, 0);
                                    if (sampleSize < 0) break;
                                    
                                    long syntheticPts = frameIndex * frameDeltaUs;
                                    frameIndex++;
                                    
                                    bufferInfo.offset = 0;
                                    bufferInfo.size = sampleSize;
                                    bufferInfo.presentationTimeUs = syntheticPts;
                                    bufferInfo.flags = extractor.getSampleFlags();
                                    muxer.writeSampleData(videoTrackIndex, buffer, bufferInfo);
                                    extractor.advance();
                                }
                                muxer.stop();
                                muxer.release();
                                remuxSuccess = (tempRemuxed.exists() && tempRemuxed.length() > 0);
                            }
                            extractor.release();
                        } catch (Exception remuxEx) {
                            Log.e("RecordingController", "Slo-Mo remuxing failed; falling back to original clip", remuxEx);
                            remuxSuccess = false;
                        }
                    }

                    File sourceToTransfer = (remuxSuccess && tempRemuxed != null && tempRemuxed.exists() && tempRemuxed.length() > 0)
                            ? tempRemuxed
                            : clipFile;

                    if (sourceToTransfer.exists() && sourceToTransfer.length() > 0) {
                        try (FileInputStream in = new FileInputStream(sourceToTransfer);
                             FileChannel inChannel = in.getChannel();
                             ParcelFileDescriptor pfd = contentResolver.openFileDescriptor(newUri, "w");
                             FileChannel outChannel = new FileOutputStream(pfd.getFileDescriptor()).getChannel()) {
                            inChannel.transferTo(0, inChannel.size(), outChannel);
                        }
                    }

                    if (tempRemuxed != null && tempRemuxed.exists()) {
                        tempRemuxed.delete();
                    }
                    if (clipFile.exists()) {
                        clipFile.delete();
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ContentValues updateValues = new ContentValues();
                        updateValues.put(MediaStore.Video.Media.IS_PENDING, 0);
                        contentResolver.update(newUri, updateValues, null, null);
                    }

                    try {
                        String realPath = (targetFile != null) ? targetFile.getAbsolutePath() : null;
                        if (realPath == null) {
                            try (Cursor cursor = contentResolver.query(newUri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
                                if (cursor != null && cursor.moveToFirst()) {
                                    realPath = cursor.getString(0);
                                }
                            }
                        }
                        if (realPath != null) {
                            MediaScannerConnection.scanFile(context, new String[]{realPath}, new String[]{"video/mp4"}, null);
                        }
                        Intent mediaScanIntent = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE);
                        mediaScanIntent.setData(newUri);
                        context.sendBroadcast(mediaScanIntent);
                    } catch (Exception ignored) {}
                }
                recordedClips.clear();
                
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callbacks != null) callbacks.onSaveComplete(newUri, currentFps);
                });
            } catch (Exception e) {
                e.printStackTrace();
                recordedClips.clear();
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callbacks != null) callbacks.onError("Failed to save recording: " + e.getMessage());
                });
            }
        }).start();
    }

    private void mergeClips(int currentFps) {
        isMerging = true;
        new Thread(() -> {
            try {
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                String prefix = isSlowMotion ? "SLOMO_" : "VID_";
                String mergedFileName = prefix + timestamp + ".mp4";
                File mergedFile = new File(context.getExternalFilesDir(null), mergedFileName);

                MediaMuxer muxer = new MediaMuxer(mergedFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                
                int videoTrackIndex = -1;
                int audioTrackIndex = -1;
                int sourceVideoTrack = -1;
                int sourceAudioTrack = -1;

                MediaExtractor firstExtractor = new MediaExtractor();
                try (FileInputStream fis = new FileInputStream(recordedClips.get(0).getPath())) {
                    firstExtractor.setDataSource(fis.getFD());
                }
                
                for (int i = 0; i < firstExtractor.getTrackCount(); i++) {
                    MediaFormat format = firstExtractor.getTrackFormat(i);
                    String mime = format.getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("video/")) {
                        sourceVideoTrack = i;
                        if (isSlowMotion && currentFps > 30) {
                            format.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
                        }
                        videoTrackIndex = muxer.addTrack(format);
                    } else if (mime != null && mime.startsWith("audio/") && !isSlowMotion) {
                        sourceAudioTrack = i;
                        audioTrackIndex = muxer.addTrack(format);
                    }
                }
                firstExtractor.release();

                try (FileInputStream fis = new FileInputStream(recordedClips.get(0).getPath())) {
                    MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                    mmr.setDataSource(fis.getFD());
                    String rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                    if (rot != null) {
                        muxer.setOrientationHint(Integer.parseInt(rot));
                    }
                    mmr.release();
                } catch (Exception ignored) {}

                muxer.start();

                long ptsOffsetUs = 0;
                ByteBuffer buffer = ByteBuffer.allocate(BUFFER_SIZE_BYTES);
                MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();

                for (Uri clipUri : recordedClips) {
                    MediaExtractor extractor = new MediaExtractor();
                    try (FileInputStream fis = new FileInputStream(clipUri.getPath())) {
                        extractor.setDataSource(fis.getFD());
                    }

                    long clipMaxPtsUs = 0;

                    for (int i = 0; i < extractor.getTrackCount(); i++) {
                        MediaFormat format = extractor.getTrackFormat(i);
                        String mime = format.getString(MediaFormat.KEY_MIME);
                        boolean isVideo = mime != null && mime.startsWith("video/");
                        boolean isAudio = mime != null && mime.startsWith("audio/");

                        if (!isVideo && !isAudio) continue;
                        if (isAudio && isSlowMotion) continue;

                        int targetTrack = isVideo ? videoTrackIndex : audioTrackIndex;
                        if (targetTrack < 0) continue;

                        extractor.selectTrack(i);
                        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);

                        long firstSampleTimeUs = -1;
                        long lastTrackPtsUs = 0;

                        while (true) {
                            int sampleSize = extractor.readSampleData(buffer, 0);
                            if (sampleSize < 0) break;

                            long sampleTimeUs = extractor.getSampleTime();
                            long finalPts;
                            if (isVideo && isSlowMotion && currentFps > 30) {
                                if (firstSampleTimeUs < 0) {
                                    firstSampleTimeUs = sampleTimeUs;
                                }
                                long relativeTimeUs = sampleTimeUs - firstSampleTimeUs;
                                finalPts = (long) (relativeTimeUs * ((double) currentFps / 30.0));
                                if (finalPts <= lastTrackPtsUs && finalPts > 0) {
                                    finalPts = lastTrackPtsUs + 1000;
                                }
                                lastTrackPtsUs = finalPts;
                            } else {
                                finalPts = sampleTimeUs;
                            }

                            if (finalPts > clipMaxPtsUs) {
                                clipMaxPtsUs = finalPts;
                            }

                            bufferInfo.offset = 0;
                            bufferInfo.size = sampleSize;
                            bufferInfo.presentationTimeUs = ptsOffsetUs + finalPts;
                            bufferInfo.flags = extractor.getSampleFlags();

                            muxer.writeSampleData(targetTrack, buffer, bufferInfo);
                            extractor.advance();
                        }
                        extractor.unselectTrack(i);
                    }
                    extractor.release();
                    ptsOffsetUs += clipMaxPtsUs + VIDEO_FRAME_OFFSET_US;
                }

                muxer.stop();
                muxer.release();

                for (Uri clipUri : recordedClips) {
                    new File(clipUri.getPath()).delete();
                }
                recordedClips.clear();

                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, mergedFileName);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
                long nowSeconds = System.currentTimeMillis() / 1000;
                long nowMillis = System.currentTimeMillis();
                values.put(MediaStore.MediaColumns.DATE_ADDED, nowSeconds);
                values.put(MediaStore.MediaColumns.DATE_MODIFIED, nowSeconds);

                File targetFile = null;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ProCameraApp");
                    values.put(MediaStore.Video.VideoColumns.DATE_TAKEN, nowMillis);
                    values.put(MediaStore.Video.Media.IS_PENDING, 1);
                } else {
                    File moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES);
                    File appDir = new File(moviesDir, "ProCameraApp");
                    if (!appDir.exists()) appDir.mkdirs();
                    targetFile = new File(appDir, mergedFileName);
                    values.put(MediaStore.MediaColumns.DATA, targetFile.getAbsolutePath());
                }

                ContentResolver contentResolver = context.getContentResolver();
                Uri finalUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);

                if (finalUri != null) {
                    try (FileInputStream in = new FileInputStream(mergedFile);
                         FileChannel inChannel = in.getChannel();
                         ParcelFileDescriptor pfd = contentResolver.openFileDescriptor(finalUri, "w");
                         FileChannel outChannel = new FileOutputStream(pfd.getFileDescriptor()).getChannel()) {
                        inChannel.transferTo(0, inChannel.size(), outChannel);
                    }
                    mergedFile.delete();

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ContentValues updateValues = new ContentValues();
                        updateValues.put(MediaStore.Video.Media.IS_PENDING, 0);
                        contentResolver.update(finalUri, updateValues, null, null);
                    }

                    try {
                        String realPath = (targetFile != null) ? targetFile.getAbsolutePath() : null;
                        if (realPath == null) {
                            try (Cursor cursor = contentResolver.query(finalUri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
                                if (cursor != null && cursor.moveToFirst()) {
                                    realPath = cursor.getString(0);
                                }
                            }
                        }
                        if (realPath != null) {
                            MediaScannerConnection.scanFile(context, new String[]{realPath}, new String[]{"video/mp4"}, null);
                        }
                        Intent mediaScanIntent = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE);
                        mediaScanIntent.setData(finalUri);
                        context.sendBroadcast(mediaScanIntent);
                    } catch (Exception ignored) {}
                }

                isMerging = false;
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callbacks != null) callbacks.onMergeComplete(finalUri, currentFps);
                });

            } catch (Exception e) {
                e.printStackTrace();
                isMerging = false;
                fallbackSaveAllClipsIndividually(currentFps);
            }
        }).start();
    }

    private void fallbackSaveAllClipsIndividually(int currentFps) {
        for (Uri clipUri : recordedClips) {
            saveSingleClip(clipUri, currentFps);
        }
        recordedClips.clear();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (callbacks != null) callbacks.onError("Clips saved individually due to merge failure.");
        });
    }

    public Uri getLatestMediaUri() {
        Uri latestUri = null;
        long latestDate = -1;

        String[] projection = {MediaStore.Video.Media._ID, MediaStore.Video.Media.DATE_ADDED};
        String selection;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            selection = MediaStore.Video.Media.RELATIVE_PATH + " LIKE ?";
        } else {
            selection = MediaStore.Video.Media.DATA + " LIKE ?";
        }
        String[] selectionArgs = {"%ProCameraApp%"};
        String sortOrder = MediaStore.Video.Media.DATE_ADDED + " DESC";

        try (android.database.Cursor cursor = context.getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder)) {
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID));
                long date = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED));
                latestUri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                latestDate = date;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        String[] imgProjection = {MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED};
        String imgSelection;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            imgSelection = MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?";
        } else {
            imgSelection = MediaStore.Images.Media.DATA + " LIKE ?";
        }
        try (android.database.Cursor cursor = context.getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                imgProjection,
                imgSelection,
                selectionArgs,
                sortOrder)) {
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID));
                long date = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED));
                if (date > latestDate) {
                    latestUri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return latestUri != null ? latestUri : getGeneralLatestMediaUri();
    }

    private Uri getGeneralLatestMediaUri() {
        Uri latestUri = null;
        long latestDate = -1;
        String sortOrder = MediaStore.MediaColumns.DATE_ADDED + " DESC";

        try (Cursor cursor = context.getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.DATE_ADDED},
                null,
                null,
                sortOrder)) {
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID));
                long date = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED));
                latestUri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                latestDate = date;
            }
        } catch (Exception ignored) {}

        try (Cursor cursor = context.getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED},
                null,
                null,
                sortOrder)) {
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID));
                long date = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED));
                if (date > latestDate) {
                    latestUri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                }
            }
        } catch (Exception ignored) {}

        return latestUri;
    }

    public void savePhotoToGallery(File photoFile, SimpleCallback callback) {
        if (photoFile == null) {
            if (callback != null) callback.onError("File is null");
            return;
        }
        savePhotosToGallery(java.util.Collections.singletonList(photoFile), new MultiPhotoCallback() {
            @Override
            public void onSuccess(List<Uri> uris) {
                if (callback != null) {
                    callback.onSuccess(uris.isEmpty() ? null : uris.get(0));
                }
            }

            @Override
            public void onError(String error) {
                if (callback != null) {
                    callback.onError(error);
                }
            }
        });
    }

    public void savePhotosToGallery(List<File> photoFiles, MultiPhotoCallback callback) {
        new Thread(() -> {
            try {
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                List<Uri> resultUris = new ArrayList<>();
                ContentResolver contentResolver = context.getContentResolver();

                for (File photoFile : photoFiles) {
                    if (photoFile == null || !photoFile.exists()) continue;

                    boolean isDng = photoFile.getName().toLowerCase(Locale.US).endsWith(".dng");
                    String ext = isDng ? ".dng" : ".jpg";
                    String mimeType = isDng ? "image/x-adobe-dng" : "image/jpeg";
                    String fileName = "IMG_" + timestamp + ext;

                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                    values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
                    long nowSeconds = System.currentTimeMillis() / 1000;
                    long nowMillis = System.currentTimeMillis();
                    values.put(MediaStore.MediaColumns.DATE_ADDED, nowSeconds);
                    values.put(MediaStore.MediaColumns.DATE_MODIFIED, nowSeconds);

                    File targetFile = null;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ProCameraApp");
                        values.put(MediaStore.Images.Media.DATE_TAKEN, nowMillis);
                        values.put(MediaStore.Images.Media.IS_PENDING, 1);
                    } else {
                        File picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
                        File appDir = new File(picturesDir, "ProCameraApp");
                        if (!appDir.exists()) appDir.mkdirs();
                        targetFile = new File(appDir, fileName);
                        values.put(MediaStore.MediaColumns.DATA, targetFile.getAbsolutePath());
                    }

                    Uri newUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                    if (newUri != null) {
                        try (FileInputStream in = new FileInputStream(photoFile);
                             FileChannel inChannel = in.getChannel();
                             ParcelFileDescriptor pfd = contentResolver.openFileDescriptor(newUri, "w");
                             FileChannel outChannel = new FileOutputStream(pfd.getFileDescriptor()).getChannel()) {
                            inChannel.transferTo(0, inChannel.size(), outChannel);
                        }
                        photoFile.delete();

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            ContentValues updateValues = new ContentValues();
                            updateValues.put(MediaStore.Images.Media.IS_PENDING, 0);
                            contentResolver.update(newUri, updateValues, null, null);
                        }

                        try {
                            String realPath = (targetFile != null) ? targetFile.getAbsolutePath() : null;
                            if (realPath == null) {
                                try (Cursor cursor = contentResolver.query(newUri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
                                    if (cursor != null && cursor.moveToFirst()) {
                                        realPath = cursor.getString(0);
                                    }
                                }
                            }
                            if (realPath != null) {
                                MediaScannerConnection.scanFile(context, new String[]{realPath}, new String[]{mimeType}, null);
                            }
                            Intent mediaScanIntent = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE);
                            mediaScanIntent.setData(newUri);
                            context.sendBroadcast(mediaScanIntent);
                        } catch (Exception ignored) {}

                        resultUris.add(newUri);
                    }
                }

                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onSuccess(resultUris);
                });
            } catch (Exception e) {
                e.printStackTrace();
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onError(e.getMessage());
                });
            }
        }).start();
    }

    public interface SimpleCallback {
        void onSuccess(Uri uri);
        void onError(String error);
    }

    public interface MultiPhotoCallback {
        void onSuccess(List<Uri> uris);
        void onError(String error);
    }
}
