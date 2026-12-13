package com.mechxcel.ofxcam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import kotlin.math.max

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
    val jpegSize: Size,
    val physicalLenses: List<PhysicalLensInfo>,
    val burstSupported: Boolean,
    val rawSupported: Boolean
)

/**
 * Initial Camera2 preview/still-capture controller. Uses the logical rear camera and
 * asks the HAL for a zoom ratio. It does not yet calibrate 0.5/1/3x physical transitions.
 */
class Camera2Controller(private val context: Context) {
    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewRequest: CaptureRequest.Builder? = null
    private var previewSurface: Surface? = null
    private var imageReader: ImageReader? = null
    private var deviceInfo: DeviceInfo? = null
    private var opening = false
    private var zoom = 1f
    var onStatus: ((String) -> Unit)? = null
    var onPhotoSaved: ((ByteArray) -> Unit)? = null

    fun inspectBackCamera(): DeviceInfo {
        val id = manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
            ?: error("No rear camera found")
        val c = manager.getCameraCharacteristics(id)
        val range = c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: error("No stream configuration map")
        val jpeg = map.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height }
            ?: error("No JPEG output size")
        val physicalIds = c.physicalCameraIds
        val lenses = physicalIds.mapNotNull { physicalId ->
            runCatching {
                val pc = manager.getCameraCharacteristics(physicalId)
                PhysicalLensInfo(
                    physicalId,
                    pc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.toList().orEmpty(),
                    pc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.width ?: 0f,
                    pc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)?.height ?: 0f
                )
            }.getOrNull()
        }
        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toList().orEmpty()
        return DeviceInfo(
            id, range?.lower ?: 1f, range?.upper ?: 10f, jpeg, lenses,
            caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE),
            caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        ).also { deviceInfo = it }
    }

    @SuppressLint("MissingPermission")
    fun start(holder: SurfaceHolder) {
        val surface = holder.surface
        if (!surface.isValid) return
        // Compose may call AndroidView.update repeatedly; don't reopen an active camera.
        if (previewSurface === surface && (opening || device != null)) return
        stop()
        startThread()
        val info = runCatching { deviceInfo ?: inspectBackCamera() }.getOrElse {
            onStatus?.invoke("Camera inspection failed: ${it.message}")
            return
        }
        previewSurface = surface
        opening = true
        val size = info.jpegSize
        imageReader = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 3).apply {
            setOnImageAvailableListener({ reader ->
                val image = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                val buffer = image.planes[0].buffer
                val bytes = ByteArray(buffer.remaining())
                buffer.get(bytes)
                image.close()
                onPhotoSaved?.invoke(bytes)
            }, handler)
        }
        try {
            manager.openCamera(info.logicalCameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    opening = false
                    device = camera
                    createPreviewSession()
                    onStatus?.invoke("Camera ready · ${info.jpegSize.width}×${info.jpegSize.height}")
                }
                override fun onDisconnected(camera: CameraDevice) {
                    opening = false
                    camera.close(); device = null
                    onStatus?.invoke("Camera disconnected")
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    opening = false
                    camera.close(); device = null
                    onStatus?.invoke("Camera error ($error)")
                }
            }, handler)
        } catch (e: SecurityException) {
            opening = false
            onStatus?.invoke("Camera permission required")
        }
    }

    private fun createPreviewSession() {
        val cam = device ?: return
        val preview = previewSurface ?: return
        val readerSurface = imageReader?.surface ?: return
        try {
            previewRequest = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(preview)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                applyZoom(this, zoom)
            }
            cam.createCaptureSession(listOf(preview, readerSurface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configured: CameraCaptureSession) {
                    session = configured
                    runCatching { configured.setRepeatingRequest(previewRequest!!.build(), null, handler) }
                    onStatus?.invoke("Live preview")
                }
                override fun onConfigureFailed(failed: CameraCaptureSession) {
                    onStatus?.invoke("Preview configuration failed")
                }
            }, handler)
        } catch (e: Exception) {
            onStatus?.invoke("Preview error: ${e.message}")
        }
    }

    fun setZoom(requested: Float) {
        val info = deviceInfo ?: return
        val z = requested.coerceIn(max(.5f, info.zoomMin), info.zoomMax.coerceAtMost(18f))
        zoom = z
        val builder = previewRequest ?: return
        applyZoom(builder, z)
        runCatching { session?.setRepeatingRequest(builder.build(), null, handler) }
    }

    private fun applyZoom(builder: CaptureRequest.Builder, value: Float) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val info = deviceInfo ?: return
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, value.coerceIn(info.zoomMin, info.zoomMax))
        } else {
            val c = manager.getCameraCharacteristics(deviceInfo?.logicalCameraId ?: return)
            val rect = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
            val cropW = (rect.width() / value).toInt().coerceAtLeast(1)
            val cropH = (rect.height() / value).toInt().coerceAtLeast(1)
            val left = rect.centerX() - cropW / 2
            val top = rect.centerY() - cropH / 2
            builder.set(CaptureRequest.SCALER_CROP_REGION, android.graphics.Rect(left, top, left + cropW, top + cropH))
        }
    }

    fun capturePhoto() {
        val cam = device ?: return
        val activeSession = session ?: return
        val reader = imageReader ?: return
        try {
            val request = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(reader.surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                applyZoom(this, zoom)
                set(CaptureRequest.JPEG_ORIENTATION, 90)
            }
            activeSession.capture(request.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                    onStatus?.invoke("Photo captured")
                }
            }, handler)
        } catch (e: Exception) {
            onStatus?.invoke("Capture failed: ${e.message}")
        }
    }

    private fun startThread() {
        thread = HandlerThread("ofxcam-camera").also { it.start(); handler = Handler(it.looper) }
    }

    fun stop() {
        runCatching { session?.stopRepeating() }
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
        runCatching { imageReader?.close() }
        imageReader = null
        previewRequest = null
        previewSurface = null
        opening = false
        thread?.quitSafely()
        runCatching { thread?.join() }
        thread = null
        handler = null
    }
}
