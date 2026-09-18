package com.harithkeshan.procamera;

import androidx.camera.core.CameraEffect;
import androidx.camera.core.SurfaceProcessor;
import androidx.core.util.Consumer;

import java.util.concurrent.Executor;

/**
 * CameraX CameraEffect wrapper that routes VideoCapture streams through the CinematicSurfaceProcessor.
 */
public class CinematicCameraEffect extends CameraEffect {

    public CinematicCameraEffect(int targets, Executor executor, SurfaceProcessor surfaceProcessor, Consumer<Throwable> errorListener) {
        super(targets, executor, surfaceProcessor, errorListener);
    }
}
