#!/usr/bin/env python3
from pathlib import Path

root = Path("opencamera")
main = root / "app/src/main/java/net/sourceforge/opencamera/MainActivity.java"
preview = root / "app/src/main/java/net/sourceforge/opencamera/preview/Preview.java"
manifest = root / "app/src/main/AndroidManifest.xml"
menu = root / "app/src/main/res/menu/main.xml"

studio = root / "app/src/main/java/net/sourceforge/opencamera/OfxcamStudioActivity.java"
source_studio = Path("patches/opencamera/OfxcamStudioActivity.java")
studio.parent.mkdir(parents=True, exist_ok=True)
studio.write_text(source_studio.read_text(encoding="utf-8"), encoding="utf-8")

live_zoom = root / "app/src/main/java/net/sourceforge/opencamera/OfxcamLiveZoom.java"
source_live_zoom = Path("patches/opencamera/OfxcamLiveZoom.java")
live_zoom.write_text(source_live_zoom.read_text(encoding="utf-8"), encoding="utf-8")

src = main.read_text(encoding="utf-8")
if "launchOfxcamStudio" not in src:
    marker = "    @Override\n    public boolean onCreateOptionsMenu(Menu menu) {"
    method = """    /** Launch ofxcam's still-image creative effects workspace. */
    public void launchOfxcamStudio(android.view.MenuItem item) {
        startActivity(new android.content.Intent(this, OfxcamStudioActivity.class));
    }

"""
    if marker not in src:
        raise SystemExit("Could not locate MainActivity menu hook")
    src = src.replace(marker, method + marker, 1)
if "launchOfxcamLiveZoom" not in src:
    marker = "    @Override\n    public boolean onCreateOptionsMenu(Menu menu) {"
    method = """    /** Open live zoom trajectory controls; animation runs on the camera preview. */
    public void launchOfxcamLiveZoom(android.view.MenuItem item) {
        openOfxcam();
    }

    /** XML onClick handler for the camera-screen FX shortcut. */
    public void launchOfxcamLiveZoomView(android.view.View view) {
        openOfxcam();
    }

    private void openOfxcam() {
        try {
            if (preview != null && preview.isVideoRecording()) {
                OfxcamLiveZoom.trigger(this, preview);
            } else {
                OfxcamLiveZoom.configure(this, preview);
            }
        } catch (Exception ex) {
            android.util.Log.e("ofxcam", "Unable to open ofx controls", ex);
            android.widget.Toast.makeText(this, "ofx could not open: " + ex.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }

"""
    if marker not in src:
        raise SystemExit("Could not locate MainActivity menu hook for Live Zoom")
    src = src.replace(marker, method + marker, 1)
main.write_text(src, encoding="utf-8")

ps = preview.read_text(encoding="utf-8")
if "setOfxcamZoomRatio" not in ps:
    marker = "    public float getMinZoomRatio() {"
    method = """    /**
     * Set an arbitrary supported zoom ratio for ofxcam's frame-synchronised zoom animation.
     * Camera2 accepts fractional ratios; Camera1 falls back to its nearest supported step.
     */
    public boolean setOfxcamZoomRatio(float requestedRatio) {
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
        camera_controller.setZoom(nearest, ratio);
        // Do not write preferences or clear focus areas on every animation tick.
        // The effect owns only the live camera request; normal UI state is untouched.
        return true;
    }

"""
    if marker not in ps:
        raise SystemExit("Could not locate Preview zoom ratio insertion point")
    preview.write_text(ps.replace(marker, method + marker, 1), encoding="utf-8")

m = manifest.read_text(encoding="utf-8")
if "OfxcamStudioActivity" not in m:
    marker = '        <activity\n            android:name="net.sourceforge.opencamera.MainActivity"'
    activity = '''        <activity
            android:name="net.sourceforge.opencamera.OfxcamStudioActivity"
            android:label="ofxcam Studio"
            android:exported="false"
            android:screenOrientation="unspecified" />
'''
    if marker not in m: raise SystemExit("Manifest insertion point missing")
    m = m.replace(marker, activity + marker, 1)
manifest.write_text(m, encoding="utf-8")

menu_text = menu.read_text(encoding="utf-8")
if "action_ofxcam_studio" not in menu_text:
    item = '''
    <item
        android:id="@+id/action_ofxcam_studio"
        android:orderInCategory="90"
        android:onClick="launchOfxcamStudio"
        app:showAsAction="never"
        android:title="ofxcam Studio" />
'''
    menu_text = menu_text.replace("</menu>", item + "\n</menu>")
if "action_ofxcam_live_zoom" not in menu_text:
    item = '''
    <item
        android:id="@+id/action_ofxcam_live_zoom"
        android:orderInCategory="89"
        android:onClick="launchOfxcamLiveZoom"
        app:showAsAction="never"
        android:title="ofx" />
'''
    menu_text = menu_text.replace("</menu>", item + "\n</menu>")
menu.write_text(menu_text, encoding="utf-8")
print("Applied ofxcam Studio and Live Zoom integration.")

# Add a dedicated on-screen ofxcam shortcut; Open Camera runs immersive/fullscreen,
# so the Android options overflow is not a dependable entry point.
activity_layout = root / "app/src/main/res/layout/activity_main.xml"
layout_text = activity_layout.read_text(encoding="utf-8")
if 'android:id="@+id/ofxcam_live_zoom"' not in layout_text:
    anchor = '''    <ImageButton
        android:id="@+id/popup"'''
    button = '''    <Button
        android:id="@+id/ofxcam_live_zoom"
        android:layout_width="@dimen/onscreen_button_size"
        android:layout_height="@dimen/onscreen_button_size"
        android:text="ofx"
        android:textColor="#FFFFFF"
        android:textStyle="bold"
        android:textSize="14sp"
        android:contentDescription="ofxcam Live Zoom"
        android:background="@drawable/circle_background"
        android:backgroundTint="@color/icons_background_tint"
        android:onClick="launchOfxcamLiveZoomView" />

'''
    if anchor not in layout_text:
        raise SystemExit("Could not locate popup button in activity_main.xml")
    layout_text = layout_text.replace(anchor, button + anchor, 1)
    activity_layout.write_text(layout_text, encoding="utf-8")

main_ui = root / "app/src/main/java/net/sourceforge/opencamera/ui/MainUI.java"
ui_text = main_ui.read_text(encoding="utf-8")
if "R.id.ofxcam_live_zoom" not in ui_text:
    anchor = "            buttons_permanent.add(main_activity.findViewById(R.id.settings));"
    if anchor not in ui_text:
        raise SystemExit("Could not locate permanent settings button in MainUI")
    ui_text = ui_text.replace(anchor, anchor + "\n            buttons_permanent.add(main_activity.findViewById(R.id.ofxcam_live_zoom));", 1)
    main_ui.write_text(ui_text, encoding="utf-8")
