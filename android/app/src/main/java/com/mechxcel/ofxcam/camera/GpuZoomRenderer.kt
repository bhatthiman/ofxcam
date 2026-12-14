package com.mechxcel.ofxcam.camera

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Camera SurfaceTexture -> GLES crop shader -> preview and optional MediaRecorder
 * input surface. All EGL and GL calls are confined to a dedicated render thread.
 */
class GpuZoomRenderer(
    private val previewSurface: Surface,
    sourceWidth: Int,
    sourceHeight: Int,
    private val outputWidth: Int,
    private val outputHeight: Int
) {
    private val renderThread = HandlerThread("auto-zoom-gl")
    private lateinit var renderHandler: Handler
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var previewEglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var encoderEglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var cameraTexture: SurfaceTexture? = null
    private var cameraSurface: Surface? = null
    private var oesTextureId = 0
    private var program = 0
    private var positionLocation = -1
    private var texCoordLocation = -1
    private var textureMatrixLocation = -1
    private var cropLocation = -1
    private var samplerLocation = -1
    @Volatile private var sourceWidth = sourceWidth
    @Volatile private var sourceHeight = sourceHeight
    private var zoom = 1f
    private var framePending = AtomicBoolean(false)
    private var released = false

    init {
        require(sourceWidth > 0 && sourceHeight > 0)
        require(outputWidth > 0 && outputHeight > 0)
        require(previewSurface.isValid)
    }

    /** Creates the camera-facing Surface. Must be called before opening Camera2. */
    fun start(): Surface {
        renderThread.start()
        renderHandler = Handler(renderThread.looper)
        val ready = CountDownLatch(1)
        var failure: Throwable? = null
        renderHandler.post {
            try {
                initializeGl()
                oesTextureId = createExternalTexture()
                cameraTexture = SurfaceTexture(oesTextureId).apply {
                    setDefaultBufferSize(sourceWidth, sourceHeight)
                    setOnFrameAvailableListener({
                        if (framePending.compareAndSet(false, true)) {
                            renderHandler.post { drawFrame() }
                        }
                    }, renderHandler)
                }
                cameraSurface = Surface(cameraTexture)
            } catch (error: Throwable) {
                failure = error
            } finally {
                ready.countDown()
            }
        }
        check(ready.await(5, TimeUnit.SECONDS)) { "Timed out initializing GPU zoom renderer" }
        failure?.let { throw IllegalStateException("GPU zoom renderer initialization failed", it) }
        return checkNotNull(cameraSurface)
    }

    fun setZoom(value: Float) {
        if (value.isFinite() && value >= 1f) {
            renderHandler.post { zoom = value }
        }
    }

    /** Reconfigure the camera buffer size between preview and video sessions. */
    fun setSourceSize(width: Int, height: Int) {
        require(width > 0 && height > 0)
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        renderHandler.post {
            try {
                cameraTexture?.setDefaultBufferSize(width, height)
                sourceWidth = width
                sourceHeight = height
            } catch (error: Throwable) {
                failure = error
            } finally {
                latch.countDown()
            }
        }
        check(latch.await(3, TimeUnit.SECONDS)) { "Timed out changing camera buffer size" }
        failure?.let { throw IllegalStateException("Unable to change camera buffer size", it) }
    }

    /** Attach the prepared MediaRecorder surface; subsequent camera frames are also encoded. */
    fun attachEncoderSurface(surface: Surface) {
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        renderHandler.post {
            try {
                makePreviewCurrent()
                encoderEglSurface = EGL14.eglCreateWindowSurface(
                    eglDisplay, checkNotNull(eglConfig), surface,
                    intArrayOf(EGL14.EGL_NONE), 0
                )
                check(encoderEglSurface != EGL14.EGL_NO_SURFACE) { "Unable to create encoder EGL surface" }
            } catch (error: Throwable) {
                failure = error
            } finally {
                latch.countDown()
            }
        }
        check(latch.await(3, TimeUnit.SECONDS)) { "Timed out attaching encoder surface" }
        failure?.let { throw IllegalStateException("Unable to attach encoder surface", it) }
    }

    fun detachEncoderSurface() {
        if (!::renderHandler.isInitialized || released) return
        val latch = CountDownLatch(1)
        renderHandler.post {
            try {
                if (encoderEglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, eglContext)
                    EGL14.eglDestroySurface(eglDisplay, encoderEglSurface)
                    encoderEglSurface = EGL14.EGL_NO_SURFACE
                    makePreviewCurrent()
                }
            } finally {
                latch.countDown()
            }
        }
        latch.await(3, TimeUnit.SECONDS)
    }

    private fun initializeGl() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "No EGL display" }
        val versions = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, versions, 0, versions, 1)) { "EGL initialization failed" }
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            0x3142, 1, // EGL_RECORDABLE_ANDROID
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "No recordable EGL configuration"
        }
        eglConfig = configs[0]
        eglContext = EGL14.eglCreateContext(
            eglDisplay, checkNotNull(eglConfig), EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "Unable to create GLES context" }
        previewEglSurface = EGL14.eglCreateWindowSurface(
            eglDisplay, checkNotNull(eglConfig), previewSurface,
            intArrayOf(EGL14.EGL_NONE), 0
        )
        check(previewEglSurface != EGL14.EGL_NO_SURFACE) { "Unable to create preview EGL surface" }
        makePreviewCurrent()
        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        positionLocation = GLES20.glGetAttribLocation(program, "aPosition")
        texCoordLocation = GLES20.glGetAttribLocation(program, "aTexCoord")
        textureMatrixLocation = GLES20.glGetUniformLocation(program, "uTextureMatrix")
        cropLocation = GLES20.glGetUniformLocation(program, "uCrop")
        samplerLocation = GLES20.glGetUniformLocation(program, "sTexture")
    }

    private fun makePreviewCurrent() {
        check(EGL14.eglMakeCurrent(eglDisplay, previewEglSurface, previewEglSurface, eglContext)) {
            "Unable to make preview EGL context current"
        }
    }

    private fun createExternalTexture(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun drawFrame() {
        framePending.set(false)
        val texture = cameraTexture ?: return
        if (released) return
        try {
            texture.updateTexImage()
            val transform = FloatArray(16)
            texture.getTransformMatrix(transform)
            val crop = ZoomCropGeometry.calculate(
                PixelSize(sourceWidth, sourceHeight),
                PixelSize(outputWidth, outputHeight),
                zoom.coerceAtLeast(1f)
            )
            val uv = floatArrayOf(
                crop.left.toFloat() / sourceWidth,
                crop.top.toFloat() / sourceHeight,
                crop.width.toFloat() / sourceWidth,
                crop.height.toFloat() / sourceHeight
            )
            renderTo(previewEglSurface, transform, uv, texture.timestamp, false)
            if (encoderEglSurface != EGL14.EGL_NO_SURFACE) {
                renderTo(encoderEglSurface, transform, uv, texture.timestamp, true)
            }
        } catch (_: Exception) {
            // Camera shutdown can race the final SurfaceTexture callback.
        }
    }

    private fun renderTo(target: EGLSurface, matrix: FloatArray, crop: FloatArray, timestampNs: Long, record: Boolean) {
        if (target == EGL14.EGL_NO_SURFACE) return
        if (!EGL14.eglMakeCurrent(eglDisplay, target, target, eglContext)) return
        val width = IntArray(1)
        val height = IntArray(1)
        EGL14.eglQuerySurface(eglDisplay, target, EGL14.EGL_WIDTH, width, 0)
        EGL14.eglQuerySurface(eglDisplay, target, EGL14.EGL_HEIGHT, height, 0)
        GLES20.glViewport(0, 0, width[0], height[0])
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glUniform1i(samplerLocation, 0)
        GLES20.glUniformMatrix4fv(textureMatrixLocation, 1, false, matrix, 0)
        GLES20.glUniform4fv(cropLocation, 1, crop, 0)
        val vertices = java.nio.ByteBuffer.allocateDirect(16 * 4)
            .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
            .put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).apply { position(0) }
        val coords = java.nio.ByteBuffer.allocateDirect(16 * 4)
            .order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
            .put(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)).apply { position(0) }
        GLES20.glEnableVertexAttribArray(positionLocation)
        GLES20.glVertexAttribPointer(positionLocation, 2, GLES20.GL_FLOAT, false, 0, vertices)
        GLES20.glEnableVertexAttribArray(texCoordLocation)
        GLES20.glVertexAttribPointer(texCoordLocation, 2, GLES20.GL_FLOAT, false, 0, coords)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(positionLocation)
        GLES20.glDisableVertexAttribArray(texCoordLocation)
        if (record && timestampNs > 0L) EGLExt.eglPresentationTimeANDROID(eglDisplay, target, timestampNs)
        EGL14.eglSwapBuffers(eglDisplay, target)
        makePreviewCurrent()
    }

    private fun createProgram(vertex: String, fragment: String): Int {
        val vertexId = compileShader(GLES20.GL_VERTEX_SHADER, vertex)
        val fragmentId = compileShader(GLES20.GL_FRAGMENT_SHADER, fragment)
        val id = GLES20.glCreateProgram()
        GLES20.glAttachShader(id, vertexId)
        GLES20.glAttachShader(id, fragmentId)
        GLES20.glLinkProgram(id)
        val status = IntArray(1)
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(id) }
        GLES20.glDeleteShader(vertexId)
        GLES20.glDeleteShader(fragmentId)
        return id
    }

    private fun compileShader(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source)
        GLES20.glCompileShader(id)
        val status = IntArray(1)
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(id) }
        return id
    }

    fun release() {
        if (released) return
        released = true
        if (::renderHandler.isInitialized) {
            val latch = CountDownLatch(1)
            renderHandler.post {
                try {
                    cameraTexture?.setOnFrameAvailableListener(null)
                    cameraSurface?.release()
                    cameraSurface = null
                    previewSurface.release()
                    cameraTexture?.release()
                    cameraTexture = null
                    if (encoderEglSurface != EGL14.EGL_NO_SURFACE && eglDisplay != EGL14.EGL_NO_DISPLAY) EGL14.eglDestroySurface(eglDisplay, encoderEglSurface)
                    if (previewEglSurface != EGL14.EGL_NO_SURFACE && eglDisplay != EGL14.EGL_NO_DISPLAY) EGL14.eglDestroySurface(eglDisplay, previewEglSurface)
                    if (program != 0) GLES20.glDeleteProgram(program)
                    if (oesTextureId != 0) GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
                    if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                        EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                        if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                        EGL14.eglTerminate(eglDisplay)
                    }
                } finally {
                    latch.countDown()
                }
            }
            latch.await(3, TimeUnit.SECONDS)
        }
        if (renderThread.isAlive) renderThread.quitSafely()
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uTextureMatrix;
            uniform vec4 uCrop;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vec2 cropped = uCrop.xy + aTexCoord * uCrop.zw;
                vTexCoord = (uTextureMatrix * vec4(cropped, 0.0, 1.0)).xy;
            }
        """
        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES sTexture;
            varying vec2 vTexCoord;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord);
            }
        """
    }
}
