# ofxcam — Native Android

Native Kotlin + Camera2 project scaffold. The intended deployment path is GitHub Actions → debug APK artifact.

## Prototype scope

- Jetpack Compose five-tab GUI: Capture, Zoom, Effects, Studio, Gallery.
- Camera2 rear logical-camera preview and high-resolution JPEG capture using the largest reported JPEG stream.
- Runtime inspection of logical camera zoom range, physical camera IDs, focal lengths, sensor dimensions, RAW and burst capability.
- Continuous zoom request using Camera2 `CONTROL_ZOOM_RATIO` on Android 11+.
- Single-image Zoom Burst and Spin bitmap processors based on the original HTML algorithms.
- Separate multi-frame workflow contract.
- GitHub Actions workflow for debug APK generation.

## Implementation status

This is an early native foundation, not a feature-complete release.

Pending: video recording/export, 720p video pipeline, sequential multi-frame capture, frame registration, gyro fusion, Spiral Zoom Burst processor, Strobo/Echo processors, portrait segmentation, remaining Studio processors, gallery browser, import/export UI and release signing.

The Studio screen currently provides the effect-selection and parameter GUI only. Media import, image selection, processing execution and export are not wired yet. Multi-frame registration is a data contract only; it does not align images yet.

## Zoom behaviour

The requested ranges are represented in the GUI:

- 0.5×–1.2×: ultra-wide target range
- 1×–3×: main-camera target range
- 3×–9×: periscope target range
- 9×–18×: digital zoom range

The app sends the requested ratio through Camera2. The HAL may select physical cameras within the logical camera. Runtime zoom range, physical-camera metadata, actual transition behaviour and optical crop headroom must be verified on the target device before treating these as calibrated guarantees.

## Build APK with GitHub Actions

1. Push the repository to `main`.
2. Open **Actions → Build ofxcam Android APK**.
3. Run manually or wait for the push-triggered build.
4. Download the **ofxcam-debug-apk** artifact from the completed run.
5. Install `app-debug.apk` and grant camera permission.

The workflow builds an unsigned debug APK. A signed release APK/AAB should be added after device testing and release-key handling are agreed.

## Local build

Requires JDK 17 and Android SDK Platform 36 / Build Tools:

```bash
gradle -p android :app:assembleDebug
```

## Device-specific notes

The Motorola Signature capability report indicated a rear logical multi-camera with physical IDs 2, 3 and 5, RAW, burst and manual-sensor capabilities, and 4K-class streams. The app re-queries Camera2 metadata at runtime. A device verification pass remains necessary for lens mapping, zoom transitions, orientation and supported output combinations.
