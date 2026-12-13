# ofxcam — Native Android

Native Kotlin + Jetpack Compose Android prototype. The current installed APK verifies the five-tab GUI only; it is not yet a working camera application.

## Current prototype

- Five-tab Compose GUI: Capture, Zoom, Effects, Studio and Gallery.
- Camera2 controller class exists, but it is not connected to the Compose Capture screen.
- Capture preview is currently a placeholder.
- Zoom slider changes UI state only; it does not yet send zoom requests to Camera2.
- Preliminary Kotlin Zoom Burst / Spin processors exist, but are not connected to captured or imported media and are not yet faithful ports of the HTML algorithms.
- Multi-frame data contract exists; frame registration is not implemented.
- Studio import/apply and Gallery browsing are placeholders.
- GitHub Actions workflow builds a debug APK; check each workflow run before assuming a build succeeded.

## M1–M5 target

The execution plan and acceptance criteria are maintained in:

- [M1–M5 development roadmap](../docs/ROADMAP_M1_M5.md)
- [Feature checklist](../docs/FEATURE_CHECKLIST.md)
- [HTML algorithm reference audit](../docs/HTML_REFERENCE_AUDIT.md)
- [Device test plan](../docs/DEVICE_TEST_PLAN.md)

The M5 target is a usable APK with a real camera, calibrated 0.5×–18× zoom, HTML-faithful single-image Zoom Burst and Spin, multi-image registration and centre lock, and integrated Effects / Studio / Gallery workflows.

## Zoom specification

Requested target ranges:

- 0.5×–1.2×: ultra-wide
- 1×–3×: main camera
- 3×–9×: periscope / telephoto
- 9×–18×: digital zoom

These are target ranges, not current guarantees. The actual device camera inventory, optical focal lengths, crop limits and lens handover behaviour must be measured. Do not describe the complete range as optical or lossless zoom.

## Camera foundation and licensing

Open Camera is a candidate camera foundation, not yet integrated. Its upstream GPL-3.0-or-later licence must be reconciled with this repository's current MIT LICENSE before source is copied or linked into the distributed app. Keep the current Compose GUI on a backup branch before any migration.

## Build APK with GitHub Actions

1. Open **Actions → Build ofxcam Android APK**.
2. Select the workflow and run it, or use the push-triggered run.
3. Confirm the run completed successfully.
4. Download the `ofxcam-debug-apk` artifact.
5. Install `app-debug.apk`.

The debug APK is unsigned. Release signing is a later milestone.
