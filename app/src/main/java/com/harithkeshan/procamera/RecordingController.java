package com.harithkeshan.procamera;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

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
    }

    private static final int BUFFER_SIZE_BYTES = 1024 * 1024;
    private static final long VIDEO_FRAME_OFFSET_US = 33333;
    private static final long AUDIO_FRAME_OFFSET_US = 23220;
    private static final int SAVE_DELAY_MS = 800;

    private final Context context;
    private final Callbacks callbacks;
    private final Handler timerHandler;

    private VideoCapture<Recorder> videoCapture;
    private Recording recording = null;
    private final List<Uri> recordedClips = new ArrayList<>();
    private boolean isMerging = false;

    public RecordingController(Context context, Callbacks callbacks) {
        this.context = context;
        this.callbacks = callbacks;
        this.timerHandler = new Handler(Looper.getMainLooper());
    }

    public void setVideoCapture(VideoCapture<Recorder> videoCapture) {
        this.videoCapture = videoCapture;
    }

    public boolean isRecording() {
        return recording != null;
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

    public void startRecording() {
        if (videoCapture == null) return;
        isFinalStop = false; // reset for new segment

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String fileName = "clip_" + recordedClips.size() + "_" + timestamp + ".mp4";
        File tempFile = new File(context.getExternalFilesDir(null), fileName);
        FileOutputOptions fileOutputOptions = new FileOutputOptions.Builder(tempFile).build();

        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;

        recording = videoCapture.getOutput()
                .prepareRecording(context, fileOutputOptions)
                .withAudioEnabled()
                .start(ContextCompat.getMainExecutor(context), videoRecordEvent -> {
                    if (videoRecordEvent instanceof VideoRecordEvent.Start) {
                        if (callbacks != null) callbacks.onRecordingStarted();
                    } else if (videoRecordEvent instanceof VideoRecordEvent.Finalize) {
                        VideoRecordEvent.Finalize finalizeEvent = (VideoRecordEvent.Finalize) videoRecordEvent;
                        if (!finalizeEvent.hasError()) {
                            recordedClips.add(Uri.fromFile(tempFile));
                            android.util.Log.d("RecordingController", "Clip finalized. Total clips: " + recordedClips.size() + ", isFinalStop: " + isFinalStop);
                        }
                        recording = null;

                        // Only save/merge if this was the FINAL stop, not a camera-switch
                        if (isFinalStop) {
                            android.util.Log.d("RecordingController", "Final stop. Clips to process: " + recordedClips.size());
                            if (recordedClips.size() == 1) {
                                saveSingleClip(recordedClips.get(0), pendingFps);
                            } else if (recordedClips.size() > 1) {
                                mergeClips(pendingFps);
                            }
                        }
                    }
                });
    }

    public void stopRecording(int currentFps) {
        stopCurrentSegment(currentFps, true);
    }

    /**
     * Stops the current recording segment.
     * @param currentFps current fps setting
     * @param isFinal true if this is the user's final stop; false if switching cameras
     */
    public void stopCurrentSegment(int currentFps, boolean isFinal) {
        if (recording != null) {
            isFinalStop = isFinal;
            pendingFps = currentFps;
            recording.stop();
            // recording = null; <-- do NOT null it here; the Finalize callback will do it
            if (isFinal && callbacks != null) {
                callbacks.onSavingStarted();
                callbacks.onRecordingStopped();
            } else if (!isFinal && callbacks != null) {
                // Do not call onRecordingStopped() so the UI timer and record button state are maintained
            }
        }
    }

    private void saveSingleClip(Uri clipUri, int currentFps) {
        new Thread(() -> {
            try {
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, "VID_" + timestamp + ".mp4");
                values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ProCameraApp");
                
                ContentResolver contentResolver = context.getContentResolver();
                Uri newUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                if (newUri != null) {
                    try (FileInputStream in = new FileInputStream(clipUri.getPath());
                         FileChannel inChannel = in.getChannel();
                         ParcelFileDescriptor pfd = contentResolver.openFileDescriptor(newUri, "w");
                         FileChannel outChannel = new FileOutputStream(pfd.getFileDescriptor()).getChannel()) {
                        inChannel.transferTo(0, inChannel.size(), outChannel);
                    }
                    new File(clipUri.getPath()).delete();
                }
                recordedClips.clear();
                
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callbacks != null) callbacks.onSaveComplete(newUri, currentFps);
                });
            } catch (Exception e) {
                e.printStackTrace();
                recordedClips.clear();
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callbacks != null) callbacks.onError("Error saving clip");
                });
            }
        }).start();
    }

    private void mergeClips(int currentFps) {
        isMerging = true;

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String outputPath = context.getExternalFilesDir(null).getAbsolutePath() + "/VID_" + timestamp + ".mp4";

        // Build the argument list as a proper String[] so paths with spaces/special chars work.
        // EpMedia's execCmd(String cmd, ...) splits on spaces, so we must use the array overload.
        List<String> args = new ArrayList<>();

        // Input files
        for (Uri clipUri : recordedClips) {
            String path = clipUri.getPath();
            if (path == null) continue;
            args.add("-i");
            args.add(path);
        }

        // filter_complex: scale all inputs to 1080x1920 (portrait), concat
        StringBuilder fc = new StringBuilder();
        for (int i = 0; i < recordedClips.size(); i++) {
            fc.append("[").append(i).append(":v]scale=1080:1920:force_original_aspect_ratio=decrease,pad=1080:1920:(ow-iw)/2:(oh-ih)/2,setsar=1[v").append(i).append("];");
        }
        for (int i = 0; i < recordedClips.size(); i++) {
            fc.append("[v").append(i).append("][").append(i).append(":a]");
        }
        fc.append("concat=n=").append(recordedClips.size()).append(":v=1:a=1[v][a]");

        args.add("-filter_complex");
        args.add(fc.toString());
        args.add("-map"); args.add("[v]");
        args.add("-map"); args.add("[a]");
        args.add("-c:v"); args.add("libx264");
        args.add("-crf"); args.add("23");
        args.add("-preset"); args.add("ultrafast");
        args.add("-c:a"); args.add("aac");
        args.add("-b:a"); args.add("128k");
        args.add("-y");
        args.add(outputPath);

        // Prepend "ffmpeg" as EpMedia's internal FFmpegCmd.exec expects it as the first token
        args.add(0, "ffmpeg");
        final String[] cmdArray = args.toArray(new String[0]);
        android.util.Log.d("FFmpeg", "EpMedia FFmpegCmd.exec args: " + args.toString());

        new Handler(Looper.getMainLooper()).post(() ->
            android.widget.Toast.makeText(context, "Merging clips...", android.widget.Toast.LENGTH_SHORT).show()
        );

        // Bypass EpEditor.execCmd(String) which splits on spaces and breaks paths.
        // Call the underlying FFmpegCmd.exec directly with a proper token array.
        Jni.FFmpegCmd.exec(cmdArray, 0, new VideoHandle.OnEditorListener() {
            @Override
            public void onSuccess() {
                try {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME, "VID_" + timestamp + ".mp4");
                    values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ProCameraApp");

                    ContentResolver contentResolver = context.getContentResolver();
                    Uri finalUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);

                    if (finalUri != null) {
                        try (FileInputStream in = new FileInputStream(outputPath);
                             FileChannel inChannel = in.getChannel();
                             ParcelFileDescriptor pfd = contentResolver.openFileDescriptor(finalUri, "w");
                             FileChannel outChannel = new FileOutputStream(pfd.getFileDescriptor()).getChannel()) {
                            inChannel.transferTo(0, inChannel.size(), outChannel);
                        }
                        new File(outputPath).delete();
                    }

                    for (Uri clipUri : recordedClips) {
                        new File(clipUri.getPath()).delete();
                    }
                    recordedClips.clear();
                    isMerging = false;

                    new Handler(Looper.getMainLooper()).post(() -> {
                        if (callbacks != null) callbacks.onMergeComplete(finalUri, currentFps);
                    });
                } catch (Exception e) {
                    android.util.Log.e("FFmpeg", "Failed saving merged file", e);
                    fallbackSaveIndividual(currentFps);
                }
            }

            @Override
            public void onFailure() {
                android.util.Log.e("FFmpeg", "EpMedia merge failed");
                fallbackSaveIndividual(currentFps);
            }

            @Override
            public void onProgress(float progress) {
                // no-op
            }
        });
    }

    private void fallbackSaveIndividual(int currentFps) {
        new Handler(Looper.getMainLooper()).post(() -> {
            android.widget.Toast.makeText(context, "Merge failed. Saving clips individually.", android.widget.Toast.LENGTH_LONG).show();
        });
        
        for (Uri clipUri : recordedClips) {
            saveSingleClip(clipUri, currentFps);
        }
        isMerging = false;
        recordedClips.clear();
        
        new Handler(Looper.getMainLooper()).post(() -> {
            if (callbacks != null) callbacks.onError("Clips saved individually due to merge failure.");
        });
    }

    public Uri getLatestMediaUri() {
        Uri latestUri = null;
        long latestDate = -1;

        // Query Videos
        String[] projection = {MediaStore.Video.Media._ID, MediaStore.Video.Media.DATE_ADDED};
        String selection = MediaStore.Video.Media.RELATIVE_PATH + " LIKE ?";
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

        // Query Images
        String[] imgProjection = {MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED};
        String imgSelection = MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?";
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

        return latestUri;
    }

    public void savePhotoToGallery(File photoFile, SimpleCallback callback) {
        new Thread(() -> {
            try {
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, "IMG_" + timestamp + ".jpg");
                values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ProCameraApp");

                ContentResolver contentResolver = context.getContentResolver();
                Uri newUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (newUri != null) {
                    try (FileInputStream in = new FileInputStream(photoFile);
                         FileChannel inChannel = in.getChannel();
                         ParcelFileDescriptor pfd = contentResolver.openFileDescriptor(newUri, "w");
                         FileChannel outChannel = new FileOutputStream(pfd.getFileDescriptor()).getChannel()) {
                        inChannel.transferTo(0, inChannel.size(), outChannel);
                    }
                    photoFile.delete();
                }

                new Handler(Looper.getMainLooper()).post(() -> {
                    if (callback != null) callback.onSuccess(newUri);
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
}

