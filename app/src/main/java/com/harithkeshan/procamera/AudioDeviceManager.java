package com.harithkeshan.procamera;

import android.Manifest;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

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

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothHeadset bluetoothHeadset;
    private BluetoothA2dp bluetoothA2dp;

    public AudioDeviceManager(Context context) {
        this.context = context.getApplicationContext();
        this.audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        setupDeviceCallback();
        initBluetooth();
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

    public void initBluetooth() {
        try {
            BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
            if (bm != null) {
                bluetoothAdapter = bm.getAdapter();
                if (bluetoothAdapter != null) {
                    bluetoothAdapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
                        @Override
                        public void onServiceConnected(int profile, BluetoothProfile proxy) {
                            if (profile == BluetoothProfile.HEADSET) {
                                bluetoothHeadset = (BluetoothHeadset) proxy;
                                Log.d(TAG, "Bluetooth Headset profile connected");
                                if (listener != null) listener.onAudioDevicesChanged();
                            } else if (profile == BluetoothProfile.A2DP) {
                                bluetoothA2dp = (BluetoothA2dp) proxy;
                                Log.d(TAG, "Bluetooth A2DP profile connected");
                                if (listener != null) listener.onAudioDevicesChanged();
                            }
                        }

                        @Override
                        public void onServiceDisconnected(int profile) {
                            if (profile == BluetoothProfile.HEADSET) {
                                bluetoothHeadset = null;
                            } else if (profile == BluetoothProfile.A2DP) {
                                bluetoothA2dp = null;
                            }
                        }
                    }, BluetoothProfile.HEADSET);

                    bluetoothAdapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
                        @Override
                        public void onServiceConnected(int profile, BluetoothProfile proxy) {
                            if (profile == BluetoothProfile.A2DP) {
                                bluetoothA2dp = (BluetoothA2dp) proxy;
                                Log.d(TAG, "Bluetooth A2DP profile connected");
                                if (listener != null) listener.onAudioDevicesChanged();
                            }
                        }

                        @Override
                        public void onServiceDisconnected(int profile) {
                            if (profile == BluetoothProfile.A2DP) {
                                bluetoothA2dp = null;
                            }
                        }
                    }, BluetoothProfile.A2DP);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to initialize Bluetooth profile proxies: " + e.getMessage());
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
                    Log.d(TAG, "Routing to external audio device: " + getConnectedMicDescription());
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

        if (isBluetoothDevice(dev)) {
            String btName = getConnectedBluetoothName();
            if (btName != null && !btName.isEmpty()) {
                return cleanDeviceName(btName);
            }
            CharSequence prodName = dev.getProductName();
            if (prodName != null && !isNumericOrAddress(prodName.toString())) {
                return cleanDeviceName(prodName.toString());
            }
            return "Bluetooth Mic";
        }

        if (isUsbDevice(dev)) {
            CharSequence prodName = dev.getProductName();
            if (prodName != null && !isNumericOrAddress(prodName.toString())) {
                return cleanDeviceName(prodName.toString());
            }
            return "USB / Type-C Mic";
        }

        if (dev.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET) {
            return "Wired Mic (3.5mm)";
        }

        CharSequence prodName = dev.getProductName();
        if (prodName != null && !isNumericOrAddress(prodName.toString())) {
            return cleanDeviceName(prodName.toString());
        }

        return "External Mic";
    }

    private String getConnectedBluetoothName() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                return null;
            }
        }

        try {
            // 1. Try Headset Profile (primary for microphones)
            if (bluetoothHeadset != null) {
                List<BluetoothDevice> devices = bluetoothHeadset.getConnectedDevices();
                if (devices != null && !devices.isEmpty()) {
                    for (BluetoothDevice dev : devices) {
                        String name = getDeviceFriendlyName(dev);
                        if (name != null) return name;
                    }
                }
            }

            // 2. Try A2DP Profile
            if (bluetoothA2dp != null) {
                List<BluetoothDevice> devices = bluetoothA2dp.getConnectedDevices();
                if (devices != null && !devices.isEmpty()) {
                    for (BluetoothDevice dev : devices) {
                        String name = getDeviceFriendlyName(dev);
                        if (name != null) return name;
                    }
                }
            }

            // 3. Fallback to bonded audio devices
            if (bluetoothAdapter != null && bluetoothAdapter.isEnabled()) {
                Set<BluetoothDevice> bonded = bluetoothAdapter.getBondedDevices();
                if (bonded != null) {
                    for (BluetoothDevice dev : bonded) {
                        BluetoothClass bc = dev.getBluetoothClass();
                        if (bc != null) {
                            int devClass = bc.getDeviceClass();
                            if (devClass == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES
                                    || devClass == BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET
                                    || devClass == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE
                                    || devClass == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO) {
                                String name = getDeviceFriendlyName(dev);
                                if (name != null) return name;
                            }
                        }
                    }
                }
            }
        } catch (SecurityException ignored) {
        } catch (Exception e) {
            Log.w(TAG, "Error getting Bluetooth device name: " + e.getMessage());
        }
        return null;
    }

    private String getDeviceFriendlyName(BluetoothDevice device) {
        if (device == null) return null;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                String alias = device.getAlias();
                if (alias != null && !alias.isEmpty() && !isNumericOrAddress(alias)) {
                    return alias;
                }
            }
            String name = device.getName();
            if (name != null && !name.isEmpty() && !isNumericOrAddress(name)) {
                return name;
            }
        } catch (SecurityException ignored) {
        }
        return null;
    }

    public static boolean isNumericOrAddress(String str) {
        if (str == null || str.trim().isEmpty()) return true;
        String trimmed = str.trim();
        // Plain numbers / long integers (e.g. "281474976710656")
        if (trimmed.matches("^\\d+$")) return true;
        // MAC Address (e.g. "00:11:22:33:44:55" or "00-11-22-33-44-55")
        if (trimmed.matches("^([0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})$")) return true;
        // Hexadecimal string without spaces (e.g. "001122334455AABB" or "0x1234abcd")
        if (trimmed.matches("^(0x)?[0-9A-Fa-f]{8,}$") && !trimmed.matches(".*[g-zG-Z ].*")) return true;
        return false;
    }

    private String cleanDeviceName(String name) {
        if (name == null) return "External Mic";
        String trimmed = name.trim();
        if (trimmed.length() > 18) {
            return trimmed.substring(0, 15) + "...";
        }
        return trimmed;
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
        if (bluetoothAdapter != null) {
            try {
                if (bluetoothHeadset != null) {
                    bluetoothAdapter.closeProfileProxy(BluetoothProfile.HEADSET, bluetoothHeadset);
                    bluetoothHeadset = null;
                }
                if (bluetoothA2dp != null) {
                    bluetoothAdapter.closeProfileProxy(BluetoothProfile.A2DP, bluetoothA2dp);
                    bluetoothA2dp = null;
                }
            } catch (Exception ignored) {}
        }
    }
}
