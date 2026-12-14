package com.mechxcel.ofxcam.camera

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.media.MediaRecorder
import java.io.File
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import kotlin.math.max
import kotlin.math.abs

data class PhysicalLensInfo(
    val physicalId: String,
    val focalLengthsMm: List<Float>,
    val sensorWidthMm: Float,
    val sensorHeightMm: Float
)

data class DeviceInfo(
    val logicalCameraId: String,
    val zoomMin: Float,
    val zoomMax: Float,
    val zoomRatioSupported: Boolean,
    val sensorOrientation: Int,
    val previewSize: Size,
    val videoSourceSize: Size,
    val jpegSize: Size,
    val videoSize: Size,
    val physicalLenses: List<PhysicalLensInfo>,
    val opticalZoomLevels: List<Float>,
    val burstSupported: Boolean,
    val rawSupported: Boolean
)

/**
 * Camera2 capture using the logical rear camera. Physical-lens FoV ratios select
 * the nearest HAL zoom stage; the GLES renderer applies the remaining crop zoom.
 */
class Camera2Controller(private val context: Context) {
    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewRequest: CaptureRequest.Builder? = null
    private var previewSurface: Surface? = null
    private var displaySurface: Surface? = null
    private var gpuRenderer: GpuZoomRenderer? = null
    private var imageReader: ImageReader? = null
    private var mediaRecorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var deviceInfo: DeviceInfo? = null
    private var opening = false
    private var zoom = 1f
    private var recordRequest: CaptureRequest.Builder? = null
    private var zoomRamp: Runnable? = null

    var onStatus: ((String) -> Unit)? = null
    var onPhotoSaved: ((ByteArray) -> Unit)? = null
    var onVideoSaved: ((File) -> Unit)? = null

    fun inspectBackCamera(): DeviceInfo {
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: error("No rear camera found")
        val characteristics = manager.getCameraCharacteristics(id)
        val range = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: error("Camera $id has no stream configuration map")
        val jpeg = map.getOutputSizes(ImageFormat.JPEG)
            ?.maxByOrNull { it.width.toLong() * it.height }
            ?: error("Camera $id has no JPEG output size")
        val videoSizes = map.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
        // Prefer the largest standard video stream up to UHD; fall back to the
        // largest advertised MediaRecorder size on devices with other formats.
        val video = videoSizes
            .filter { it.width <= 3840 && it.height <= 2160 }
            .maxByOrNull { it.width.toLong() * it.height }
            ?: videoSizes.maxByOrNull { it.width.toLong() * it.height }
            ?: error("Camera $id has no MediaRecorder output size")
        val previewSizes = map.getOutputSizes(SurfaceTexture::class.java)?.toList().orEmpty()
        val videoAspect = video.width.toDouble() / video.height
        val previewCandidates = previewSizes.filter { it.width <= 1920 && it.height <= 1440 }
        val preview = previewCandidates.minWithOrNull(
            compareBy<Size> { abs(it.width.toDouble() / it.height - videoAspect) }
                .thenByDescending { it.width.toLong() * it.height }
        ) ?: previewSizes.minWithOrNull(
            compareBy<Size> { abs(it.width.toDouble() / it.height - videoAspect) }
                .thenByDescending { it.width.toLong() * it.height }
        ) ?: error("Camera $id has no SurfaceTexture preview size")
        val videoSource = previewSizes
            .filter { it.width <= 3840 && it.height <= 2160 }
            .maxByOrNull { it.width.toLong() * it.height }
            ?: previewSizes.maxByOrNull { it.width.toLong() * it.height }
            ?: error("Camera $id has no high-resolution SurfaceTexture size")

        val lenses = characteristics.physicalCameraIds.mapNotNull { physicalId ->
            runCatching {
                val physical = manager.getCameraCharacteristics(physicalId)
                PhysicalLensInfo(
                    physicalId,
                    physical.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList().orEmpty(),
                    physical.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width ?: 0f,
                    physical.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.height ?: 0f
                )
            }.getOrNull()
        }
        val lensScales = lenses.flatMap { lens ->
            lens.focalLengthsMm.mapNotNull { focal ->
                if (focal > 0f && lens.sensorWidthMm > 0f) focal / lens.sensorWidthMm else null
            }
        }.sorted()
        // Camera2 logical zoom is referenced to the main-camera field of view.
        // If the logical range extends below 1x, treat the widest physical lens
        // as the ultra-wide end and the next scale as the 1x reference.
        val referenceLensScale = when {
            lensScales.isEmpty() -> null
            (range?.lower ?: 1f) < 1f -> lensScales.last()
            else -> lensScales.first()
        }
        val opticalLevels = if (referenceLensScale != null) {
            lensScales.map { it / referenceLensScale }.distinct().sorted()
        } else emptyList()
        val capabilities = characteristics
            .get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()
        return DeviceInfo(
            logicalCameraId = id,
            zoomMin = range?.lower ?: 1f,
            zoomMax = range?.upper ?: (characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f),
            zoomRatioSupported = range != null,
            sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0,
            previewSize = preview,
            videoSourceSize = videoSource,
            jpegSize = jpeg,
            videoSize = video,
            physicalLenses = lenses,
            opticalZoomLevels = opticalLevels,
            burstSupported = capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE),
            rawSupported = capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        ).also { deviceInfo = it }
    }

    @SuppressLint("MissingPermission")
    fun start(surface: Surface) {
        if (!surface.isValid) {
            onStatus?.invoke("Waiting for preview surface")
            return
        }
        if (displaySurface === surface && (opening || device != null)) return

        stop()
        val info = runCatching { deviceInfo ?: inspectBackCamera() }.getOrElse {
            onStatus?.invoke("Camera inspection failed: ${it.message}")
            return
        }
        val minZoom = max(0.5f, info.zoomMin)
        val maxZoom = info.zoomMax.coerceAtMost(18f)
        zoom = zoom.coerceIn(minZoom.coerceAtMost(maxZoom), maxZoom)

        displaySurface = surface
        opening = true
        try {
            startThread()
            val renderer = GpuZoomRenderer(
                surface,
                info.previewSize.width,
                info.previewSize.height,
                info.videoSize.width,
                info.videoSize.height
            )
            gpuRenderer = renderer
            previewSurface = renderer.start()
            imageReader = ImageReader.newInstance(info.jpegSize.width, info.jpegSize.height, ImageFormat.JPEG, 2).apply {
            setOnImageAvailableListener({ reader ->
                val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                val bytes = try {
                    val buffer = image.planes[0].buffer
                    ByteArray(buffer.remaining()).also(buffer::get)
                } finally {
                    image.close()
                }
                onPhotoSaved?.invoke(bytes)
            }, handler)
            }
        } catch (error: Exception) {
            opening = false
            previewSurface = null
            onStatus?.invoke("Preview output setup failed: ${error.message}")
            stop()
            return
        }

        onStatus?.invoke(
            "Opening camera ${info.logicalCameraId} · preview ${info.previewSize.width}×${info.previewSize.height}"
        )
        try {
            manager.openCamera(info.logicalCameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    opening = false
                    device = camera
                    onStatus?.invoke(
                        "Camera opened · zoom ${"%.1f".format(info.zoomMin)}–${"%.1f".format(info.zoomMax)}× · ${info.physicalLenses.size} physical lenses"
                    )
                    createPreviewSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    opening = false
                    camera.close()
                    if (device === camera) device = null
                    onStatus?.invoke("Camera disconnected by the system")
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    opening = false
                    camera.close()
                    if (device === camera) device = null
                    onStatus?.invoke("Camera2 open error $error · camera ${info.logicalCameraId}")
                }
            }, handler)
        } catch (error: Exception) {
            opening = false
            onStatus?.invoke("Camera open failed: ${error.message}")
            stop()
        }
    }

    private fun createPreviewSession() {
        val camera = device ?: return
        val preview = previewSurface ?: return
        val readerSurface = imageReader?.surface ?: return
        try {
            previewRequest = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(preview)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                applyZoom(this, hardwareZoomFor(zoom))
                gpuRenderer?.setZoom(digitalCropFor(zoom))
            }
            camera.createCaptureSession(listOf(preview, readerSurface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configured: CameraCaptureSession) {
                    session = configured
                    val request = previewRequest?.build() ?: return
                    try {
                        configured.setRepeatingRequest(request, null, handler)
                        onStatus?.invoke("Live preview · ${deviceInfo?.previewSize?.width}×${deviceInfo?.previewSize?.height}")
                    } catch (error: Exception) {
                        onStatus?.invoke("Preview request failed: ${error.message}")
                    }
                }

                override fun onConfigureFailed(failed: CameraCaptureSession) {
                    onStatus?.invoke("Camera session configuration failed; check supported stream combination")
                }
            }, handler)
        } catch (error: Exception) {
            onStatus?.invoke("Preview session failed: ${error.message}")
        }
    }

    fun setZoom(requested: Float): Float {
        val info = deviceInfo
        if (info == null) {
            zoom = requested.coerceIn(0.5f, 18f)
            return zoom
        }
        val maxZoom = info.zoomMax.coerceAtMost(18f)
        val minZoom = max(0.5f, info.zoomMin).coerceAtMost(maxZoom)
        zoom = requested.coerceIn(minZoom, maxZoom)
        val builder = previewRequest ?: return zoom
        applyZoom(builder, hardwareZoomFor(zoom))
        gpuRenderer?.setZoom(digitalCropFor(zoom))
        runCatching { session?.setRepeatingRequest(builder.build(), null, handler) }
            .onFailure { onStatus?.invoke("Zoom update failed: ${it.message}") }
        return zoom
    }

    private fun hardwareZoomFor(requested: Float): Float {
        val info = deviceInfo ?: return requested
        val stage = info.opticalZoomLevels.filter { it <= requested + 0.001f }.maxOrNull()
        val fallback = if (info.opticalZoomLevels.isEmpty()) requested else info.zoomMin
        return (stage ?: fallback).coerceIn(info.zoomMin, info.zoomMax)
    }

    private fun digitalCropFor(requested: Float): Float {
        val hardware = hardwareZoomFor(requested)
        return (requested / hardware).coerceAtLeast(1f)
    }

    private fun applyZoom(builder: CaptureRequest.Builder, value: Float) {
        val info = deviceInfo ?: return
        if (android.os.Build.VERSION.SDK_INT >= 30 && info.zoomRatioSupported) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, value.coerceIn(info.zoomMin, info.zoomMax))
        } else {
            val characteristics = manager.getCameraCharacteristics(info.logicalCameraId)
            val active = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
            val safeZoom = value.coerceIn(1f, info.zoomMax.coerceAtLeast(1f))
            val cropWidth = (active.width() / safeZoom).toInt().coerceAtLeast(1)
            val cropHeight = (active.height() / safeZoom).toInt().coerceAtLeast(1)
            val left = active.centerX() - cropWidth / 2
            val top = active.centerY() - cropHeight / 2
            builder.set(
                CaptureRequest.SCALER_CROP_REGION,
                android.graphics.Rect(left, top, left + cropWidth, top + cropHeight)
            )
        }
    }

    fun capturePhoto() {
        val camera = device ?: return
        val activeSession = session ?: return
        val reader = imageReader ?: return
        try {
            val orientation = jpegOrientation()
            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(reader.surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                applyZoom(this, zoom)
                set(CaptureRequest.JPEG_ORIENTATION, orientation)
            }
            activeSession.capture(request.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    onStatus?.invoke("Photo captured")
                }

                override fun onCaptureFailed(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    onStatus?.invoke("Photo capture failed · reason ${failure.reason}")
                }
            }, handler)
        } catch (error: Exception) {
            onStatus?.invoke("Capture failed: ${error.message}")
        }
    }

    val isVideoRecording: Boolean get() = mediaRecorder != null

    fun startVideoRecording(
        includeAudio: Boolean = false,
        autoZoomTarget: Float? = null,
        autoZoomDurationMs: Long = 5_000L
    ): Boolean {
        if (mediaRecorder != null) return false
        val camera = device ?: run { onStatus?.invoke("Camera is not ready"); return false }
        val preview = previewSurface ?: run { onStatus?.invoke("Preview surface unavailable"); return false }
        val info = deviceInfo ?: run { onStatus?.invoke("Camera information unavailable"); return false }
        if (autoZoomTarget != null) {
            val end = autoZoomTarget.coerceIn(info.zoomMin, info.zoomMax.coerceAtMost(18f))
            if (end <= zoom + 0.05f || autoZoomDurationMs <= 0L) {
                onStatus?.invoke("Choose a zoom target above the current zoom")
                return false
            }
        }
        val output = File(context.cacheDir, "ofxcam_video_${System.currentTimeMillis()}.mp4")
        val recorder = try {
            MediaRecorder().apply {
                if (includeAudio) setAudioSource(MediaRecorder.AudioSource.MIC)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                if (includeAudio) {
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(128_000)
                    setAudioSamplingRate(44_100)
                }
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setVideoSize(info.videoSize.width, info.videoSize.height)
                setVideoFrameRate(30)
                val pixels = info.videoSize.width.toLong() * info.videoSize.height
                val videoBitrate = when {
                    pixels >= 7_500_000L -> 40_000_000
                    pixels >= 2_000_000L -> 16_000_000
                    else -> 8_000_000
                }
                setVideoEncodingBitRate(videoBitrate)
                setOrientationHint(jpegOrientation())
                setOutputFile(output.absolutePath)
                prepare()
            }
        } catch (error: Exception) {
            output.delete()
            onStatus?.invoke("Video setup failed: ${error.message}")
            return false
        }
        mediaRecorder = recorder
        recordingFile = output
        runCatching { session?.stopRepeating() }
        runCatching { session?.close() }
        session = null
        try {
            val renderer = gpuRenderer ?: error("GPU preview renderer is unavailable")
            renderer.setSourceSize(info.videoSourceSize.width, info.videoSourceSize.height)
            renderer.attachEncoderSurface(recorder.surface)
        } catch (error: Exception) {
            gpuRenderer?.let { runCatching { it.setSourceSize(info.previewSize.width, info.previewSize.height) } }
            recorder.release()
            mediaRecorder = null
            recordingFile = null
            recordRequest = null
            output.delete()
            onStatus?.invoke("Video render setup failed: ${error.message}")
            createPreviewSession()
            return false
        }
        try {
            camera.createCaptureSession(listOf(preview), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configured: CameraCaptureSession) {
                    session = configured
                    try {
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                            addTarget(preview)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                            applyZoom(this, hardwareZoomFor(zoom))
                            gpuRenderer?.setZoom(digitalCropFor(zoom))
                        }
                        recordRequest = request
                        configured.setRepeatingRequest(request.build(), null, handler)
                        recorder.start()
                        if (autoZoomTarget != null) startAutoZoom(autoZoomTarget, autoZoomDurationMs)
                        onStatus?.invoke(if (autoZoomTarget != null) "Recording · smooth zoom-in" else "Recording video…")
                    } catch (error: Exception) {
                        onStatus?.invoke("Video recording could not start: ${error.message}")
                        gpuRenderer?.detachEncoderSurface()
                        runCatching { recorder.reset() }
                        recorder.release()
                        mediaRecorder = null
                        recordingFile = null
                        recordRequest = null
                        output.delete()
                        runCatching { gpuRenderer?.setSourceSize(info.previewSize.width, info.previewSize.height) }
                        createPreviewSession()
                    }
                }

                override fun onConfigureFailed(failed: CameraCaptureSession) {
                    onStatus?.invoke("Video session configuration failed")
                    gpuRenderer?.detachEncoderSurface()
                    recorder.release()
                    mediaRecorder = null
                    recordingFile = null
                    recordRequest = null
                    output.delete()
                    runCatching { gpuRenderer?.setSourceSize(info.previewSize.width, info.previewSize.height) }
                    createPreviewSession()
                }
            }, handler)
        } catch (error: Exception) {
            gpuRenderer?.detachEncoderSurface()
            recorder.release()
            mediaRecorder = null
            recordingFile = null
            recordRequest = null
            output.delete()
            runCatching { gpuRenderer?.setSourceSize(info.previewSize.width, info.previewSize.height) }
            onStatus?.invoke("Video session failed: ${error.message}")
            createPreviewSession()
            return false
        }
        return true
    }

    /** Start a zoom move while recording. Completing/stopping the move never stops recording. */
    fun startAutoZoom(
        target: Float,
        durationMs: Long = 5_000L,
        curve: ZoomCurve = ZoomCurve.LINEAR,
        pauseAtEndMs: Long = 300L,
        reverse: Boolean = false,
        cycles: Int = 1
    ): Boolean {
        val cameraHandler = handler ?: return false
        if (mediaRecorder == null || recordRequest == null) {
            onStatus?.invoke("Start video recording before Auto Zoom")
            return false
        }
        val info = deviceInfo ?: return false
        val start = zoom
        val end = target.coerceIn(info.zoomMin, info.zoomMax.coerceAtMost(18f))
        if (end <= start + 0.01f) {
            onStatus?.invoke("Choose an Auto Zoom target above the current zoom")
            return false
        }
        val config = runCatching {
            ZoomTrajectoryConfig(start, end, durationMs, pauseAtEndMs, reverse, cycles, curve)
        }.getOrElse {
            onStatus?.invoke("Invalid Auto Zoom settings: ${it.message}")
            return false
        }
        stopAutoZoom()
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val task = object : Runnable {
            override fun run() {
                if (mediaRecorder == null) {
                    zoomRamp = null
                    return
                }
                val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
                val value = ZoomTrajectory.valueAt(config, elapsed)
                if (value == null) {
                    zoom = if (reverse) start else end
                    applyZoom(recordRequest ?: return, hardwareZoomFor(zoom))
                    gpuRenderer?.setZoom(digitalCropFor(zoom))
                    runCatching { session?.setRepeatingRequest(recordRequest!!.build(), null, cameraHandler) }
                    zoomRamp = null
                    onStatus?.invoke("Auto Zoom complete · recording continues")
                    return
                }
                zoom = value
                val request = recordRequest ?: return
                applyZoom(request, hardwareZoomFor(zoom))
                gpuRenderer?.setZoom(digitalCropFor(zoom))
                runCatching { session?.setRepeatingRequest(request.build(), null, cameraHandler) }
                    .onFailure {
                        onStatus?.invoke("Auto Zoom update failed: ${it.message}")
                        stopAutoZoom()
                    }
                if (zoomRamp != null) cameraHandler.postDelayed(this, 16L)
            }
        }
        zoomRamp = task
        onStatus?.invoke("Auto Zoom running")
        cameraHandler.post(task)
        return true
    }

    /** Stop only the zoom animation; keep the current framing and video recording. */
    fun stopAutoZoom() {
        val wasRunning = zoomRamp != null
        zoomRamp?.let { handler?.removeCallbacks(it) }
        zoomRamp = null
        if (wasRunning && mediaRecorder != null) onStatus?.invoke("Auto Zoom stopped · recording continues")
    }

    fun stopVideoRecording() {
        stopAutoZoom()
        recordRequest = null
        val recorder = mediaRecorder ?: return
        val output = recordingFile
        gpuRenderer?.detachEncoderSurface()
        runCatching { session?.stopRepeating() }
        val saved = runCatching { recorder.stop() }.isSuccess
        runCatching { recorder.reset() }
        runCatching { recorder.release() }
        mediaRecorder = null
        recordingFile = null
        runCatching { session?.close() }
        session = null
        deviceInfo?.let { info ->
            runCatching { gpuRenderer?.setSourceSize(info.previewSize.width, info.previewSize.height) }
                .onFailure { onStatus?.invoke("Preview resolution restore failed: ${it.message}") }
        }
        if (saved && output != null && output.exists() && output.length() > 0L) {
            onVideoSaved?.invoke(output)
            onStatus?.invoke("Video saved")
        } else {
            output?.delete()
            onStatus?.invoke("Recording was too short or could not be saved")
        }
        createPreviewSession()
    }

    private fun jpegOrientation(): Int {
        val cameraId = deviceInfo?.logicalCameraId ?: return 0
        val sensor = manager.getCameraCharacteristics(cameraId)
            .get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        val rotation = (context as? Activity)?.display?.rotation ?: Surface.ROTATION_0
        val degrees = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return (sensor - degrees + 360) % 360
    }

    private fun startThread() {
        if (thread != null) return
        thread = HandlerThread("ofxcam-camera").also {
            it.start()
            handler = Handler(it.looper)
        }
    }

    fun stop() {
        stopAutoZoom()
        recordRequest = null
        mediaRecorder?.let { recorder ->
            runCatching { recorder.stop() }
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
        }
        mediaRecorder = null
        recordingFile?.delete()
        recordingFile = null
        runCatching { session?.stopRepeating() }
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
        runCatching { imageReader?.close() }
        imageReader = null
        previewRequest = null
        gpuRenderer?.release()
        gpuRenderer = null
        previewSurface = null
        displaySurface = null
        opening = false
        thread?.quitSafely()
        runCatching { thread?.join(500) }
        thread = null
        handler = null
    }
}
