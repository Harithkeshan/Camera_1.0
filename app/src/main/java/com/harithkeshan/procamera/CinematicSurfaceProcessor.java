package com.harithkeshan.procamera;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.util.Size;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.camera.core.ProcessingException;
import androidx.camera.core.SurfaceOutput;
import androidx.camera.core.SurfaceProcessor;
import androidx.camera.core.SurfaceRequest;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.concurrent.Executor;

/**
 * Real-Time GPU OpenGL ES SurfaceProcessor for Cinema Mode.
 * Intercepts the camera video stream and renders the AI neural bokeh blur
 * directly into the MediaCodec recording surface in real time.
 */
public class CinematicSurfaceProcessor implements SurfaceProcessor {

    private static final String TAG = "CinematicSurfaceProc";

    private final HandlerThread glThread;
    private final Handler glHandler;
    private final Executor glExecutor;

    private EGLDisplay eglDisplay = EGL14.EGL_NO_DISPLAY;
    private EGLContext eglContext = EGL14.EGL_NO_CONTEXT;
    private EGLConfig eglConfig;
    private EGLSurface eglPbufferSurface = EGL14.EGL_NO_SURFACE;
    private EGLSurface eglRecordSurface = EGL14.EGL_NO_SURFACE;

    private int oesTexId = 0;
    private int maskTexId = 0;
    private SurfaceTexture inputSurfaceTexture;
    private Surface inputSurface;
    private SurfaceOutput currentOutput;
    private Size outputSize;

    private int passThroughProgram = 0;
    private int bokehProgram = 0;

    private FloatBuffer quadCoordsBuffer;
    private FloatBuffer quadTexCoordsBuffer;

    private final float[] texMatrix = new float[16];
    private final float[] glTransformMatrix = new float[16];

    private volatile CinematicBokehProcessor.Aperture currentAperture = CinematicBokehProcessor.Aperture.OFF;
    private volatile boolean isFrontCamera = false;
    private volatile boolean hasNewMask = false;
    private ByteBuffer pendingMaskBuffer;
    private int pendingMaskW = 0;
    private int pendingMaskH = 0;

    private static final String VERTEX_SHADER =
            "attribute vec4 aPosition;\n" +
            "attribute vec4 aTexCoord;\n" +
            "uniform mat4 uTexMatrix;\n" +
            "varying vec2 vTexCoord;\n" +
            "void main() {\n" +
            "    gl_Position = aPosition;\n" +
            "    vTexCoord = (uTexMatrix * aTexCoord).xy;\n" +
            "}\n";

    private static final String PASSTHROUGH_FRAGMENT_SHADER =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "varying vec2 vTexCoord;\n" +
            "uniform samplerExternalOES uCameraTex;\n" +
            "void main() {\n" +
            "    gl_FragColor = texture2D(uCameraTex, vTexCoord);\n" +
            "}\n";

    private static final String BOKEH_FRAGMENT_SHADER =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "varying vec2 vTexCoord;\n" +
            "uniform samplerExternalOES uCameraTex;\n" +
            "uniform sampler2D uMaskTex;\n" +
            "uniform vec2 uBlurStep;\n" +
            "uniform int uBlurFactor;\n" +
            "uniform int uIsFrontCamera;\n" +
            "void main() {\n" +
            "    vec2 mCoord = vTexCoord;\n" +
            "    if (uIsFrontCamera == 1) {\n" +
            "        mCoord.x = 1.0 - mCoord.x;\n" +
            "    }\n" +
            "    float conf = texture2D(uMaskTex, mCoord).r;\n" +
            "    float norm = clamp((conf - 0.22) / 0.60, 0.0, 1.0);\n" +
            "    float subjectWeight = norm * norm * (3.0 - 2.0 * norm);\n" +
            "    float bgWeight = 1.0 - subjectWeight;\n" +
            "    vec4 sharp = texture2D(uCameraTex, vTexCoord);\n" +
            "    if (bgWeight < 0.04) {\n" +
            "        gl_FragColor = sharp;\n" +
            "    } else {\n" +
            "        vec2 s = uBlurStep;\n" +
            "        vec4 sum = sharp * 0.22;\n" +
            "        sum += texture2D(uCameraTex, vTexCoord + vec2( s.x,  0.0)) * 0.13;\n" +
            "        sum += texture2D(uCameraTex, vTexCoord + vec2(-s.x,  0.0)) * 0.13;\n" +
            "        sum += texture2D(uCameraTex, vTexCoord + vec2( 0.0,  s.y)) * 0.13;\n" +
            "        sum += texture2D(uCameraTex, vTexCoord + vec2( 0.0, -s.y)) * 0.13;\n" +
            "        sum += texture2D(uCameraTex, vTexCoord + vec2( s.x,  s.y) * 0.707) * 0.065;\n" +
            "        sum += texture2D(uCameraTex, vTexCoord + vec2(-s.x,  s.y) * 0.707) * 0.065;\n" +
            "        sum += texture2D(uCameraTex, vTexCoord + vec2( s.x, -s.y) * 0.707) * 0.065;\n" +
            "        sum += texture2D(uCameraTex, vTexCoord + vec2(-s.x, -s.y) * 0.707) * 0.065;\n" +
            "        if (uBlurFactor >= 6) {\n" +
            "            vec2 s2 = s * 1.8;\n" +
            "            sum += texture2D(uCameraTex, vTexCoord + vec2( s2.x,  0.0)) * 0.08;\n" +
            "            sum += texture2D(uCameraTex, vTexCoord + vec2(-s2.x,  0.0)) * 0.08;\n" +
            "            sum += texture2D(uCameraTex, vTexCoord + vec2( 0.0,  s2.y)) * 0.08;\n" +
            "            sum += texture2D(uCameraTex, vTexCoord + vec2( 0.0, -s2.y)) * 0.08;\n" +
            "            sum = sum / 1.32;\n" +
            "        }\n" +
            "        gl_FragColor = mix(sharp, sum, bgWeight);\n" +
            "    }\n" +
            "}\n";

    public CinematicSurfaceProcessor() {
        this.glThread = new HandlerThread("CinematicGLThread");
        this.glThread.start();
        this.glHandler = new Handler(glThread.getLooper());
        this.glExecutor = glHandler::post;

        glHandler.post(this::initGl);
    }

    public Executor getGlExecutor() {
        return glExecutor;
    }

    public void setAperture(CinematicBokehProcessor.Aperture aperture) {
        this.currentAperture = aperture != null ? aperture : CinematicBokehProcessor.Aperture.OFF;
    }

    public void setFrontCamera(boolean frontCamera) {
        this.isFrontCamera = frontCamera;
    }

    public void updateMask(ByteBuffer maskBuffer, int maskW, int maskH, boolean frontCamera) {
        this.pendingMaskBuffer = maskBuffer;
        this.pendingMaskW = maskW;
        this.pendingMaskH = maskH;
        this.isFrontCamera = frontCamera;
        this.hasNewMask = true;
    }

    private void initGl() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        EGL14.eglInitialize(eglDisplay, version, 0, version, 1);

        int[] configAttribs = {
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142 /* EGL_RECORDABLE_ANDROID */, 1,
                EGL14.EGL_NONE
        };

        EGLConfig[] configs = new EGLConfig[1];
        int[] numConfigs = new int[1];
        EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0);
        eglConfig = configs[0];

        int[] contextAttribs = {
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
        };
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, contextAttribs, 0);

        int[] pbufferAttribs = {
                EGL14.EGL_WIDTH, 1,
                EGL14.EGL_HEIGHT, 1,
                EGL14.EGL_NONE
        };
        eglPbufferSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, pbufferAttribs, 0);
        EGL14.eglMakeCurrent(eglDisplay, eglPbufferSurface, eglPbufferSurface, eglContext);

        quadCoordsBuffer = OpenGlUtils.createFloatBuffer(OpenGlUtils.FULL_QUAD_COORDS);
        quadTexCoordsBuffer = OpenGlUtils.createFloatBuffer(OpenGlUtils.FULL_QUAD_TEX_COORDS);

        passThroughProgram = OpenGlUtils.createProgram(VERTEX_SHADER, PASSTHROUGH_FRAGMENT_SHADER);
        bokehProgram = OpenGlUtils.createProgram(VERTEX_SHADER, BOKEH_FRAGMENT_SHADER);

        oesTexId = OpenGlUtils.createOESTexture();
        maskTexId = OpenGlUtils.create2DTexture();
    }

    @Override
    public void onInputSurface(@NonNull SurfaceRequest request) throws ProcessingException {
        glHandler.post(() -> {
            if (inputSurfaceTexture != null) {
                inputSurfaceTexture.release();
            }
            if (inputSurface != null) {
                inputSurface.release();
            }

            inputSurfaceTexture = new SurfaceTexture(oesTexId);
            Size size = request.getResolution();
            inputSurfaceTexture.setDefaultBufferSize(size.getWidth(), size.getHeight());
            inputSurface = new Surface(inputSurfaceTexture);

            request.provideSurface(inputSurface, glExecutor, result -> {
                glHandler.post(() -> {
                    if (inputSurfaceTexture != null) {
                        inputSurfaceTexture.release();
                        inputSurfaceTexture = null;
                    }
                    if (inputSurface != null) {
                        inputSurface.release();
                        inputSurface = null;
                    }
                });
            });

            inputSurfaceTexture.setOnFrameAvailableListener(st -> drawFrame(), glHandler);
        });
    }

    @Override
    public void onOutputSurface(@NonNull SurfaceOutput output) throws ProcessingException {
        glHandler.post(() -> {
            this.currentOutput = output;
            this.outputSize = output.getSize();

            Surface surface = output.getSurface(glExecutor, event -> {
                glHandler.post(() -> {
                    if (eglRecordSurface != EGL14.EGL_NO_SURFACE) {
                        EGL14.eglMakeCurrent(eglDisplay, eglPbufferSurface, eglPbufferSurface, eglContext);
                        EGL14.eglDestroySurface(eglDisplay, eglRecordSurface);
                        eglRecordSurface = EGL14.EGL_NO_SURFACE;
                    }
                    if (currentOutput != null) {
                        currentOutput.close();
                        currentOutput = null;
                    }
                });
            });

            if (eglRecordSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, eglPbufferSurface, eglPbufferSurface, eglContext);
                EGL14.eglDestroySurface(eglDisplay, eglRecordSurface);
                eglRecordSurface = EGL14.EGL_NO_SURFACE;
            }

            int[] surfaceAttribs = { EGL14.EGL_NONE };
            eglRecordSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, surfaceAttribs, 0);
        });
    }

    private void drawFrame() {
        if (inputSurfaceTexture == null || eglRecordSurface == EGL14.EGL_NO_SURFACE || currentOutput == null) {
            return;
        }

        try {
            inputSurfaceTexture.updateTexImage();
            inputSurfaceTexture.getTransformMatrix(texMatrix);
            currentOutput.updateTransformMatrix(glTransformMatrix, texMatrix);

            EGL14.eglMakeCurrent(eglDisplay, eglRecordSurface, eglRecordSurface, eglContext);
            GLES20.glViewport(0, 0, outputSize.getWidth(), outputSize.getHeight());

            boolean isBokehActive = (currentAperture != CinematicBokehProcessor.Aperture.OFF);

            // Upload pending neural mask if available
            if (hasNewMask && pendingMaskBuffer != null && pendingMaskW > 0 && pendingMaskH > 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTexId);
                GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE,
                        pendingMaskW, pendingMaskH, 0, GLES20.GL_LUMINANCE,
                        GLES20.GL_UNSIGNED_BYTE, pendingMaskBuffer);
                hasNewMask = false;
            }

            int program = isBokehActive ? bokehProgram : passThroughProgram;
            GLES20.glUseProgram(program);

            int aPosition = GLES20.glGetAttribLocation(program, "aPosition");
            int aTexCoord = GLES20.glGetAttribLocation(program, "aTexCoord");
            int uTexMatrix = GLES20.glGetUniformLocation(program, "uTexMatrix");
            int uCameraTex = GLES20.glGetUniformLocation(program, "uCameraTex");

            GLES20.glEnableVertexAttribArray(aPosition);
            GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quadCoordsBuffer);

            GLES20.glEnableVertexAttribArray(aTexCoord);
            GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, quadTexCoordsBuffer);

            GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, glTransformMatrix, 0);

            // Bind Camera OES Texture
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId);
            GLES20.glUniform1i(uCameraTex, 0);

            if (isBokehActive) {
                int uMaskTex = GLES20.glGetUniformLocation(program, "uMaskTex");
                int uBlurStep = GLES20.glGetUniformLocation(program, "uBlurStep");
                int uBlurFactor = GLES20.glGetUniformLocation(program, "uBlurFactor");
                int uIsFront = GLES20.glGetUniformLocation(program, "uIsFrontCamera");

                GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTexId);
                GLES20.glUniform1i(uMaskTex, 1);

                float stepX = (float) currentAperture.downscaleFactor / (float) outputSize.getWidth();
                float stepY = (float) currentAperture.downscaleFactor / (float) outputSize.getHeight();
                GLES20.glUniform2f(uBlurStep, stepX, stepY);
                GLES20.glUniform1i(uBlurFactor, currentAperture.downscaleFactor);
                GLES20.glUniform1i(uIsFront, isFrontCamera ? 1 : 0);
            }

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

            GLES20.glDisableVertexAttribArray(aPosition);
            GLES20.glDisableVertexAttribArray(aTexCoord);

            // Synchronize audio/video presentation timestamp for MediaCodec
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglRecordSurface, inputSurfaceTexture.getTimestamp());
            EGL14.eglSwapBuffers(eglDisplay, eglRecordSurface);

        } catch (Exception e) {
            Log.e(TAG, "Error drawing frame: " + e.getMessage());
        }
    }

    public void release() {
        glHandler.post(() -> {
            if (eglRecordSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglRecordSurface);
                eglRecordSurface = EGL14.EGL_NO_SURFACE;
            }
            if (eglPbufferSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglPbufferSurface);
                eglPbufferSurface = EGL14.EGL_NO_SURFACE;
            }
            if (passThroughProgram != 0) {
                GLES20.glDeleteProgram(passThroughProgram);
                passThroughProgram = 0;
            }
            if (bokehProgram != 0) {
                GLES20.glDeleteProgram(bokehProgram);
                bokehProgram = 0;
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext);
                eglContext = EGL14.EGL_NO_CONTEXT;
            }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglTerminate(eglDisplay);
                eglDisplay = EGL14.EGL_NO_DISPLAY;
            }
            glThread.quitSafely();
        });
    }
}
