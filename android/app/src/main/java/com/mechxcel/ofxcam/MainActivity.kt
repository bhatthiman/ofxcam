package com.mechxcel.ofxcam

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.ImageDecoder
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.content.ContentUris
import android.util.Size
import java.io.File
import android.view.Surface
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.mechxcel.ofxcam.camera.Camera2Controller
import com.mechxcel.ofxcam.camera.ZoomCurve
import com.mechxcel.ofxcam.effects.CreativeEffects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val Ink = Color(0xFF101820)
private val Panel = Color(0xFF1B2A34)
private val Mint = Color(0xFF91D5C3)

class MainActivity : ComponentActivity() {
    private lateinit var cameraController: Camera2Controller
    private var permissionGranted by mutableStateOf(false)
    private var audioPermissionGranted by mutableStateOf(false)
    private var cameraStatus by mutableStateOf("Camera permission required")

    private val requestCamera = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        permissionGranted = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        audioPermissionGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        cameraStatus = if (permissionGranted) "Starting camera…" else "Camera permission denied"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraController = Camera2Controller(this).apply {
            onStatus = { message -> runOnUiThread { cameraStatus = message } }
            onPhotoSaved = { bytes ->
                lifecycleScope.launch(Dispatchers.IO) {
                    val result = savePhoto(bytes)
                    withContext(Dispatchers.Main) { cameraStatus = result }
                }
            }
            onVideoSaved = { file ->
                lifecycleScope.launch(Dispatchers.IO) {
                    val result = saveVideo(file)
                    file.delete()
                    withContext(Dispatchers.Main) { cameraStatus = result }
                }
            }
        }
        permissionGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        audioPermissionGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        setContent {
            OfxcamApp(
                controller = cameraController,
                hasPermission = permissionGranted,
                audioPermissionGranted = audioPermissionGranted,
                status = cameraStatus,
                onRequestPermission = { requestCamera.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }
            )
        }
    }

    private fun savePhoto(bytes: ByteArray): String {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "ofxcam_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ofxcam")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri: Uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return "Photo save failed"
        return try {
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("Unable to open image destination")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            "Photo saved to Pictures/ofxcam"
        } catch (error: Exception) {
            contentResolver.delete(uri, null, null)
            "Photo save failed: ${error.message}"
        }
    }

    private fun saveVideo(file: File): String {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "ofxcam_video_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/ofxcam")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return "Video save failed"
        return try {
            file.inputStream().use { input ->
                contentResolver.openOutputStream(uri)?.use { output -> input.copyTo(output) }
                    ?: error("Unable to open video destination")
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            "Video saved to Movies/ofxcam"
        } catch (error: Exception) {
            contentResolver.delete(uri, null, null)
            "Video save failed: ${error.message}"
        }
    }

    override fun onDestroy() {
        if (::cameraController.isInitialized) cameraController.stop()
        super.onDestroy()
    }
}

private enum class Tab(val label: String) { Capture("Capture"), Zoom("Zoom"), Effects("Effects"), Studio("Studio"), Gallery("Gallery") }

@Composable private fun OfxcamApp(
    controller: Camera2Controller,
    hasPermission: Boolean,
    audioPermissionGranted: Boolean,
    status: String,
    onRequestPermission: () -> Unit
) {
    var tab by remember { mutableStateOf(Tab.Capture) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var effect by remember { mutableStateOf("Zoom Burst") }
    var simple by remember { mutableStateOf(true) }
    var intensity by remember { mutableFloatStateOf(.243f) }
    var centreX by remember { mutableFloatStateOf(.5f) }
    var centreY by remember { mutableFloatStateOf(.5f) }
    var mode by remember { mutableStateOf("PHOTO") }
    MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Ink, surface = Panel)) {
        Scaffold(containerColor = Ink, bottomBar = {
            NavigationBar(containerColor = Ink) {
                Tab.entries.forEach { t ->
                    val icon = when(t) { Tab.Capture -> Icons.Default.CameraAlt; Tab.Zoom -> Icons.Default.ZoomIn; Tab.Effects -> Icons.Default.AutoAwesome; Tab.Studio -> Icons.Default.Tune; Tab.Gallery -> Icons.Default.PhotoLibrary }
                    NavigationBarItem(selected = tab == t, onClick = {
                        if (controller.isVideoRecording) controller.stopVideoRecording()
                        tab = t
                    }, icon = { Icon(icon, t.label) }, label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Mint, selectedTextColor = Mint, indicatorColor = Panel, unselectedIconColor = Color.LightGray, unselectedTextColor = Color.LightGray))
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("ofxcam", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.size(48.dp))
                }
                when(tab) {
                    Tab.Capture -> CaptureScreen(controller, hasPermission, audioPermissionGranted, status, zoom, { value -> zoom = controller.setZoom(value) }, mode, { mode = it }, onRequestPermission, onOpenGallery = { tab = Tab.Gallery })
                    Tab.Zoom -> ZoomScreen(zoom, { value -> zoom = controller.setZoom(value) })
                    Tab.Effects -> EffectScreen(false, effect, { effect = it; intensity = if (it == "Spin") .1143f else .243f }, simple, { simple = it }, intensity, { intensity = it }, centreX, { centreX = it }, centreY, { centreY = it })
                    Tab.Studio -> EffectScreen(true, effect, { effect = it; intensity = if (it == "Spin") .1143f else .243f }, simple, { simple = it }, intensity, { intensity = it }, centreX, { centreX = it }, centreY, { centreY = it })
                    Tab.Gallery -> GalleryScreen()
                }
            }
        }
    }
}

@Composable private fun CameraPreview(controller: Camera2Controller, enabled: Boolean, modifier: Modifier = Modifier) {
    val enabledState = rememberUpdatedState(enabled)
    val outputSurface = remember { mutableStateOf<Surface?>(null) }
    val textureView = remember { mutableStateOf<TextureView?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).also { view ->
                textureView.value = view
                view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        if (!enabledState.value) return
                        runCatching {
                            val info = controller.inspectBackCamera()
                            surface.setDefaultBufferSize(info.previewSize.width, info.previewSize.height)
                            configurePreviewTransform(view, info.previewSize, info.sensorOrientation)
                            Surface(surface).also {
                                outputSurface.value = it
                                controller.start(it)
                            }
                        }.onFailure { /* Camera controller reports detailed startup errors. */ }
                    }

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                        runCatching { controller.inspectBackCamera().let { configurePreviewTransform(view, it.previewSize, it.sensorOrientation) } }
                    }

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        controller.stop()
                        outputSurface.value = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        },
        update = { view ->
            if (enabledState.value && view.isAvailable && outputSurface.value == null) {
                runCatching {
                    val info = controller.inspectBackCamera()
                    view.surfaceTexture?.setDefaultBufferSize(info.previewSize.width, info.previewSize.height)
                    configurePreviewTransform(view, info.previewSize, info.sensorOrientation)
                    Surface(view.surfaceTexture).also {
                        outputSurface.value = it
                        controller.start(it)
                    }
                }
            }
        }
    )

    DisposableEffect(Unit) {
        onDispose {
            controller.stop()
            outputSurface.value = null
            textureView.value = null
        }
    }
}

private fun configurePreviewTransform(view: TextureView, previewSize: Size, sensorOrientation: Int) {
    val width = view.width
    val height = view.height
    if (width == 0 || height == 0) return
    val displayRotation = view.display?.rotation ?: Surface.ROTATION_0
    val displayDegrees = when (displayRotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }
    val relativeRotation = (sensorOrientation - displayDegrees + 360) % 360
    val matrix = Matrix()
    val viewRect = RectF(0f, 0f, width.toFloat(), height.toFloat())
    val bufferRect = if (relativeRotation == 90 || relativeRotation == 270) {
        RectF(0f, 0f, previewSize.height.toFloat(), previewSize.width.toFloat())
    } else {
        RectF(0f, 0f, previewSize.width.toFloat(), previewSize.height.toFloat())
    }
    val cx = viewRect.centerX()
    val cy = viewRect.centerY()
    bufferRect.offset(cx - bufferRect.centerX(), cy - bufferRect.centerY())
    matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL)
    val scale = maxOf(
        height.toFloat() / bufferRect.height(),
        width.toFloat() / bufferRect.width()
    )
    matrix.postScale(scale, scale, cx, cy)
    matrix.postRotate(relativeRotation.toFloat(), cx, cy)
    view.setTransform(matrix)
}

@Composable private fun CaptureScreen(
    controller: Camera2Controller,
    hasPermission: Boolean,
    audioPermissionGranted: Boolean,
    status: String,
    zoom: Float,
    onZoom: (Float) -> Unit,
    mode: String,
    onMode: (String) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenGallery: () -> Unit
) {
    val context = LocalContext.current
    val zoomPrefs = remember { context.getSharedPreferences("auto_zoom_settings", Context.MODE_PRIVATE) }
    var recording by remember { mutableStateOf(false) }
    var autoZoomEnabled by remember { mutableStateOf(true) }
    var zoomTarget by remember { mutableFloatStateOf(zoomPrefs.getFloat("target", 3f)) }
    var zoomDuration by remember { mutableFloatStateOf(zoomPrefs.getFloat("duration", 5f)) }
    var zoomPause by remember { mutableFloatStateOf(zoomPrefs.getFloat("pause", 0.3f)) }
    var zoomReverse by remember { mutableStateOf(zoomPrefs.getBoolean("reverse", true)) }
    var zoomCycles by remember { mutableIntStateOf(zoomPrefs.getInt("cycles", 1).coerceIn(1, 5)) }
    var zoomCurve by remember { mutableStateOf(runCatching { ZoomCurve.valueOf(zoomPrefs.getString("curve", "LINEAR") ?: "LINEAR") }.getOrDefault(ZoomCurve.LINEAR)) }
    var curveMenuExpanded by remember { mutableStateOf(false) }
    var autoZoomRunning by remember { mutableStateOf(false) }
    LaunchedEffect(zoomTarget, zoomDuration, zoomPause, zoomReverse, zoomCycles, zoomCurve) {
        zoomPrefs.edit()
            .putFloat("target", zoomTarget)
            .putFloat("duration", zoomDuration)
            .putFloat("pause", zoomPause)
            .putBoolean("reverse", zoomReverse)
            .putInt("cycles", zoomCycles)
            .putString("curve", zoomCurve.name)
            .apply()
    }
    LaunchedEffect(status) {
        if (!status.startsWith("Auto Zoom") && (status.contains("failed", ignoreCase = true) || status.contains("could not start", ignoreCase = true))) recording = false
        if (status.startsWith("Recording")) recording = true
        if (status == "Video saved" || status.startsWith("Recording was")) { recording = false; autoZoomRunning = false }
        if (status.startsWith("Auto Zoom complete") || status.startsWith("Auto Zoom stopped") || status.startsWith("Auto Zoom update failed")) autoZoomRunning = false
        if (status == "Auto Zoom running") autoZoomRunning = true
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("REAR CAMERA", color = Color.Gray, style = MaterialTheme.typography.labelLarge)
            Text(if (mode == "PHOTO") "PHOTO" else "VIDEO", color = Mint, style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF263640), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            if (hasPermission) {
                CameraPreview(controller, true, Modifier.fillMaxSize())
            } else {
                Button(onClick = onRequestPermission) { Text("Allow camera access") }
            }
        }
        Text("ZOOM  ${"%.1f".format(zoom)}×", color = Color.White, fontWeight = FontWeight.SemiBold)
        Slider(value = zoom, onValueChange = onZoom, valueRange = .5f..18f, enabled = !recording)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(.5f, 1f, 3f, 6f, 9f, 18f).forEach { z ->
                TextButton(onClick = { onZoom(z) }, enabled = !recording) { Text("${z}×", color = if (zoom == z) Mint else Color.White) }
            }
        }
        if (mode == "VIDEO") {
            Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = autoZoomEnabled, onCheckedChange = { autoZoomEnabled = it }, enabled = !recording)
                        Column(Modifier.weight(1f)) {
                            Text("Automatic smooth zoom-in", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("Set the zoom move, then trigger it during recording", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (autoZoomEnabled) {
                        Text("Zoom target · ${"%.1f".format(zoomTarget)}×", color = Mint)
                        Slider(
                            value = zoomTarget.coerceIn(1f, 18f),
                            onValueChange = { zoomTarget = it },
                            valueRange = 1f..18f,
                            enabled = !recording
                        )
                        if (zoomTarget <= zoom + 0.05f) {
                            Text("Select a target above the current zoom (${"%.1f".format(zoom)}×).", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Zoom duration · ${zoomDuration.roundToInt()} seconds per direction", color = Mint)
                        Slider(value = zoomDuration, onValueChange = { zoomDuration = it }, valueRange = 2f..12f, enabled = !recording)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Curve", color = Color.White, modifier = Modifier.weight(1f))
                            Box {
                                TextButton(onClick = { curveMenuExpanded = true }, enabled = !recording) {
                                    Text(zoomCurve.name.replace('_', ' '), color = Mint)
                                }
                                DropdownMenu(expanded = curveMenuExpanded, onDismissRequest = { curveMenuExpanded = false }) {
                                    ZoomCurve.entries.forEach { curve ->
                                        DropdownMenuItem(
                                            text = { Text(curve.name.replace('_', ' ')) },
                                            onClick = { zoomCurve = curve; curveMenuExpanded = false }
                                        )
                                    }
                                }
                            }
                        }
                        Text("Pause at target · ${"%.1f".format(zoomPause)} s", color = Mint)
                        Slider(value = zoomPause, onValueChange = { zoomPause = it }, valueRange = 0f..3f, enabled = !recording)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = zoomReverse, onCheckedChange = { zoomReverse = it }, enabled = !recording)
                            Text("Reverse to starting zoom", color = Color.White)
                        }
                        Text("Cycles · $zoomCycles", color = Mint)
                        Slider(value = zoomCycles.toFloat(), onValueChange = { zoomCycles = it.roundToInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3, enabled = !recording)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onOpenGallery) { Icon(Icons.Default.PhotoLibrary, "Open gallery", tint = Color.White) }
            SingleChoiceSegmentedButtonRow {
                listOf("PHOTO", "VIDEO").forEachIndexed { i, value ->
                    SegmentedButton(selected = mode == value, onClick = {
                        if (recording && mode == "VIDEO") {
                            controller.stopVideoRecording()
                            recording = false
                        }
                        onMode(value)
                    }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(value) }
                }
            }
            IconButton(onClick = {
                if (hasPermission) {
                    if (mode == "PHOTO") controller.capturePhoto()
                    else if (recording) {
                        controller.stopVideoRecording()
                        recording = false
                    } else {
                        recording = controller.startVideoRecording(includeAudio = audioPermissionGranted)
                        autoZoomRunning = false
                    }
                }
            }) {
                Box(
                    Modifier.size(62.dp).border(3.dp, Color.White, CircleShape).padding(6.dp)
                        .background(if (mode == "VIDEO") Color.Red else Color.White, CircleShape)
                )
            }
            Spacer(Modifier.size(48.dp))
        }
        if (mode == "VIDEO" && recording && autoZoomEnabled) {
            Button(
                onClick = {
                    if (autoZoomRunning) {
                        controller.stopAutoZoom()
                        autoZoomRunning = false
                    } else {
                        autoZoomRunning = controller.startAutoZoom(
                            target = maxOf(zoomTarget, zoom + 0.2f),
                            durationMs = (zoomDuration * 1000f).toLong(),
                            curve = zoomCurve,
                            pauseAtEndMs = (zoomPause * 1000f).toLong(),
                            reverse = zoomReverse,
                            cycles = zoomCycles
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (autoZoomRunning) "Stop Auto Zoom" else "Start Auto Zoom")
            }
        }
        Text(status, color = Mint, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        if (mode == "VIDEO") {
            Text(
                if (recording && autoZoomRunning) "● REC · Auto Zoom running · recording continues"
                else if (recording) "● REC · Tap Auto Zoom to start the move; tap red to stop recording"
                else if (autoZoomEnabled) "Tap red to start recording, then tap Start Auto Zoom"
                else "Tap the red shutter to record normal video",
                color = if (recording) Color.Red else Color.Gray,
                style = MaterialTheme.typography.bodySmall
            )
            if (!audioPermissionGranted) {
                Text("Video will be silent without microphone access.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onRequestPermission) { Text("Enable microphone") }
            }
        }
    }
}

@Composable private fun ZoomScreen(zoom: Float, onZoom: (Float) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("ZOOM CONTROL", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${"%.2f".format(zoom)}×", color = Color.White, style = MaterialTheme.typography.displayMedium)
                Text(lensLabel(zoom), color = Mint)
            }
        }
        Slider(value = zoom, onValueChange = onZoom, valueRange = .5f..18f)
        listOf("Ultra-wide" to "0.5× – 1.2×", "Main camera" to "1× – 3×", "Periscope" to "3× – 9×", "Digital" to "9× – 18×").forEach { (name, range) ->
            Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(name, color = Color.White); Text(range, color = Mint) }
            }
        }
        Text("Lens boundaries are target ranges pending device calibration.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
    }
}
private fun lensLabel(z: Float) = when { z < 1f -> "ULTRA-WIDE"; z < 3f -> "MAIN CAMERA"; z < 9f -> "PERISCOPE"; else -> "DIGITAL ZOOM" }

@Composable private fun EffectScreen(
    studio: Boolean,
    selected: String,
    onSelected: (String) -> Unit,
    simple: Boolean,
    onSimple: (Boolean) -> Unit,
    intensity: Float,
    onIntensity: (Float) -> Unit,
    centreX: Float,
    onCentreX: (Float) -> Unit,
    centreY: Float,
    onCentreY: (Float) -> Unit
) {
    val effects = if (studio) {
        listOf("Zoom Burst", "Spiral Zoom Burst", "Spin", "Strobo", "Echo", "Portrait Blur", "Long Exposure", "Motion Sequence", "Motion Trails", "Kaleidoscope", "Timelapse", "Slow Motion")
    } else {
        listOf("Zoom Burst", "Spiral Zoom Burst", "Spin", "Strobo", "Echo")
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var processedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var outward by remember { mutableStateOf(false) }
    var clockwise by remember { mutableStateOf(true) }
    var frameCount by remember { mutableIntStateOf(if (selected == "Spin") 24 else 72) }
    var message by remember { mutableStateOf("Import an image to begin.") }

    LaunchedEffect(selected) { frameCount = if (selected == "Spin") 24 else 72; outward = false; clockwise = true }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                val result = runCatching { decodeStudioImage(context, uri) }
                result.onSuccess {
                    sourceBitmap = it
                    processedBitmap = null
                    message = "Image loaded · ${it.width}×${it.height}"
                }.onFailure { message = "Import failed: ${it.message}" }
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (studio) "STUDIO" else "LIVE EFFECTS", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            if (studio) "Import a still image, apply an effect, then save the result."
            else "Live computational capture is not connected yet. Use Studio for single-image processing.",
            color = Color.Gray
        )

        if (studio) {
            Button(onClick = { importLauncher.launch("image/*") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.FileOpen, null)
                Spacer(Modifier.width(8.dp))
                Text("Import image")
            }
            val preview = processedBitmap ?: sourceBitmap
            if (preview != null) {
                EffectCentrePreview(
                    bitmap = preview,
                    centreX = centreX,
                    centreY = centreY,
                    onCentreChange = { x, y -> onCentreX(x); onCentreY(y) }
                )
            }
            Text(message, color = Mint, style = MaterialTheme.typography.bodySmall)
        }

        effects.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { name ->
                    Card(
                        onClick = { onSelected(name) },
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = if (selected == name) Color(0xFF29463F) else Panel)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Icon(Icons.Default.AutoAwesome, null, tint = Mint)
                            Spacer(Modifier.height(6.dp))
                            Text(name, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        HorizontalDivider(color = Color.DarkGray)
        Text(selected.uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = simple, onClick = { onSimple(true) }, label = { Text("Simple") })
            FilterChip(selected = !simple, onClick = { onSimple(false) }, label = { Text("Advanced") })
        }
        if (studio && sourceBitmap != null) {
            Text("Tap or drag the target on the image to set effect centre.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        }
        Text("Effect centre · X ${"%.2f".format(centreX)} · Y ${"%.2f".format(centreY)}", color = Color.White)
        Text(if (selected == "Spin") "Rotation angle" else "Effect strength", color = Color.White)
        Slider(value = intensity, onValueChange = onIntensity)
        if (selected == "Spin") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = clockwise, onClick = { clockwise = true }, label = { Text("Clockwise") })
                FilterChip(selected = !clockwise, onClick = { clockwise = false }, label = { Text("Anticlockwise") })
            }
        } else if (selected == "Zoom Burst" || selected == "Spiral Zoom Burst") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !outward, onClick = { outward = false }, label = { Text("Inward") })
                FilterChip(selected = outward, onClick = { outward = true }, label = { Text("Outward") })
            }
        }
        if (!simple) {
            Text("Frames · $frameCount", color = Color.White)
            Slider(
                value = frameCount.toFloat(),
                onValueChange = { frameCount = it.roundToInt() },
                valueRange = if (selected == "Spin") 4f..120f else 24f..120f
            )
            Text("Multi-image registration and centre lock are being developed separately.", color = Color.Gray)
        }

        if (studio) {
            val supported = selected in listOf("Zoom Burst", "Spiral Zoom Burst", "Spin")
            Button(
                onClick = {
                    val input = sourceBitmap
                    if (input != null && !busy && supported) {
                        busy = true
                        scope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.Default) {
                                    val centre = CreativeEffects.Centre(centreX, centreY)
                                    when (selected) {
                                        "Zoom Burst" -> CreativeEffects.zoomBurst(
                                            input, centre, strength = 1.15f + intensity * 1.85f, iterations = frameCount, outward = outward
                                        )
                                        "Spiral Zoom Burst" -> CreativeEffects.spiralZoomBurst(
                                            input, centre, zoomStrength = 1.15f + intensity * 1.85f, iterations = frameCount, outward = outward
                                        )
                                        "Spin" -> CreativeEffects.spin(
                                            input, centre, angleDegrees = 5f + intensity * 175f, iterations = frameCount, clockwise = clockwise
                                        )
                                        else -> error("Effect is not implemented yet")
                                    }
                                }
                            }
                            result.onSuccess {
                                processedBitmap = it
                                message = "Effect applied · ${it.width}×${it.height}"
                            }.onFailure { message = "Processing failed: ${it.message}" }
                            busy = false
                        }
                    }
                },
                enabled = sourceBitmap != null && !busy && selected in listOf("Zoom Burst", "Spiral Zoom Burst", "Spin"),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.AutoAwesome, null)
                Spacer(Modifier.width(8.dp))
                Text(if (busy) "Processing…" else "Apply effect")
            }
            OutlinedButton(
                onClick = {
                    val output = processedBitmap
                    if (output != null && !busy) {
                        busy = true
                        scope.launch {
                            message = withContext(Dispatchers.IO) { saveStudioImage(context, output) }
                            busy = false
                        }
                    }
                },
                enabled = processedBitmap != null && !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Save, null)
                Spacer(Modifier.width(8.dp))
                Text("Save processed image")
            }
            if (selected !in listOf("Zoom Burst", "Spiral Zoom Burst", "Spin")) {
                Text("This effect is listed in the roadmap but is not implemented yet.", color = Color.Gray)
            }
        }
    }
}

@Composable
private fun EffectCentrePreview(
    bitmap: Bitmap,
    centreX: Float,
    centreY: Float,
    onCentreChange: (Float, Float) -> Unit
) {
    Box(
        Modifier.fillMaxWidth()
            .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())
            .clip(RoundedCornerShape(12.dp))
            .pointerInput(bitmap.width, bitmap.height) {
                detectTapGestures { point ->
                    onCentreChange((point.x / size.width).coerceIn(0f, 1f), (point.y / size.height).coerceIn(0f, 1f))
                }
            }
            .pointerInput(bitmap.width, bitmap.height) {
                detectDragGestures { change, _ ->
                    change.consume()
                    onCentreChange((change.position.x / size.width).coerceIn(0f, 1f), (change.position.y / size.height).coerceIn(0f, 1f))
                }
            }
    ) {
        Image(bitmap.asImageBitmap(), "Effect preview; tap or drag to position the centre", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * centreX.coerceIn(0f, 1f)
            val cy = size.height * centreY.coerceIn(0f, 1f)
            val radius = 18.dp.toPx()
            val stroke = 2.dp.toPx()
            val point = androidx.compose.ui.geometry.Offset(cx, cy)
            drawCircle(Color.Black.copy(alpha = 0.55f), radius + 3.dp.toPx(), point, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke + 2.dp.toPx()))
            drawCircle(Mint, radius, point, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            drawLine(Mint, androidx.compose.ui.geometry.Offset(cx - radius * 1.6f, cy), androidx.compose.ui.geometry.Offset(cx + radius * 1.6f, cy), stroke)
            drawLine(Mint, androidx.compose.ui.geometry.Offset(cx, cy - radius * 1.6f), androidx.compose.ui.geometry.Offset(cx, cy + radius * 1.6f), stroke)
            drawCircle(Mint, 3.dp.toPx(), point)
        }
    }
}

private suspend fun decodeStudioImage(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = false
        val maxDimension = maxOf(info.size.width, info.size.height)
        if (maxDimension > 4096) {
            val scale = 4096f / maxDimension
            decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
        }
    }
}

private fun saveStudioImage(context: Context, bitmap: Bitmap): String {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "ofxcam_edit_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ofxcam/Processed")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: return "Save failed: media store unavailable"
    return try {
        val written = context.contentResolver.openOutputStream(uri)?.use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)
        } ?: false
        check(written) { "Could not encode JPEG" }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        "Saved to Pictures/ofxcam/Processed"
    } catch (error: Exception) {
        context.contentResolver.delete(uri, null, null)
        "Save failed: ${error.message}"
    }
}

private data class GalleryEntry(val uri: Uri, val name: String, val dateAdded: Long)

@Composable private fun GalleryScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<GalleryEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Your ofxcam captures and edits appear here.") }
    var selected by remember { mutableStateOf<Bitmap?>(null) }
    var selectedName by remember { mutableStateOf("") }

    suspend fun refresh() {
        loading = true
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val rows = mutableListOf<GalleryEntry>()
                val projection = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED
                )
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?",
                    arrayOf("Pictures/ofxcam%"),
                    "${MediaStore.Images.Media.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idColumn)
                        rows += GalleryEntry(
                            ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id),
                            cursor.getString(nameColumn) ?: "ofxcam image",
                            cursor.getLong(dateColumn)
                        )
                    }
                }
                rows
            }
        }
        result.onSuccess {
            entries = it
            message = if (it.isEmpty()) "No ofxcam images yet. Capture a photo or save an edit first." else "${it.size} image(s)"
        }.onFailure { message = "Gallery could not load: ${it.message}" }
        loading = false
    }

    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("GALLERY", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = { scope.launch { refresh() } }, enabled = !loading) {
                Icon(Icons.Default.Refresh, "Refresh gallery", tint = Mint)
            }
        }
        Text(message, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
        if (loading && entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Mint) }
        } else if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.PhotoLibrary, null, tint = Color.Gray, modifier = Modifier.size(42.dp))
                    Text("No saved images", color = Color.LightGray)
                    Text("Capture or process an image to populate your gallery.", color = Color.Gray)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(entries, key = { it.uri.toString() }) { entry ->
                    Card(
                        onClick = {
                            scope.launch {
                                val bitmap = runCatching { decodeStudioImage(context, entry.uri) }
                                bitmap.onSuccess {
                                    selected = it
                                    selectedName = entry.name
                                }.onFailure { message = "Could not open image: ${it.message}" }
                            }
                        },
                        colors = CardDefaults.cardColors(containerColor = Panel)
                    ) {
                        Column {
                            var thumbnail by remember(entry.uri) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(entry.uri) {
                                thumbnail = withContext(Dispatchers.IO) {
                                    runCatching {
                                        context.contentResolver.loadThumbnail(entry.uri, Size(360, 360), null)
                                    }.getOrNull()
                                }
                            }
                            if (thumbnail != null) {
                                Image(
                                    bitmap = thumbnail!!.asImageBitmap(),
                                    contentDescription = entry.name,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Image, null, tint = Color.Gray)
                                }
                            }
                            Text(
                                entry.name,
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(5.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (selected != null) {
        Dialog(onDismissRequest = { selected = null }) {
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(selectedName, color = Color.White, maxLines = 1)
                    Image(
                        bitmap = selected!!.asImageBitmap(),
                        contentDescription = selectedName,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                        contentScale = ContentScale.Fit
                    )
                    Button(onClick = { selected = null }, modifier = Modifier.fillMaxWidth()) { Text("Close") }
                }
            }
        }
    }
}
