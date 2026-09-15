package com.harithkeshan.procamera;

import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

public class AudioDeviceManager {

    private static final String TAG = "AudioDeviceManager";

    public enum AudioInputMode {
        INTERNAL,
        EXTERNAL_BT,
        MUTE
    }

    public interface OnAudioDeviceChangeListener {
        void onAudioDevicesChanged();
    }

    private final Context context;
    private final AudioManager audioManager;
    private AudioInputMode currentMode = AudioInputMode.INTERNAL;
    private OnAudioDeviceChangeListener listener;
    private AudioDeviceCallback deviceCallback;

    public AudioDeviceManager(Context context) {
        this.context = context.getApplicationContext();
        this.audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        setupDeviceCallback();
    }

    public void setOnAudioDeviceChangeListener(OnAudioDeviceChangeListener listener) {
        this.listener = listener;
    }

    private void setupDeviceCallback() {
        deviceCallback = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                super.onAudioDevicesAdded(addedDevices);
                Log.d(TAG, "Audio devices added, re-evaluating routing.");
                applyCurrentRouting();
                if (listener != null) listener.onAudioDevicesChanged();
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                super.onAudioDevicesRemoved(removedDevices);
                Log.d(TAG, "Audio devices removed, re-evaluating routing.");
                applyCurrentRouting();
                if (listener != null) listener.onAudioDevicesChanged();
            }
        };

        if (audioManager != null) {
            audioManager.registerAudioDeviceCallback(deviceCallback, null);
        }
    }

    public void setAudioMode(AudioInputMode mode) {
        this.currentMode = mode;
        applyCurrentRouting();
    }

    public AudioInputMode getAudioMode() {
        return currentMode;
    }

    public boolean isMuted() {
        return currentMode == AudioInputMode.MUTE;
    }

    public void applyCurrentRouting() {
        if (audioManager == null) return;

        try {
            if (currentMode == AudioInputMode.EXTERNAL_BT) {
                AudioDeviceInfo externalDevice = findExternalInputDevice();
                if (externalDevice != null) {
                    Log.d(TAG, "Routing to external audio device: " + externalDevice.getProductName());
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        boolean success = audioManager.setCommunicationDevice(externalDevice);
                        Log.d(TAG, "setCommunicationDevice success: " + success);
                    } else if (isBluetoothDevice(externalDevice)) {
                        audioManager.startBluetoothSco();
                        audioManager.setBluetoothScoOn(true);
                    }
                } else {
                    Log.d(TAG, "No external device found to route to, using default.");
                    clearRouting();
                }
            } else {
                clearRouting();
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to apply audio routing: " + e.getMessage());
        }
    }

    private void clearRouting() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice();
            }
            if (audioManager.isBluetoothScoOn()) {
                audioManager.stopBluetoothSco();
                audioManager.setBluetoothScoOn(false);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to clear audio routing: " + e.getMessage());
        }
    }

    public boolean isExternalMicConnected() {
        return findExternalInputDevice() != null;
    }

    public String getConnectedMicDescription() {
        AudioDeviceInfo dev = findExternalInputDevice();
        if (dev == null) return "No Ext Mic";
        CharSequence name = dev.getProductName();
        if (name != null && name.length() > 0) {
            return name.toString();
        }
        if (isUsbDevice(dev)) return "USB / Type-C Mic";
        if (isBluetoothDevice(dev)) return "Bluetooth Mic";
        if (dev.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET) return "Wired Mic (3.5mm)";
        return "External Mic";
    }

    public List<AudioDeviceInfo> getAvailableInputDevices() {
        List<AudioDeviceInfo> list = new ArrayList<>();
        if (audioManager == null) return list;

        AudioDeviceInfo[] devices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS);
        if (devices != null) {
            for (AudioDeviceInfo dev : devices) {
                list.add(dev);
            }
        }
        return list;
    }

    private AudioDeviceInfo findExternalInputDevice() {
        if (audioManager == null) return null;

        // On Android 12+, prefer getAvailableCommunicationDevices()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            List<AudioDeviceInfo> commDevices = audioManager.getAvailableCommunicationDevices();
            for (AudioDeviceInfo dev : commDevices) {
                if (isUsbDevice(dev) || isBluetoothDevice(dev) || dev.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET) {
                    return dev;
                }
            }
        }

        AudioDeviceInfo[] devices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS);
        if (devices != null) {
            for (AudioDeviceInfo dev : devices) {
                if (isUsbDevice(dev) || isBluetoothDevice(dev) || dev.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET) {
                    return dev;
                }
            }
        }
        return null;
    }

    private boolean isUsbDevice(AudioDeviceInfo dev) {
        int type = dev.getType();
        return type == AudioDeviceInfo.TYPE_USB_DEVICE
                || type == AudioDeviceInfo.TYPE_USB_HEADSET;
    }

    private boolean isBluetoothDevice(AudioDeviceInfo dev) {
        int type = dev.getType();
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) return true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (type == AudioDeviceInfo.TYPE_BLE_HEADSET) return true;
        }
        return false;
    }

    public void release() {
        clearRouting();
        if (audioManager != null && deviceCallback != null) {
            try {
                audioManager.unregisterAudioDeviceCallback(deviceCallback);
            } catch (Exception ignored) {}
        }
    }
}
