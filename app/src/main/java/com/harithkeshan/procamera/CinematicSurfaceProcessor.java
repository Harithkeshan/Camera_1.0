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
import androidx.camera.core.CameraEffect;
import androidx.camera.core.ProcessingException;
import androidx.camera.core.SurfaceOutput;
import androidx.camera.core.SurfaceProcessor;
import androidx.camera.core.SurfaceRequest;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Real-Time GPU OpenGL ES SurfaceProcessor for Cinema, Video, and Pro Camera Modes.
 * Intercepts camera streams to render professional 3D LUT color grading (trilinear
 * strip sampling) and AI neural bokeh blur directly into both Preview and MediaCodec
 * recording surfaces simultaneously.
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

    private int oesTexId = 0;
    private int maskTexId = 0;
    private int lutTexId = 0;

    private SurfaceTexture inputSurfaceTexture;
    private Surface inputSurface;

    private static class OutputTarget {
        final SurfaceOutput surfaceOutput;
        final int targetType;
        final Size size;
        EGLSurface eglSurface;

        OutputTarget(SurfaceOutput surfaceOutput, int targetType, Size size, EGLSurface eglSurface) {
            this.surfaceOutput = surfaceOutput;
            this.targetType = targetType;
            this.size = size;
            this.eglSurface = eglSurface;
        }
    }

    private final List<OutputTarget> outputTargets = new ArrayList<>();

    private int passThroughProgram = 0;
    private int bokehProgram = 0;

    private FloatBuffer quadCoordsBuffer;
    private FloatBuffer quadTexCoordsBuffer;

    private final float[] texMatrix = new float[16];
    private final float[] glTransformMatrix = new float[16];

    // Cinematic Bokeh Parameters
    private volatile CinematicBokehProcessor.Aperture currentAperture = CinematicBokehProcessor.Aperture.OFF;
    private volatile boolean isFrontCamera = false;
    private volatile boolean hasNewMask = false;
    private ByteBuffer pendingMaskBuffer;
    private int pendingMaskW = 0;
    private int pendingMaskH = 0;

    // 3D LUT Color Grading Parameters
    private volatile LutCubeParser.LutData activeLutData = null;
    private volatile float activeLutIntensity = 1.0f;
    private volatile boolean hasNewLut = false;
    private int currentLoadedLutSize = 0;

    private static final String VERTEX_SHADER =
            "attribute vec4 aPosition;\n" +
            "attribute vec4 aTexCoord;\n" +
            "uniform mat4 uTexMatrix;\n" +
            "varying vec2 vTexCoord;\n" +
            "void main() {\n" +
            "    gl_Position = aPosition;\n" +
            "    vTexCoord = (uTexMatrix * aTexCoord).xy;\n" +
            "}\n";

    private static final String COMMON_LUT_FUNCTION =
            "vec3 sampleLut(sampler2D lut, vec3 color, float lutSize) {\n" +
            "    float sliceSize = 1.0 / lutSize;\n" +
            "    float slicePixelSize = sliceSize / lutSize;\n" +
            "    float sliceInnerSize = slicePixelSize * (lutSize - 1.0);\n" +
            "    float blue = clamp(color.b, 0.0, 1.0) * (lutSize - 1.0);\n" +
            "    float zSlice0 = floor(blue);\n" +
            "    float zSlice1 = min(zSlice0 + 1.0, lutSize - 1.0);\n" +
            "    float xOffset = 0.5 * slicePixelSize;\n" +
            "    float yOffset = 0.5 / lutSize;\n" +
            "    vec2 s0 = vec2((zSlice0 * sliceSize) + xOffset + color.r * sliceInnerSize, yOffset + color.g * (1.0 - 1.0 / lutSize));\n" +
            "    vec2 s1 = vec2((zSlice1 * sliceSize) + xOffset + color.r * sliceInnerSize, yOffset + color.g * (1.0 - 1.0 / lutSize));\n" +
            "    vec3 c0 = texture2D(lut, s0).rgb;\n" +
            "    vec3 c1 = texture2D(lut, s1).rgb;\n" +
            "    return mix(c0, c1, fract(blue));\n" +
            "}\n";

    private static final String PASSTHROUGH_FRAGMENT_SHADER =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float;\n" +
            "varying vec2 vTexCoord;\n" +
            "uniform samplerExternalOES uCameraTex;\n" +
            "uniform sampler2D uLutTex;\n" +
            "uniform float uLutSize;\n" +
            "uniform float uLutIntensity;\n" +
            "uniform int uLutEnabled;\n" +
            COMMON_LUT_FUNCTION +
            "void main() {\n" +
            "    vec4 col = texture2D(uCameraTex, vTexCoord);\n" +
            "    if (uLutEnabled == 1 && uLutIntensity > 0.001) {\n" +
            "        vec3 graded = sampleLut(uLutTex, col.rgb, uLutSize);\n" +
            "        col.rgb = mix(col.rgb, graded, uLutIntensity);\n" +
            "    }\n" +
            "    gl_FragColor = col;\n" +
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
            "uniform sampler2D uLutTex;\n" +
            "uniform float uLutSize;\n" +
            "uniform float uLutIntensity;\n" +
            "uniform int uLutEnabled;\n" +
            COMMON_LUT_FUNCTION +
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
            "    vec4 col;\n" +
            "    if (bgWeight < 0.04) {\n" +
            "        col = sharp;\n" +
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
            "        col = mix(sharp, sum, bgWeight);\n" +
            "    }\n" +
            "    if (uLutEnabled == 1 && uLutIntensity > 0.001) {\n" +
            "        vec3 graded = sampleLut(uLutTex, col.rgb, uLutSize);\n" +
            "        col.rgb = mix(col.rgb, graded, uLutIntensity);\n" +
            "    }\n" +
            "    gl_FragColor = col;\n" +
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

    /**
     * Dynamically swaps the 3D LUT color grading profile on the GPU thread without hitching.
     */
    public void setLut(LutCubeParser.LutData lutData, float intensity) {
        glHandler.post(() -> {
            this.activeLutData = lutData;
            this.activeLutIntensity = Math.max(0.0f, Math.min(1.0f, intensity));
            this.hasNewLut = (lutData != null);
        });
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
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT,
                0x3142 /* EGL_RECORDABLE_ANDROID */, 1,
                EGL14.EGL_NONE
        };

        EGLConfig[] configs = new EGLConfig[1];
        int[] numConfigs = new int[1];
        EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0);
        if (numConfigs[0] == 0 || configs[0] == null) {
            int[] fallbackAttribs = {
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_NONE
            };
            EGL14.eglChooseConfig(eglDisplay, fallbackAttribs, 0, configs, 0, 1, numConfigs, 0);
        }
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
        lutTexId = OpenGlUtils.create2DTexture();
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
            Surface surface = output.getSurface(glExecutor, event -> {
                glHandler.post(() -> removeOutputTarget(output));
            });

            int[] surfaceAttribs = { EGL14.EGL_NONE };
            EGLSurface eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, surfaceAttribs, 0);
            if (eglSurface == EGL14.EGL_NO_SURFACE) {
                int err = EGL14.eglGetError();
                Log.e(TAG, "eglCreateWindowSurface failed with error: 0x" + Integer.toHexString(err));
                return;
            }
            OutputTarget target = new OutputTarget(output, output.getTargets(), output.getSize(), eglSurface);
            outputTargets.add(target);
            Log.d(TAG, "Added SurfaceOutput target. Type: " + output.getTargets() + ", Size: " + output.getSize() + ", Active count: " + outputTargets.size());
        });
    }

    private void removeOutputTarget(SurfaceOutput output) {
        OutputTarget toRemove = null;
        for (OutputTarget target : outputTargets) {
            if (target.surfaceOutput == output) {
                toRemove = target;
                break;
            }
        }
        if (toRemove != null) {
            outputTargets.remove(toRemove);
            if (toRemove.eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, eglPbufferSurface, eglPbufferSurface, eglContext);
                EGL14.eglDestroySurface(eglDisplay, toRemove.eglSurface);
                toRemove.eglSurface = EGL14.EGL_NO_SURFACE;
            }
            toRemove.surfaceOutput.close();
            Log.d(TAG, "Removed SurfaceOutput target. Remaining active: " + outputTargets.size());
        }
    }

    private void drawFrame() {
        if (inputSurfaceTexture == null || outputTargets.isEmpty()) {
            return;
        }

        try {
            OutputTarget firstTarget = outputTargets.get(0);
            if (firstTarget.eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, firstTarget.eglSurface, firstTarget.eglSurface, eglContext);
            }

            inputSurfaceTexture.updateTexImage();
            inputSurfaceTexture.getTransformMatrix(texMatrix);
            long timestamp = inputSurfaceTexture.getTimestamp();

            // 1. Upload pending neural mask if available
            if (hasNewMask && pendingMaskBuffer != null && pendingMaskW > 0 && pendingMaskH > 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTexId);
                GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE,
                        pendingMaskW, pendingMaskH, 0, GLES20.GL_LUMINANCE,
                        GLES20.GL_UNSIGNED_BYTE, pendingMaskBuffer);
                hasNewMask = false;
            }

            // 2. Upload pending 3D LUT strip if changed
            if (hasNewLut) {
                if (activeLutData != null && activeLutData.stripBuffer != null) {
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE2);
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexId);
                    GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
                    activeLutData.stripBuffer.position(0);
                    GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGB,
                            activeLutData.getStripWidth(), activeLutData.getStripHeight(), 0,
                            GLES20.GL_RGB, GLES20.GL_UNSIGNED_BYTE, activeLutData.stripBuffer);
                    currentLoadedLutSize = activeLutData.size;
                    Log.d(TAG, "Uploaded 3D LUT to GPU: " + activeLutData.title + " (size: " + activeLutData.size + ")");
                } else {
                    currentLoadedLutSize = 0;
                }
                hasNewLut = false;
            }

            boolean isBokehActive = (currentAperture != CinematicBokehProcessor.Aperture.OFF);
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

            // Bind Camera OES Texture (Unit 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId);
            GLES20.glUniform1i(uCameraTex, 0);

            // Bind 3D LUT Strip Texture (Unit 2)
            boolean lutEnabled = (activeLutData != null && activeLutIntensity > 0.001f);
            int uLutTex = GLES20.glGetUniformLocation(program, "uLutTex");
            int uLutSize = GLES20.glGetUniformLocation(program, "uLutSize");
            int uLutIntensity = GLES20.glGetUniformLocation(program, "uLutIntensity");
            int uLutEnabled = GLES20.glGetUniformLocation(program, "uLutEnabled");

            GLES20.glActiveTexture(GLES20.GL_TEXTURE2);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTexId);
            GLES20.glUniform1i(uLutTex, 2);
            GLES20.glUniform1f(uLutSize, currentLoadedLutSize > 0 ? (float) currentLoadedLutSize : 33.0f);
            GLES20.glUniform1f(uLutIntensity, activeLutIntensity);
            GLES20.glUniform1i(uLutEnabled, lutEnabled ? 1 : 0);

            // Render to all active outputs (PreviewView and/or VideoCapture MediaCodec)
            for (OutputTarget target : outputTargets) {
                if (target.eglSurface == EGL14.EGL_NO_SURFACE) continue;

                EGL14.eglMakeCurrent(eglDisplay, target.eglSurface, target.eglSurface, eglContext);
                GLES20.glViewport(0, 0, target.size.getWidth(), target.size.getHeight());

                target.surfaceOutput.updateTransformMatrix(glTransformMatrix, texMatrix);
                GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, glTransformMatrix, 0);

                if (isBokehActive) {
                    int uMaskTex = GLES20.glGetUniformLocation(program, "uMaskTex");
                    int uBlurStep = GLES20.glGetUniformLocation(program, "uBlurStep");
                    int uBlurFactor = GLES20.glGetUniformLocation(program, "uBlurFactor");
                    int uIsFront = GLES20.glGetUniformLocation(program, "uIsFrontCamera");

                    GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, maskTexId);
                    GLES20.glUniform1i(uMaskTex, 1);

                    float stepX = (float) currentAperture.downscaleFactor / (float) target.size.getWidth();
                    float stepY = (float) currentAperture.downscaleFactor / (float) target.size.getHeight();
                    GLES20.glUniform2f(uBlurStep, stepX, stepY);
                    GLES20.glUniform1i(uBlurFactor, currentAperture.downscaleFactor);
                    GLES20.glUniform1i(uIsFront, isFrontCamera ? 1 : 0);
                }

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);

                // Synchronize audio/video presentation timestamp for MediaCodec recording
                if ((target.targetType & CameraEffect.VIDEO_CAPTURE) != 0) {
                    EGLExt.eglPresentationTimeANDROID(eglDisplay, target.eglSurface, timestamp);
                }
                EGL14.eglSwapBuffers(eglDisplay, target.eglSurface);
            }

            GLES20.glDisableVertexAttribArray(aPosition);
            GLES20.glDisableVertexAttribArray(aTexCoord);

        } catch (Exception e) {
            Log.e(TAG, "Error drawing frame: " + e.getMessage());
        }
    }

    public void release() {
        glHandler.post(() -> {
            for (OutputTarget target : outputTargets) {
                if (target.eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, target.eglSurface);
                    target.eglSurface = EGL14.EGL_NO_SURFACE;
                }
                target.surfaceOutput.close();
            }
            outputTargets.clear();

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
            if (oesTexId != 0) {
                GLES20.glDeleteTextures(1, new int[]{oesTexId}, 0);
                oesTexId = 0;
            }
            if (maskTexId != 0) {
                GLES20.glDeleteTextures(1, new int[]{maskTexId}, 0);
                maskTexId = 0;
            }
            if (lutTexId != 0) {
                GLES20.glDeleteTextures(1, new int[]{lutTexId}, 0);
                lutTexId = 0;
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
