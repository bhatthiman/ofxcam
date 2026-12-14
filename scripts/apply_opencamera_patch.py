#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Apply the minimal Auto Zoom integration to the Open Camera submodule."""
from pathlib import Path

root = Path("opencamera")
main = root / "app/src/main/java/net/sourceforge/opencamera/MainActivity.java"
preview = root / "app/src/main/java/net/sourceforge/opencamera/preview/Preview.java"
menu = root / "app/src/main/res/menu/main.xml"
source_live_zoom = Path("patches/opencamera/OfxcamLiveZoom.java")
live_zoom = root / "app/src/main/java/net/sourceforge/opencamera/OfxcamLiveZoom.java"
live_zoom.write_text(source_live_zoom.read_text(encoding="utf-8"), encoding="utf-8")
source_crop_geometry = Path("patches/opencamera/OfxcamCropGeometry.java")
crop_geometry = root / "app/src/main/java/net/sourceforge/opencamera/OfxcamCropGeometry.java"
crop_geometry.write_text(source_crop_geometry.read_text(encoding="utf-8"), encoding="utf-8")
source_video_renderer = Path("patches/opencamera/OfxcamVideoRenderer.java")
video_renderer = root / "app/src/main/java/net/sourceforge/opencamera/OfxcamVideoRenderer.java"
video_renderer.write_text(source_video_renderer.read_text(encoding="utf-8"), encoding="utf-8")

src = main.read_text(encoding="utf-8")
if "launchAutoZoom" not in src:
    marker = "    @Override\n    public boolean onCreateOptionsMenu(Menu menu) {"
    method = """    /** Open or trigger the saved Auto Zoom move. */
    public void launchAutoZoom(android.view.MenuItem item) {
        openAutoZoom();
    }

    /** XML onClick handler for the camera-screen Auto Zoom shortcut. */
    public void launchAutoZoomView(android.view.View view) {
        openAutoZoom();
    }

    private void openAutoZoom() {
        try {
            OfxcamLiveZoom.trigger(this, preview);
        } catch (Exception ex) {
            android.util.Log.e("AutoZoom", "Unable to run Auto Zoom", ex);
            android.widget.Toast.makeText(this, "Auto Zoom error: " + ex.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }

"""
    if marker not in src:
        raise SystemExit("Could not locate MainActivity menu hook")
    src = src.replace(marker, method + marker, 1)
main.write_text(src, encoding="utf-8")

ps = preview.read_text(encoding="utf-8")
if "setAutoZoomRatio" not in ps:
    marker = "    public float getMinZoomRatio() {"
    method = """    /** Set a clamped zoom ratio for the Auto Zoom trajectory. */
    public boolean setAutoZoomRatio(float requestedRatio) {
        if( camera_controller == null || !has_zoom || zoom_ratios == null || zoom_ratios.size() == 0 )
            return false;
        float min = zoom_ratios.get(0) / 100.0f;
        float max = zoom_ratios.get(max_zoom_factor) / 100.0f;
        float ratio = Math.max(min, Math.min(max, requestedRatio));
        int nearest = 0;
        float error = Float.MAX_VALUE;
        for( int i = 0; i <= max_zoom_factor; i++ ) {
            float candidate = zoom_ratios.get(i) / 100.0f;
            float thisError = Math.abs(candidate - ratio);
            if( thisError < error ) { error = thisError; nearest = i; }
        }
        if( camera_controller.setAutoZoomCropRatio(ratio) )
            return true;
        camera_controller.setZoom(nearest, ratio);
        return true;
    }

"""
    if marker not in ps:
        raise SystemExit("Could not locate Preview zoom ratio insertion point")
    preview.write_text(ps.replace(marker, method + marker, 1), encoding="utf-8")

# Configure the Camera2 crop renderer using the actual selected video profile.
ps = preview.read_text(encoding="utf-8")
if "setAutoZoomRenderer(" not in ps:
    anchor = "camera_controller.initVideoRecorderPostPrepare(local_video_recorder, want_photo_video_recording);"
    replacement = """camera_controller.setAutoZoomRenderer(
                        OfxcamLiveZoom.shouldUseRenderer((Activity)getContext()),
                        profile.videoFrameWidth, profile.videoFrameHeight, (int)Math.ceil(profile.videoCaptureRate));
                camera_controller.initVideoRecorderPostPrepare(local_video_recorder, want_photo_video_recording);"""
    if anchor not in ps:
        raise SystemExit("Could not locate video recorder preparation call")
    ps = ps.replace(anchor, replacement, 1)
    preview.write_text(ps, encoding="utf-8")

# Add optional renderer hooks to the camera abstraction. Camera1 retains its
# normal zoom behaviour; Camera2 overrides these methods for the GLES path.
controller = root / "app/src/main/java/net/sourceforge/opencamera/cameracontroller/CameraController.java"
controller_text = controller.read_text(encoding="utf-8")
if "setAutoZoomRenderer" not in controller_text:
    anchor = "    public abstract void initVideoRecorderPrePrepare(MediaRecorder video_recorder);"
    methods = """    /** Optional GLES crop renderer used by the Auto Zoom video path. */
    public void setAutoZoomRenderer(boolean enabled, int outputWidth, int outputHeight, int targetFps) {}
    /** Set the residual crop magnification; false means use the regular camera zoom API. */
    public boolean setAutoZoomCropRatio(float ratio) { return false; }
    public void startAutoZoomRenderer() {}
    public void stopAutoZoomRenderer() {}
    public void finishAutoZoomRenderer() {}

"""
    if anchor not in controller_text:
        raise SystemExit("Could not locate CameraController video recorder hooks")
    controller.write_text(controller_text.replace(anchor, methods + anchor, 1), encoding="utf-8")

# Preview owns recording lifecycle, so make the Auto Zoom cancellation hook visible there.
ps = preview.read_text(encoding="utf-8")
if "import net.sourceforge.opencamera.OfxcamLiveZoom;" not in ps:
    import_anchor = "import net.sourceforge.opencamera.MyDebug;"
    if import_anchor not in ps:
        raise SystemExit("Could not locate Preview imports for Auto Zoom")
    ps = ps.replace(import_anchor, import_anchor + "\nimport net.sourceforge.opencamera.OfxcamLiveZoom;", 1)
preview.write_text(ps, encoding="utf-8")

# Detach any EGL encoder surface before every MediaRecorder reset/release path.
ps = preview.read_text(encoding="utf-8")
if "camera_controller.finishAutoZoomRenderer();" not in ps:
    ps = ps.replace("video_recorder.reset();",
                    "camera_controller.finishAutoZoomRenderer();\n                video_recorder.reset();")
    preview.write_text(ps, encoding="utf-8")

# Toggle the encoder EGL target only after MediaRecorder.start(), and stop
# submitting frames immediately before MediaRecorder.stop().
ps = preview.read_text(encoding="utf-8")
if "camera_controller.startAutoZoomRenderer();" not in ps:
    start_anchor = """                local_video_recorder.start();"""
    start_replacement = """                local_video_recorder.start();
                camera_controller.startAutoZoomRenderer();"""
    if start_anchor not in ps:
        raise SystemExit("Could not locate MediaRecorder.start() call")
    ps = ps.replace(start_anchor, start_replacement, 1)
if "camera_controller.stopAutoZoomRenderer();" not in ps:
    stop_anchor = """                if( MyDebug.LOG )
                    Log.d(TAG, "about to call video_recorder.stop()");"""
    stop_replacement = """                OfxcamLiveZoom.stop();
                camera_controller.stopAutoZoomRenderer();
                if( MyDebug.LOG )
                    Log.d(TAG, "about to call video_recorder.stop()");"""
    if stop_anchor not in ps:
        raise SystemExit("Could not locate MediaRecorder.stop() call")
    ps = ps.replace(stop_anchor, stop_replacement, 1)
preview.write_text(ps, encoding="utf-8")

# Camera2 uses an intermediate SurfaceTexture/GLES stage when saved Auto Zoom
# settings are present. Camera1 inherits the no-op hooks above.
camera2 = root / "app/src/main/java/net/sourceforge/opencamera/cameracontroller/CameraController2.java"
c2 = camera2.read_text(encoding="utf-8")
if "auto_zoom_renderer" not in c2:
    zoom_method_anchor = """    @Override
    public void setZoom(int value, float smooth_zoom) {"""
    zoom_method_replacement = """    @Override
    public void setZoom(int value, float smooth_zoom) {
        if( auto_zoom_renderer != null && zoom_ratios != null &&
                value >= 0 && value < zoom_ratios.size() ) {
            float requested = smooth_zoom > 0.0f ? smooth_zoom : zoom_ratios.get(value) / 100.0f;
            setAutoZoomCropRatio(requested);
            return;
        }
        setHardwareZoom(value, smooth_zoom);
    }

    private void setHardwareZoom(int value, float smooth_zoom) {"""
    if zoom_method_anchor not in c2:
        raise SystemExit("Could not locate Camera2 zoom implementation")
    c2 = c2.replace(zoom_method_anchor, zoom_method_replacement, 1)

    field_anchor = "    private Surface video_recorder_surface;"
    fields = """    private Surface video_recorder_surface;
    private boolean auto_zoom_renderer_requested;
    private int auto_zoom_output_width, auto_zoom_output_height, auto_zoom_target_fps;
    private float auto_zoom_current_hardware_zoom = -1.0f;
    private float auto_zoom_effective_ratio = 1.0f;
    private OfxcamVideoRenderer auto_zoom_renderer;
    private Surface auto_zoom_camera_surface;
    private final ArrayList<Float> auto_zoom_optical_stages = new ArrayList<>();
    private final java.util.IdentityHashMap<CameraCaptureSession, OfxcamVideoRenderer> pending_auto_zoom_renderers = new java.util.IdentityHashMap<>();"""
    if "import net.sourceforge.opencamera.OfxcamVideoRenderer;" not in c2:
        c2 = c2.replace("package net.sourceforge.opencamera.cameracontroller;", "package net.sourceforge.opencamera.cameracontroller;\n\nimport net.sourceforge.opencamera.OfxcamVideoRenderer;", 1)
    if field_anchor not in c2:
        raise SystemExit("Could not locate CameraController2 video surface field")
    c2 = c2.replace(field_anchor, fields, 1)

    method_anchor = "    @Override\n    public void initVideoRecorderPrePrepare(MediaRecorder video_recorder) {"
    methods = """    @Override
    public void setAutoZoomRenderer(boolean enabled, int outputWidth, int outputHeight, int targetFps) {
        auto_zoom_renderer_requested = enabled && outputWidth > 0 && outputHeight > 0;
        auto_zoom_output_width = outputWidth;
        auto_zoom_output_height = outputHeight;
        auto_zoom_target_fps = Math.max(1, targetFps);
        if( auto_zoom_renderer != null ) {
            auto_zoom_renderer.setOutputSize(outputWidth, outputHeight);
            auto_zoom_renderer.setZoom(1.0f);
        }
        auto_zoom_optical_stages.clear();
        if( auto_zoom_renderer_requested )
            calculateAutoZoomOpticalStages();
        if( (auto_zoom_renderer_requested || auto_zoom_renderer != null) && zoom_value_1x >= 0 ) {
            setHardwareZoom(zoom_value_1x, 1.0f);
            auto_zoom_current_hardware_zoom = 1.0f;
            auto_zoom_effective_ratio = 1.0f;
        }
    }

    private void calculateAutoZoomOpticalStages() {
        if( Build.VERSION.SDK_INT < Build.VERSION_CODES.P || cameraIdSPhysical != null ||
                characteristics == null || zoom_ratios == null || zoom_ratios.isEmpty() )
            return;
        try {
            android.hardware.camera2.CameraManager manager =
                    (android.hardware.camera2.CameraManager)context.getSystemService(Context.CAMERA_SERVICE);
            ArrayList<Float> scales = new ArrayList<>();
            for(String physicalId : characteristics.getPhysicalCameraIds()) {
                CameraCharacteristics physical = manager.getCameraCharacteristics(physicalId);
                android.util.SizeF sensor = physical.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                float[] focals = physical.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                if( sensor == null || sensor.getWidth() <= 0 || focals == null )
                    continue;
                for(float focal : focals)
                    if( focal > 0 )
                        scales.add(focal / sensor.getWidth());
            }
            if( scales.isEmpty() )
                return;
            java.util.Collections.sort(scales);
            float minZoom = zoom_ratios.get(0) / 100.0f;
            float reference = 0.0f;
            android.util.SizeF logicalSensor = characteristics.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
            float[] logicalFocals = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
            if( logicalSensor != null && logicalSensor.getWidth() > 0 && logicalFocals != null && logicalFocals.length > 0 ) {
                for(float focal : logicalFocals)
                    if( focal > 0 ) { reference = focal / logicalSensor.getWidth(); break; }
            }
            if( reference <= 0.0f ) {
                if( scales.size() >= 3 )
                    reference = scales.get(scales.size() / 2);
                else
                    reference = minZoom < 1.0f ? scales.get(scales.size() - 1) : scales.get(0);
            }
            for(float scale : scales) {
                float stage = scale / reference;
                if( stage >= minZoom && stage <= zoom_ratios.get(zoom_ratios.size() - 1) / 100.0f &&
                        !auto_zoom_optical_stages.contains(stage) )
                    auto_zoom_optical_stages.add(stage);
            }
            if( !auto_zoom_optical_stages.contains(1.0f) )
                auto_zoom_optical_stages.add(1.0f);
            java.util.Collections.sort(auto_zoom_optical_stages);
            // Keep only the native 1x camera and the intended ~3x telephoto stage.
            // Additional physical lenses must not create extra jumps in the zoom path.
            float teleStage = -1.0f;
            float teleError = Float.MAX_VALUE;
            for(float stage : auto_zoom_optical_stages) {
                float error = Math.abs(stage - 3.0f);
                if( error < teleError ) { teleError = error; teleStage = stage; }
            }
            auto_zoom_optical_stages.clear();
            auto_zoom_optical_stages.add(1.0f);
            if( teleStage >= 2.5f && teleStage <= 3.5f )
                auto_zoom_optical_stages.add(teleStage);
        }
        catch(Exception e) {
            Log.w(TAG, "Unable to derive optical lens stages; using digital crop", e);
            auto_zoom_optical_stages.clear();
        }
    }

    @Override
    public void startAutoZoomRenderer() {
        if( auto_zoom_renderer != null )
            auto_zoom_renderer.startEncoder();
    }

    @Override
    public void stopAutoZoomRenderer() {
        if( auto_zoom_renderer != null )
            auto_zoom_renderer.stopEncoder();
    }

    @Override
    public void finishAutoZoomRenderer() {
        if( auto_zoom_renderer != null )
            auto_zoom_renderer.detachEncoderSurface();
    }

    @Override
    public boolean setAutoZoomCropRatio(float ratio) {
        if( auto_zoom_renderer == null || zoom_ratios == null || zoom_ratios.isEmpty() )
            return false;
        float hardwareZoom;
        if( ratio < 1.0f ) {
            hardwareZoom = ratio;
        }
        else {
            hardwareZoom = 1.0f;
            for(float stage : auto_zoom_optical_stages)
                if( stage <= ratio && stage > hardwareZoom )
                    hardwareZoom = stage;
        }
        int nearest = 0;
        float error = Float.MAX_VALUE;
        for( int i = 0; i < zoom_ratios.size(); i++ ) {
            float candidate = zoom_ratios.get(i) / 100.0f;
            float thisError = Math.abs(candidate - hardwareZoom);
            if( thisError < error ) { error = thisError; nearest = i; }
        }
        // Use the actual Camera2-supported zoom ratio for the residual crop math.
        // This prevents a small FOV jump when the physical lens ratio is not exact.
        hardwareZoom = zoom_ratios.get(nearest) / 100.0f;
        if( auto_zoom_current_hardware_zoom < 0.0f ||
                Math.abs(hardwareZoom - auto_zoom_current_hardware_zoom) > 0.001f ) {
            setHardwareZoom(nearest, hardwareZoom);
            auto_zoom_current_hardware_zoom = hardwareZoom;
        }
        int requestedIndex = 0;
        float requestedError = Float.MAX_VALUE;
        for( int i = 0; i < zoom_ratios.size(); i++ ) {
            float candidate = zoom_ratios.get(i) / 100.0f;
            float thisError = Math.abs(candidate - ratio);
            if( thisError < requestedError ) { requestedError = thisError; requestedIndex = i; }
        }
        current_zoom_value = requestedIndex;
        auto_zoom_effective_ratio = ratio;
        auto_zoom_renderer.setZoom(Math.max(1.0f, ratio / hardwareZoom));
        return true;
    }

    private void releaseAutoZoomRenderer() {
        if( auto_zoom_renderer != null ) {
            OfxcamVideoRenderer renderer = auto_zoom_renderer;
            auto_zoom_renderer = null;
            auto_zoom_camera_surface = null;
            if( captureSession != null )
                pending_auto_zoom_renderers.put(captureSession, renderer);
            else
                renderer.release();
        }
    }

"""
    if method_anchor not in c2:
        raise SystemExit("Could not locate CameraController2 video initialization methods")
    c2 = c2.replace(method_anchor, methods + method_anchor, 1)

    capture_method = "private void createCaptureSession(boolean wait_until_started"
    capture_method_pos = c2.find(capture_method)
    close_pos = c2.find("        closeCaptureSession();", capture_method_pos)
    if capture_method_pos < 0 or close_pos < 0:
        raise SystemExit("Could not locate Camera2 createCaptureSession close point")
    close_line = "        closeCaptureSession();"
    c2 = c2[:close_pos] + close_line + c2[close_pos + len(close_line):]

    # Keep the GL input Surface alive until Camera2 reports its owning session closed.
    close_method = "private void closeCaptureSession() {"
    close_pos = c2.find(close_method)
    close_body_anchor = """                if( MyDebug.LOG )
                    Log.d(TAG, "close capture session");
                captureSession.close();"""
    if close_pos < 0 or close_body_anchor not in c2[close_pos:]:
        raise SystemExit("Could not locate Camera2 session close body")
    close_body_replacement = """                if( MyDebug.LOG )
                    Log.d(TAG, "close capture session");
                captureSession.close();"""
    c2 = c2[:close_pos] + c2[close_pos:].replace(close_body_anchor, close_body_replacement, 1)

    callback_anchor = """                    onConfigureFailed();
                }"""
    callback_replacement = """                    onConfigureFailed();
                }

                @Override
                public void onClosed(@NonNull CameraCaptureSession session) {
                    super.onClosed(session);
                    OfxcamVideoRenderer toRelease;
                    synchronized( background_camera_lock ) {
                        toRelease = pending_auto_zoom_renderers.remove(session);
                    }
                    if( toRelease != null )
                        toRelease.release();
                }"""
    if callback_anchor not in c2:
        raise SystemExit("Could not locate Camera2 session close callback")
    c2 = c2.replace(callback_anchor, callback_replacement, 1)

    configure_fail_anchor = """                    onFailure();
                    // don't throw CameraControllerException here, as won't be caught"""
    if configure_fail_anchor not in c2:
        raise SystemExit("Could not locate Camera2 configure-failure cleanup point")
    c2 = c2.replace(configure_fail_anchor, """                    onFailure();
                    releaseAutoZoomRenderer();
                    // don't throw CameraControllerException here, as won't be caught""", 1)

    renderer_anchor = """            class MyStateCallback extends CameraCaptureSession.StateCallback {"""
    renderer_setup = """            if( video_recorder != null &&
                    (auto_zoom_renderer != null || (auto_zoom_renderer_requested &&
                     !want_video_high_speed && !want_photo_video_recording &&
                     cameraIdSPhysical == null && sessionType != SessionType.SESSIONTYPE_EXTENSION)) &&
                    surface_texture != null && video_recorder_surface != null ) {
                try {
                    if( auto_zoom_renderer == null ) {
                        android.hardware.camera2.params.StreamConfigurationMap streamMap =
                                characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                        android.util.Size[] textureSizes = streamMap != null ?
                                streamMap.getOutputSizes(SurfaceTexture.class) : null;
                        android.util.Size sourceSize = null;
                        long largestArea = -1;
                        long requiredFrameDuration = 1000000000L / Math.max(1, auto_zoom_target_fps);
                        if( textureSizes != null ) {
                            for(android.util.Size size : textureSizes) {
                                if( size.getWidth() <= 4096 && size.getHeight() <= 2160 ) {
                                    long frameDuration = streamMap.getOutputMinFrameDuration(SurfaceTexture.class, size);
                                    if( frameDuration > 0 && frameDuration > requiredFrameDuration )
                                        continue;
                                    long area = (long)size.getWidth() * size.getHeight();
                                    if( area > largestArea ) {
                                        largestArea = area;
                                        sourceSize = size;
                                    }
                                }
                            }
                            if( sourceSize == null ) {
                                for(android.util.Size size : textureSizes) {
                                    if( size.getWidth() <= 4096 && size.getHeight() <= 2160 ) {
                                        long area = (long)size.getWidth() * size.getHeight();
                                        if( area > largestArea ) {
                                            largestArea = area;
                                            sourceSize = size;
                                        }
                                    }
                                }
                            }
                        }
                        if( sourceSize == null )
                            sourceSize = new android.util.Size(preview_width, preview_height);
                        auto_zoom_renderer = new OfxcamVideoRenderer(
                                surface_texture,
                                sourceSize.getWidth(), sourceSize.getHeight(),
                                auto_zoom_output_width, auto_zoom_output_height);
                        auto_zoom_camera_surface = auto_zoom_renderer.start();
                    }
                    auto_zoom_renderer.attachEncoderSurface(video_recorder_surface);
                }
                catch(Exception e) {
                    Log.e(TAG, "Unable to attach Auto Zoom crop renderer; falling back to camera zoom", e);
                    releaseAutoZoomRenderer();
                }
            }

"""
    if renderer_anchor not in c2:
        raise SystemExit("Could not locate Camera2 capture-session callback")
    c2 = c2.replace(renderer_anchor, renderer_setup + renderer_anchor, 1)

    c2 = c2.replace(
        "previewBuilder.addTarget(surface_texture);",
        "previewBuilder.addTarget(auto_zoom_camera_surface != null ? auto_zoom_camera_surface : surface_texture);",
        1
    )
    c2 = c2.replace(
        "if( video_recorder != null ) {\n                            if( MyDebug.LOG ) {\n                                Log.d(TAG, \"add video recorder surface to previewBuilder: \" + video_recorder_surface);\n                            }\n                            previewBuilder.addTarget(video_recorder_surface);\n                        }",
        "if( video_recorder != null && auto_zoom_camera_surface == null ) {\n                            if( MyDebug.LOG ) {\n                                Log.d(TAG, \"add video recorder surface to previewBuilder: \" + video_recorder_surface);\n                            }\n                            previewBuilder.addTarget(video_recorder_surface);\n                        }",
        1
    )

    c2 = c2.replace(
        "preview_surface = getPreviewSurface();",
        "preview_surface = auto_zoom_camera_surface != null ? auto_zoom_camera_surface : getPreviewSurface();",
        1
    )
    c2 = c2.replace(
        """                if( video_recorder != null ) {
                    if( supports_photo_video_recording && !want_video_high_speed && want_photo_video_recording ) {
                        surfaces = Arrays.asList(preview_surface, video_recorder_surface, imageReader.getSurface());
                    }
                    else {
                        surfaces = Arrays.asList(preview_surface, video_recorder_surface);
                    }
                    // n.b., raw not supported for photo snapshots while video recording
                }""",
        """                if( video_recorder != null ) {
                    if( auto_zoom_camera_surface != null ) {
                        if( supports_photo_video_recording && !want_video_high_speed && want_photo_video_recording )
                            surfaces = Arrays.asList(preview_surface, imageReader.getSurface());
                        else
                            surfaces = Collections.singletonList(preview_surface);
                    }
                    else if( supports_photo_video_recording && !want_video_high_speed && want_photo_video_recording ) {
                        surfaces = Arrays.asList(preview_surface, video_recorder_surface, imageReader.getSurface());
                    }
                    else {
                        surfaces = Arrays.asList(preview_surface, video_recorder_surface);
                    }
                    // n.b., raw not supported for photo snapshots while video recording
                }""",
        1
    )

    reconnect_anchor = """    public void reconnect(boolean restart_preview) throws CameraControllerException {
        if( MyDebug.LOG )"""
    if reconnect_anchor in c2:
        c2 = c2.replace(reconnect_anchor, reconnect_anchor, 1)
        reconnect_body = """        if( restart_preview ) {
            // important to only call createPreviewRequest()"""
        c2 = c2.replace(reconnect_body, """        if( restart_preview ) {
            // important to only call createPreviewRequest()""", 1)
        reconnect_end = """            createCaptureSession(true, null, null, null, false);
            /*if( MyDebug.LOG )"""
        c2 = c2.replace(reconnect_end, """            createCaptureSession(true, null, null, null, false);
            /*if( MyDebug.LOG )""", 1)
    reconnect_anchor = """    public void reconnect(boolean restart_preview) throws CameraControllerException {
        if( MyDebug.LOG )"""
    if reconnect_anchor in c2:
        c2 = c2.replace(reconnect_anchor, """    public void reconnect(boolean restart_preview) throws CameraControllerException {
        if( restart_preview && auto_zoom_renderer != null &&
                auto_zoom_camera_surface != null && captureSession != null ) {
            createPreviewRequest();
            previewBuilder.addTarget(auto_zoom_camera_surface);
            try {
                setRepeatingRequest();
            }
            catch(CameraAccessException e) {
                MyDebug.logStackTrace(TAG, "failed to restart Auto Zoom preview", e);
                throw new CameraControllerException();
            }
            return;
        }
        if( MyDebug.LOG )""", 1)
    release_anchor = """    public void release() {
        if( MyDebug.LOG )"""
    if release_anchor in c2:
        c2 = c2.replace(release_anchor, release_anchor, 1)
        release_close = """        closeCaptureSession();
        CameraDevice camera_to_close = this.camera;"""
        c2 = c2.replace(release_close, """        releaseAutoZoomRenderer();
        closeCaptureSession();
        CameraDevice camera_to_close = this.camera;""", 1)
    # Reuse the current GLES-backed capture session for subsequent recordings.
    if "reuse Auto Zoom renderer for video recorder" not in c2:
        reuse_anchor = """        createCaptureSession(true, null, null, video_recorder, want_photo_video_recording);"""
        reuse_replacement = """        // reuse Auto Zoom renderer for video recorder when preview is already on GLES
        if( auto_zoom_renderer != null && auto_zoom_camera_surface != null && captureSession != null &&
                !want_photo_video_recording && !want_video_high_speed ) {
            auto_zoom_renderer.attachEncoderSurface(video_recorder_surface);
            previewBuilder.addTarget(auto_zoom_camera_surface);
            setRepeatingRequest();
            return;
        }
        createCaptureSession(true, null, null, video_recorder, want_photo_video_recording);"""
        if reuse_anchor not in c2:
            raise SystemExit("Could not locate Camera2 post-prepare session creation call")
        c2 = c2.replace(reuse_anchor, reuse_replacement, 1)

    update_surface_anchor = "this.surface_texture = new Surface(texture);"
    update_surface_replacement = """this.surface_texture = new Surface(texture);
                if( auto_zoom_renderer != null )
                    auto_zoom_renderer.setPreviewSurface(this.surface_texture);"""
    if update_surface_anchor not in c2:
        raise SystemExit("Could not locate Camera2 preview Surface creation")
    c2 = c2.replace(update_surface_anchor, update_surface_replacement, 1)

    camera2.write_text(c2, encoding="utf-8")

menu_text = menu.read_text(encoding="utf-8")
if "action_auto_zoom" not in menu_text:
    item = """
    <item
        android:id="@+id/action_auto_zoom"
        android:orderInCategory="89"
        android:onClick="launchAutoZoom"
        app:showAsAction="never"
        android:title="Auto Zoom" />
"""
    menu_text = menu_text.replace("</menu>", item + "\n</menu>")
menu.write_text(menu_text, encoding="utf-8")

activity_layout = root / "app/src/main/res/layout/activity_main.xml"
layout_text = activity_layout.read_text(encoding="utf-8")
if 'android:id="@+id/auto_zoom"' not in layout_text:
    anchor = '''    <ImageButton
        android:id="@+id/popup"'''
    button = '''    <Button
        android:id="@+id/auto_zoom"
        android:layout_width="@dimen/onscreen_button_size"
        android:layout_height="@dimen/onscreen_button_size"
        android:text="Auto\\nZoom"
        android:textColor="#FFFFFF"
        android:textStyle="bold"
        android:textSize="11sp"
        android:contentDescription="Auto Zoom"
        android:background="@drawable/circle_background"
        android:backgroundTint="@color/icons_background_tint"
        android:onClick="launchAutoZoomView" />

'''
    if anchor not in layout_text:
        raise SystemExit("Could not locate popup button in activity_main.xml")
    layout_text = layout_text.replace(anchor, button + anchor, 1)
    activity_layout.write_text(layout_text, encoding="utf-8")

main_ui = root / "app/src/main/java/net/sourceforge/opencamera/ui/MainUI.java"
ui_text = main_ui.read_text(encoding="utf-8")
if "R.id.auto_zoom" not in ui_text:
    anchor = "            buttons_permanent.add(main_activity.findViewById(R.id.settings));"
    if anchor not in ui_text:
        raise SystemExit("Could not locate permanent settings button in MainUI")
    ui_text = ui_text.replace(anchor, anchor + "\n            buttons_permanent.add(main_activity.findViewById(R.id.auto_zoom));", 1)
    main_ui.write_text(ui_text, encoding="utf-8")

print("Applied the minimal Auto Zoom feature.")
