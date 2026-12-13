# ofxcam

Open-source creative camera for Android. Native Kotlin + Camera2 application focused on computational photography, physical-lens zoom and local media processing.

## Native Android project

The initial project is in [android/](android/). It includes a Jetpack Compose five-tab interface, Camera2 controller, initial single-image Zoom Burst and Spin processors, project notes, and a GitHub Actions workflow for building a debug APK.

## Current status

This is an early native foundation, not a feature-complete app. Camera preview and still capture, the initial zoom request UI, and the first single-image processors are present. Multi-frame registration, video recording/export, the full Studio pipeline, and remaining effects are still under development. See [android/PROJECT_STATUS.md](android/PROJECT_STATUS.md).

## Build APK

GitHub Actions builds a debug APK on pushes to main and via manual dispatch. Go to **Actions → Build ofxcam Android APK**, run the workflow, and download the **ofxcam-debug-apk** artifact.

## Key design goals

- Native Android Camera2 controls, including runtime discovery of physical cameras.
- Requested zoom ranges: ultra-wide 0.5×–1.2×, main 1×–3×, periscope 3×–9×, then digital zoom up to 18×, subject to device calibration.
- 4K-class still capture; default processed video export target 720p.
- Single-image Zoom Burst and Spin retain the algorithms from the original HTML implementation.
- Multi-image effects use a separate future pipeline for centre lock and frame registration.
- Local processing; no account or cloud service required.

## License

License selection is pending. Third-party dependencies retain their respective licenses.
