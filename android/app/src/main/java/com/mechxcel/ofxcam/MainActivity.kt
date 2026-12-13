package com.mechxcel.ofxcam

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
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
import com.mechxcel.ofxcam.camera.Camera2Controller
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
    private var cameraStatus by mutableStateOf("Camera permission required")

    private val requestCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionGranted = granted
        cameraStatus = if (granted) "Starting camera…" else "Camera permission denied"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraController = Camera2Controller(this).apply {
            onStatus = { message -> runOnUiThread { cameraStatus = message } }
            onPhotoSaved = { bytes -> runOnUiThread { cameraStatus = savePhoto(bytes) } }
        }
        permissionGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        setContent {
            OfxcamApp(
                controller = cameraController,
                hasPermission = permissionGranted,
                status = cameraStatus,
                onRequestPermission = { requestCamera.launch(Manifest.permission.CAMERA) }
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

    override fun onDestroy() {
        if (::cameraController.isInitialized) cameraController.stop()
        super.onDestroy()
    }
}

private enum class Tab(val label: String) { Capture("Capture"), Zoom("Zoom"), Effects("Effects"), Studio("Studio"), Gallery("Gallery") }

@Composable private fun OfxcamApp(
    controller: Camera2Controller,
    hasPermission: Boolean,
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
                    NavigationBarItem(selected = tab == t, onClick = { tab = t }, icon = { Icon(icon, t.label) }, label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Mint, selectedTextColor = Mint, indicatorColor = Panel, unselectedIconColor = Color.LightGray, unselectedTextColor = Color.LightGray))
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("ofxcam", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
                    IconButton(onClick = { tab = Tab.Gallery }) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) }
                }
                when(tab) {
                    Tab.Capture -> CaptureScreen(controller, hasPermission, status, zoom, { value -> zoom = controller.setZoom(value) }, mode, { mode = it }, onRequestPermission)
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
    val previewView = remember { mutableStateOf<SurfaceView?>(null) }
    val holderCallback = remember(controller) {
        object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (enabledState.value) controller.start(holder)
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                if (enabledState.value) controller.start(holder)
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                controller.stop()
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            SurfaceView(context).also { view ->
                previewView.value = view
                view.holder.addCallback(holderCallback)
            }
        },
        update = { view ->
            // Covers permission being granted after the SurfaceView was created.
            if (enabledState.value && view.holder.surface.isValid) {
                controller.start(view.holder)
            }
        }
    )

    DisposableEffect(Unit) {
        onDispose {
            previewView.value?.holder?.removeCallback(holderCallback)
            controller.stop()
            previewView.value = null
        }
    }
}

@Composable private fun CaptureScreen(
    controller: Camera2Controller,
    hasPermission: Boolean,
    status: String,
    zoom: Float,
    onZoom: (Float) -> Unit,
    mode: String,
    onMode: (String) -> Unit,
    onRequestPermission: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AssistChip(onClick = {}, label = { Text("CAMERA2") })
            AssistChip(onClick = {}, label = { Text("REAR") })
            AssistChip(onClick = {}, label = { Text("PHOTO") })
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF263640), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            if (hasPermission) {
                CameraPreview(controller, true, Modifier.fillMaxSize())
            } else {
                Button(onClick = onRequestPermission) { Text("Allow camera access") }
            }
        }
        Text("ZOOM  ${"%.1f".format(zoom)}×", color = Color.White, fontWeight = FontWeight.SemiBold)
        Slider(value = zoom, onValueChange = onZoom, valueRange = .5f..18f)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(.5f, 1f, 3f, 6f, 9f, 18f).forEach { z ->
                TextButton(onClick = { onZoom(z) }) { Text("${z}×", color = if (zoom == z) Mint else Color.White) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {}) { Icon(Icons.Default.Photo, "Gallery", tint = Color.White) }
            SingleChoiceSegmentedButtonRow {
                listOf("PHOTO", "VIDEO").forEachIndexed { i, value ->
                    SegmentedButton(selected = mode == value, onClick = { onMode(value) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(value) }
                }
            }
            IconButton(onClick = { if (hasPermission && mode == "PHOTO") controller.capturePhoto() }) {
                Box(Modifier.size(62.dp).border(3.dp, Color.White, CircleShape).padding(6.dp).background(Color.White, CircleShape))
            }
            IconButton(onClick = {}) { Icon(Icons.Default.Tune, "Controls", tint = Color.White) }
        }
        Text(status, color = Mint, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        if (mode == "VIDEO") Text("Video recording is not connected yet.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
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
                Image(
                    bitmap = preview.asImageBitmap(),
                    contentDescription = "Studio image preview",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                    contentScale = ContentScale.Fit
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
        Text("Effect centre · X ${"%.2f".format(centreX)} · Y ${"%.2f".format(centreY)}", color = Color.White)
        Slider(value = centreX, onValueChange = onCentreX)
        Slider(value = centreY, onValueChange = onCentreY)
        Text(if (selected == "Spin") "Rotation angle" else "Zoom strength", color = Color.White)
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

@Composable private fun GalleryScreen() {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("GALLERY", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        listOf("Originals", "Capture sequences", "Processed images", "Exported videos", "Editable projects").forEach { title -> Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth()) { Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Folder, null, tint = Mint); Spacer(Modifier.width(14.dp)); Text(title, color = Color.White) } } }
        Text("Gallery browser and project persistence are pending.", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
    }
}
