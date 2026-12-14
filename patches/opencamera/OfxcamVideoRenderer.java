// SPDX-License-Identifier: GPL-3.0-or-later
package net.sourceforge.opencamera;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLExt;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Camera2 input SurfaceTexture -> GLES centre crop -> Open Camera preview and
 * MediaRecorder output. EGL/GL calls stay on one render thread.
 */
public final class OfxcamVideoRenderer {
    private Surface previewSurface;
    private Surface encoderSurface;
    private final int sourceWidth;
    private final int sourceHeight;
    private volatile int outputWidth;
    private volatile int outputHeight;
    private final HandlerThread thread = new HandlerThread("OpenCameraAutoZoomGL");
    private Handler handler;
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLConfig config;
    private EGLSurface previewEgl = EGL14.EGL_NO_SURFACE;
    private EGLSurface encoderEgl = EGL14.EGL_NO_SURFACE;
    private SurfaceTexture inputTexture;
    private Surface inputSurface;
    private int textureId;
    private int program;
    private int positionLocation, texCoordLocation, matrixLocation, cropLocation, samplerLocation;
    private FloatBuffer verticesBuffer, texCoordsBuffer;
    private final int[] surfaceWidth = new int[1], surfaceHeight = new int[1];
    private volatile float zoom = 1.0f;
    private volatile boolean encoderEnabled;
    private final AtomicBoolean framePending = new AtomicBoolean(false);
    private volatile boolean released;

    public OfxcamVideoRenderer(Surface previewSurface,
                        int sourceWidth, int sourceHeight,
                        int outputWidth, int outputHeight) {
        if (previewSurface == null || !previewSurface.isValid() ||
                sourceWidth <= 0 || sourceHeight <= 0 ||
                outputWidth <= 0 || outputHeight <= 0)
            throw new IllegalArgumentException("Invalid Auto Zoom renderer surfaces or dimensions");
        this.previewSurface = previewSurface;
        this.sourceWidth = sourceWidth;
        this.sourceHeight = sourceHeight;
        this.outputWidth = outputWidth;
        this.outputHeight = outputHeight;
    }

    public Surface start() throws Exception {
        thread.start();
        handler = new Handler(thread.getLooper());
        CountDownLatch ready = new CountDownLatch(1);
        final Throwable[] error = new Throwable[1];
        handler.post(() -> {
            try {
                initEgl();
                textureId = createExternalTexture();
                inputTexture = new SurfaceTexture(textureId);
                inputTexture.setDefaultBufferSize(sourceWidth, sourceHeight);
                inputTexture.setOnFrameAvailableListener(surfaceTexture -> {
                    if (framePending.compareAndSet(false, true))
                        handler.post(this::drawFrame);
                }, handler);
                inputSurface = new Surface(inputTexture);
            }
            catch (Throwable e) {
                error[0] = e;
            }
            finally {
                ready.countDown();
            }
        });
        if (!ready.await(5, TimeUnit.SECONDS))
            throw new IllegalStateException("Timed out creating Auto Zoom renderer");
        if (error[0] != null)
            throw new IllegalStateException("Unable to initialize Auto Zoom renderer", error[0]);
        return inputSurface;
    }

    public void setPreviewSurface(Surface surface) {
        if( surface == null || !surface.isValid() || handler == null || released )
            return;
        CountDownLatch latch = new CountDownLatch(1);
        final Throwable[] error = new Throwable[1];
        handler.post(() -> {
            try {
                makePreviewCurrent();
                if( previewEgl != EGL14.EGL_NO_SURFACE )
                    EGL14.eglDestroySurface(display, previewEgl);
                previewSurface = surface;
                previewEgl = EGL14.eglCreateWindowSurface(display, config, surface,
                        new int[]{EGL14.EGL_NONE}, 0);
                if( previewEgl == EGL14.EGL_NO_SURFACE )
                    throw new IllegalStateException("Unable to recreate preview EGL surface");
                makePreviewCurrent();
            }
            catch(Throwable e) { error[0] = e; }
            finally { latch.countDown(); }
        });
        awaitLatch(latch, "Timed out replacing preview surface");
        if( error[0] != null )
            throw new IllegalStateException("Unable to replace preview surface", error[0]);
    }

    public void setOutputSize(int width, int height) {
        if( width > 0 && height > 0 ) {
            outputWidth = width;
            outputHeight = height;
        }
    }

    public void attachEncoderSurface(Surface surface) {
        if( surface == null || !surface.isValid() )
            throw new IllegalArgumentException("Invalid MediaRecorder surface");
        CountDownLatch latch = new CountDownLatch(1);
        final Throwable[] error = new Throwable[1];
        handler.post(() -> {
            try {
                makePreviewCurrent();
                if( encoderEgl != EGL14.EGL_NO_SURFACE )
                    EGL14.eglDestroySurface(display, encoderEgl);
                encoderSurface = surface;
                encoderEgl = EGL14.eglCreateWindowSurface(display, config, surface,
                        new int[]{EGL14.EGL_NONE}, 0);
                if( encoderEgl == EGL14.EGL_NO_SURFACE )
                    throw new IllegalStateException("Unable to create encoder EGL surface");
                int[] width = new int[1], height = new int[1];
                EGL14.eglQuerySurface(display, encoderEgl, EGL14.EGL_WIDTH, width, 0);
                EGL14.eglQuerySurface(display, encoderEgl, EGL14.EGL_HEIGHT, height, 0);
                setOutputSize(width[0], height[0]);
                encoderEnabled = false;
            }
            catch(Throwable e) { error[0] = e; }
            finally { latch.countDown(); }
        });
        awaitLatch(latch, "Timed out attaching encoder surface");
        if( error[0] != null )
            throw new IllegalStateException("Unable to attach encoder surface", error[0]);
    }

    public void detachEncoderSurface() {
        if( handler == null || released )
            return;
        CountDownLatch latch = new CountDownLatch(1);
        handler.post(() -> {
            try {
                encoderEnabled = false;
                if( encoderEgl != EGL14.EGL_NO_SURFACE ) {
                    makePreviewCurrent();
                    EGL14.eglDestroySurface(display, encoderEgl);
                    encoderEgl = EGL14.EGL_NO_SURFACE;
                }
                encoderSurface = null;
            }
            finally { latch.countDown(); }
        });
        awaitLatch(latch, "Timed out detaching encoder surface");
    }

    public void startEncoder() { setEncoderEnabled(true); }
    public void stopEncoder() { setEncoderEnabled(false); }

    private static void awaitLatch(CountDownLatch latch, String message) {
        try {
            if( !latch.await(2, TimeUnit.SECONDS) )
                throw new IllegalStateException(message);
        }
        catch(InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(message, e);
        }
    }

    private void setEncoderEnabled(boolean enabled) {
        if( handler == null || released ) {
            encoderEnabled = enabled;
            return;
        }
        CountDownLatch latch = new CountDownLatch(1);
        handler.post(() -> {
            encoderEnabled = enabled;
            latch.countDown();
        });
        try {
            latch.await(1, TimeUnit.SECONDS);
        }
        catch(InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void setZoom(float value) {
        if (!Float.isNaN(value) && !Float.isInfinite(value) && value >= 1.0f)
            zoom = value;
    }

    private void initEgl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (display == EGL14.EGL_NO_DISPLAY)
            throw new IllegalStateException("No EGL display");
        int[] versions = new int[2];
        if (!EGL14.eglInitialize(display, versions, 0, versions, 1))
            throw new IllegalStateException("EGL initialization failed");
        int[] attributes = {
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                0x3142, 1, EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0)
            throw new IllegalStateException("No recordable EGL configuration");
        config = configs[0];
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        if (context == EGL14.EGL_NO_CONTEXT)
            throw new IllegalStateException("Unable to create GLES context");
        previewEgl = EGL14.eglCreateWindowSurface(display, config, previewSurface,
                new int[]{EGL14.EGL_NONE}, 0);
        if (previewEgl == EGL14.EGL_NO_SURFACE)
            throw new IllegalStateException("Unable to create preview EGL surface");
        makePreviewCurrent();
        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
        positionLocation = GLES20.glGetAttribLocation(program, "aPosition");
        texCoordLocation = GLES20.glGetAttribLocation(program, "aTexCoord");
        matrixLocation = GLES20.glGetUniformLocation(program, "uTextureMatrix");
        cropLocation = GLES20.glGetUniformLocation(program, "uCrop");
        samplerLocation = GLES20.glGetUniformLocation(program, "sTexture");
        verticesBuffer = floats(-1, -1, 1, -1, -1, 1, 1, 1);
        texCoordsBuffer = floats(0, 1, 1, 1, 0, 0, 1, 0);
    }

    private void makePreviewCurrent() {
        if (!EGL14.eglMakeCurrent(display, previewEgl, previewEgl, context))
            throw new IllegalStateException("Unable to make preview EGL surface current");
    }

    private int createExternalTexture() {
        int[] ids = new int[1];
        GLES20.glGenTextures(1, ids, 0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0]);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return ids[0];
    }

    private void drawFrame() {
        framePending.set(false);
        if (released || inputTexture == null)
            return;
        try {
            inputTexture.updateTexImage();
            float[] matrix = new float[16];
            inputTexture.getTransformMatrix(matrix);
            OfxcamCropGeometry.Crop crop = OfxcamCropGeometry.centreCrop(
                    sourceWidth, sourceHeight, outputWidth, outputHeight, zoom);
            float[] uv = {
                    crop.left / (float)sourceWidth,
                    crop.top / (float)sourceHeight,
                    crop.width / (float)sourceWidth,
                    crop.height / (float)sourceHeight
            };
            long timestamp = inputTexture.getTimestamp();
            render(previewEgl, matrix, uv, timestamp, false);
            if( encoderEnabled && encoderEgl != EGL14.EGL_NO_SURFACE )
                render(encoderEgl, matrix, uv, timestamp, true);
        }
        catch (RuntimeException ignored) {
            // Camera shutdown can race a final SurfaceTexture callback.
        }
    }

    private void render(EGLSurface target, float[] matrix, float[] crop, long timestamp, boolean encoder) {
        if (!EGL14.eglMakeCurrent(display, target, target, context))
            return;
        EGL14.eglQuerySurface(display, target, EGL14.EGL_WIDTH, surfaceWidth, 0);
        EGL14.eglQuerySurface(display, target, EGL14.EGL_HEIGHT, surfaceHeight, 0);
        int viewportX = 0, viewportY = 0;
        int viewportWidth = surfaceWidth[0], viewportHeight = surfaceHeight[0];
        if( !encoder && viewportWidth > 0 && viewportHeight > 0 ) {
            float outputAspect = outputWidth / (float)outputHeight;
            float previewAspect = viewportWidth / (float)viewportHeight;
            if( previewAspect > outputAspect ) {
                viewportWidth = Math.round(viewportHeight * outputAspect);
                viewportX = (surfaceWidth[0] - viewportWidth) / 2;
            }
            else {
                viewportHeight = Math.round(viewportWidth / outputAspect);
                viewportY = (surfaceHeight[0] - viewportHeight) / 2;
            }
        }
        GLES20.glViewport(viewportX, viewportY, viewportWidth, viewportHeight);
        GLES20.glClearColor(0f, 0f, 0f, 1f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glUseProgram(program);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
        GLES20.glUniform1i(samplerLocation, 0);
        GLES20.glUniformMatrix4fv(matrixLocation, 1, false, matrix, 0);
        GLES20.glUniform4fv(cropLocation, 1, crop, 0);
        verticesBuffer.position(0);
        texCoordsBuffer.position(0);
        GLES20.glEnableVertexAttribArray(positionLocation);
        GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, verticesBuffer);
        GLES20.glEnableVertexAttribArray(texCoordLocation);
        GLES20.glVertexAttribPointer(texCoordLocation, 2, GLES20.GL_FLOAT, false, 0, texCoordsBuffer);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(positionLocation);
        GLES20.glDisableVertexAttribArray(texCoordLocation);
        if (encoder && timestamp > 0)
            EGLExt.eglPresentationTimeANDROID(display, target, timestamp);
        EGL14.eglSwapBuffers(display, target);
        makePreviewCurrent();
    }

    private static FloatBuffer floats(float... values) {
        FloatBuffer buffer = ByteBuffer.allocateDirect(values.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        buffer.put(values).position(0);
        return buffer;
    }

    private static int createProgram(String vertex, String fragment) {
        int vertexId = compileShader(GLES20.GL_VERTEX_SHADER, vertex);
        int fragmentId = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment);
        int id = GLES20.glCreateProgram();
        GLES20.glAttachShader(id, vertexId);
        GLES20.glAttachShader(id, fragmentId);
        GLES20.glLinkProgram(id);
        int[] status = new int[1];
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, status, 0);
        GLES20.glDeleteShader(vertexId);
        GLES20.glDeleteShader(fragmentId);
        if (status[0] != GLES20.GL_TRUE)
            throw new IllegalStateException(GLES20.glGetProgramInfoLog(id));
        return id;
    }

    private static int compileShader(int type, String source) {
        int id = GLES20.glCreateShader(type);
        GLES20.glShaderSource(id, source);
        GLES20.glCompileShader(id);
        int[] status = new int[1];
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0);
        if (status[0] != GLES20.GL_TRUE)
            throw new IllegalStateException(GLES20.glGetShaderInfoLog(id));
        return id;
    }

    public void release() {
        if (released)
            return;
        released = true;
        if (handler == null) {
            thread.quitSafely();
            return;
        }
        CountDownLatch done = new CountDownLatch(1);
        handler.post(() -> {
            try {
                if (inputTexture != null)
                    inputTexture.setOnFrameAvailableListener(null);
                if (inputSurface != null)
                    inputSurface.release();
                if (inputTexture != null)
                    inputTexture.release();
                if (display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (encoderEgl != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, encoderEgl);
                    if (previewEgl != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, previewEgl);
                    if (program != 0) GLES20.glDeleteProgram(program);
                    if (textureId != 0) GLES20.glDeleteTextures(1, new int[]{textureId}, 0);
                    if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context);
                    EGL14.eglTerminate(display);
                }
            }
            finally {
                done.countDown();
            }
        });
        try {
            done.await(3, TimeUnit.SECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        thread.quitSafely();
    }

    private static final String VERTEX_SHADER =
            "attribute vec4 aPosition; attribute vec2 aTexCoord;" +
            "uniform mat4 uTextureMatrix; uniform vec4 uCrop; varying vec2 vTexCoord;" +
            "void main(){ gl_Position=aPosition; vec2 p=uCrop.xy+aTexCoord*uCrop.zw;" +
            "vTexCoord=(uTextureMatrix*vec4(p,0.0,1.0)).xy; }";
    private static final String FRAGMENT_SHADER =
            "#extension GL_OES_EGL_image_external : require\n" +
            "precision mediump float; uniform samplerExternalOES sTexture;" +
            "varying vec2 vTexCoord; void main(){ gl_FragColor=texture2D(sTexture,vTexCoord); }";
}
