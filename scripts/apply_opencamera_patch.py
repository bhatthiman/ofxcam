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
                        profile.videoFrameWidth, profile.videoFrameHeight);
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
    public void setAutoZoomRenderer(boolean enabled, int outputWidth, int outputHeight) {}
    /** Set the residual crop magnification; false means use the regular camera zoom API. */
    public boolean setAutoZoomCropRatio(float ratio) { return false; }

"""
    if anchor not in controller_text:
        raise SystemExit("Could not locate CameraController video recorder hooks")
    controller.write_text(controller_text.replace(anchor, methods + anchor, 1), encoding="utf-8")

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
