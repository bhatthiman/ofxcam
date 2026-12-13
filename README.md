# ofxcam

Open-source creative camera for Android, focused on distinctive computational photography, calibrated multi-camera zoom and local media processing.

## Current status

The first APK has been installed and checked. It currently demonstrates the five-tab GUI only; it is not yet a functional camera app. The Camera2 controller and preliminary effects processors exist in source but are not connected to the UI/media workflow.

**Development target:** reach M5 with a working camera, calibrated 0.5×–18× zoom, HTML-faithful Zoom Burst and Spin, multi-image registration and centre lock, and integrated Effects / Studio / Gallery workflows.

## Project documentation

- [M1–M5 development roadmap](docs/ROADMAP_M1_M5.md)
- [Feature checklist](docs/FEATURE_CHECKLIST.md)
- [HTML reference algorithm audit](docs/HTML_REFERENCE_AUDIT.md)
- [Device acceptance test plan](docs/DEVICE_TEST_PLAN.md)
- [Android implementation status](android/PROJECT_STATUS.md)
- [GUI specification](android/GUI_SPEC.md)

## Build APK

GitHub Actions provides a debug APK workflow. Open **Actions → Build ofxcam Android APK**, run the workflow, and download the `ofxcam-debug-apk` artifact after a successful run.

## Core design goals

- Native Android camera foundation.
- Smooth, device-calibrated 0.5×–18× zoom using available rear cameras and digital crop.
- HTML-faithful single-image Zoom Burst and Spin.
- Separate multi-image registration and centre-lock pipeline.
- Local processing; no account or cloud service required.
- Preserve original media and save processed results separately.

## Licensing

The repository currently includes an MIT LICENSE. Open Camera is being evaluated as a possible camera foundation and is GPL-3.0-or-later. Any source integration or distribution architecture must first resolve the licence compatibility and attribution requirements. No Open Camera source has been imported into this repository.
