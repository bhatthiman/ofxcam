# Implementation status

**Current milestone:** M1 camera foundation (preview, still and video capture) and initial M3/M5 workflows implemented; physical-device validation pending.

| Area | Actual source status |
|---|---|
| Jetpack Compose five-tab navigation | Implemented |
| Capture preview | Camera2 rear preview connected; device test pending |
| Still capture | Camera2 JPEG capture saved to Pictures/ofxcam; device test pending |
| Camera lifecycle / permissions | Surface lifecycle and permission re-entry handling implemented; device test pending |
| Camera diagnostics | Camera2 status, open/session/capture errors and basic camera metadata exposed in status |
| Video recording | Camera2 + MediaRecorder MP4 capture with optional microphone audio, timed eased smooth zoom-in and automatic stop; device test pending |
| Zoom control | HAL zoom ratio when supported; sensor crop fallback otherwise; physical lens handover not implemented |
| Camera inventory | Logical rear camera, zoom range, stream sizes and logical multi-camera physical IDs inspected at runtime |
| 0.5×–18× lens calibration | Not implemented; UI ranges remain targets, not device-calibrated lens boundaries |
| Zoom Burst | Geometric crop progression, focal point, inward/outward direction, alpha accumulation and screen highlight implemented; pixel/device comparison pending |
| Spin | Arbitrary pivot, sampled overscan fit, direction, alpha accumulation and screen highlight implemented; pixel/device comparison pending |
| Spiral Zoom Burst | Single-image processor implemented; reference comparison pending |
| Studio | Image import, Zoom Burst/Spiral/Spin processing, preview and JPEG save implemented |
| Gallery | Browse and preview ofxcam-owned images implemented |
| Multi-image registration | Deterministic grayscale normalized cross-correlation estimates translation and confidence; rotation/scale/perspective and UI integration remain pending |
| GitHub Actions | Lint, unit tests, APK build/verification and artifact upload; emulator smoke test is isolated and best-effort |

## Remaining implementation work

1. M1: test video recording/audio, runtime permission/lifecycle and physical-device camera acceptance.
2. M2: inspect the Motorola camera inventory, map real focal lengths and sensor sizes, then implement calibrated lens transitions and smooth handover.
3. M3: compare Android output against the HTML reference, validate edge cases and profile memory/performance on device.
4. M4: extend translation-only registration to rotation/scale-aware robust alignment, wire multi-image import and sequence rendering, then add reference-frame centre lock and poor-frame handling.
5. M5: timed multi-frame capture, gallery import from the device library, share/export, progress and cancellation.

See [the development roadmap](../docs/ROADMAP_M1_M5.md), [feature checklist](../docs/FEATURE_CHECKLIST.md), [HTML reference audit](../docs/HTML_REFERENCE_AUDIT.md) and [device test plan](../docs/DEVICE_TEST_PLAN.md).

## Licensing

The repository remains MIT-licensed. Open Camera upstream is GPL-3.0-or-later; do not copy or integrate its source without an explicit licensing decision. The current camera implementation uses Android Camera2 APIs directly.
