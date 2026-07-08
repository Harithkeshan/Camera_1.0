package com.harithkeshan.procamera;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

public class SensorController {
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private SensorEventListener sensorListener;
    private final GuidelinesOverlayView guidelinesOverlay;
    private final Context context;

    public SensorController(Context context, GuidelinesOverlayView guidelinesOverlay) {
        this.context = context;
        this.guidelinesOverlay = guidelinesOverlay;
    }

    public void startSensorListening() {
        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager == null) return;
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accelerometer == null) return;
        
        sensorListener = new SensorEventListener() {
            @Override
            public void onSensorChanged(SensorEvent event) {
                float ax = event.values[0], ay = event.values[1];
                double angle = Math.toDegrees(Math.atan2(-ax, ay));
                float tilt = 0;
                if (angle >= -45 && angle < 45) tilt = (float) angle;
                else if (angle >= 45 && angle < 135) tilt = (float) (angle - 90);
                else if (angle >= -135 && angle < -45) tilt = (float) (angle + 90);
                else tilt = (float) (angle >= 135 ? angle - 180 : angle + 180);
                guidelinesOverlay.setTiltAngle(tilt);
            }

            @Override
            public void onAccuracyChanged(Sensor sensor, int accuracy) {}
        };
        sensorManager.registerListener(sensorListener, accelerometer, SensorManager.SENSOR_DELAY_UI);
    }

    public void stopSensorListening() {
        if (sensorManager != null && sensorListener != null) {
            sensorManager.unregisterListener(sensorListener);
        }
    }
}

