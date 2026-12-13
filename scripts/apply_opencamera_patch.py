#!/usr/bin/env python3
from pathlib import Path

root = Path("opencamera")
main = root / "app/src/main/java/net/sourceforge/opencamera/MainActivity.java"
manifest = root / "app/src/main/AndroidManifest.xml"
menu = root / "app/src/main/res/menu/main.xml"
studio = root / "app/src/main/java/net/sourceforge/opencamera/OfxcamStudioActivity.java"\nsource_studio = Path("patches/opencamera/OfxcamStudioActivity.java")\nstudio.parent.mkdir(parents=True, exist_ok=True)\nstudio.write_text(source_studio.read_text(encoding="utf-8"), encoding="utf-8")

src = main.read_text(encoding="utf-8")
if "launchOfxcamStudio" not in src:
    marker = "    @Override\n    public boolean onCreateOptionsMenu(Menu menu) {"
    method = """    /** Launch ofxcam's still-image creative effects workspace. */
    public void launchOfxcamStudio(android.view.MenuItem item) {
        startActivity(new android.content.Intent(this, OfxcamStudioActivity.class));
    }

"""
    if marker not in src:
        raise SystemExit("Could not locate MainActivity menu hook; refusing a blind patch")
    main.write_text(src.replace(marker, method + marker, 1), encoding="utf-8")

m = manifest.read_text(encoding="utf-8")
if "OfxcamStudioActivity" not in m:
    marker = '        <activity\n            android:name="net.sourceforge.opencamera.MainActivity"'
    activity = '''        <activity
            android:name="net.sourceforge.opencamera.OfxcamStudioActivity"
            android:label="ofxcam Studio"
            android:exported="false"
            android:screenOrientation="unspecified" />
'''
    if marker not in m:
        raise SystemExit("Could not locate manifest activity insertion point")
    manifest.write_text(m.replace(marker, activity + marker, 1), encoding="utf-8")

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
    menu.write_text(menu_text.replace("</menu>", item + "\n</menu>"), encoding="utf-8")

if not studio.exists():
    raise SystemExit("Studio source file was not copied into Open Camera source")
print("Applied ofxcam Studio integration patch.")
