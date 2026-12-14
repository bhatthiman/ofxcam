# Auto Zoom for Open Camera

A focused Open Camera enhancement: save a zoom move once, then trigger it manually during any video recording.

## User flow

1. Tap **Auto Zoom** while not recording to review or edit the saved preferences.
2. Set the starting magnification, ending magnification and duration, then tap **Save**.
3. Start video recording with Open Camera as usual.
4. Tap **Auto Zoom** on the camera screen to run the saved move. Tap again to stop it early.

Preferences are stored locally with Android SharedPreferences and remain available when the app is reopened.

## Implementation

- Open Camera remains responsible for camera preview, recording, media storage and camera compatibility.
- The feature adds a small trajectory runner and one Preview zoom-ratio method.
- The default motion uses smoothstep easing and logarithmic magnification interpolation.
- Zoom requests are scheduled at approximately 60 updates per second. Actual smoothness depends on the device camera API, sensor, encoder and vendor implementation; this does not guarantee identical motion on every device.
- Camera1 devices may expose only discrete zoom steps. Camera2 devices may support finer ratio updates.

## Build

The GitHub Actions workflow checks out the Open Camera submodule, applies the small integration patch and builds a debug APK.

## Licensing

This derivative integration is distributed under **GNU GPL version 3 or later**, compatible with Open Camera's GPL-3.0-or-later licensing. Preserve all Open Camera copyright notices, attribution and third-party license notices. See [GNU GPL v3](https://www.gnu.org/licenses/gpl-3.0.html).
