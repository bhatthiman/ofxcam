# Implementation status — baseline

**Current milestone:** M0 — GUI prototype verified by the user.  
**Next target:** M1–M5, defined in [the development roadmap](../docs/ROADMAP_M1_M5.md).

| Area | Actual source status |
|---|---|
| Jetpack Compose five-tab navigation | GUI scaffolded; installed APK opens the GUI |
| Capture preview | Placeholder in Compose UI; Camera2 controller is not connected |
| Camera2 controller | Class exists; not wired to the Capture screen |
| Still capture | Controller method exists; no end-to-end UI/save workflow |
| Video recording | Not implemented |
| Zoom slider | UI state only; not connected to Camera2Controller.setZoom |
| 0.5×–18× lens calibration | Not implemented; ranges are design targets only |
| Zoom Burst Kotlin processor | Preliminary approximation; not HTML-equivalent and not wired to UI/media |
| Spin Kotlin processor | Preliminary approximation; HTML overscan algorithm not implemented and not wired to UI/media |
| Spiral Zoom Burst | UI selection only; processor not implemented |
| Studio import / apply / export | Placeholder controls |
| Multi-image workflow | Data model/interface only; PendingFrameRegistrar does not align frames |
| Gallery | Placeholder categories; no media browser |
| GitHub Actions debug APK workflow | Present; build result must be checked per commit |

## Known algorithm gaps

The current `CreativeEffects.kt` must not be described as a faithful HTML port yet.

- Zoom Burst currently uses a linear scale approximation and different defaults. The HTML uses geometric scale progression, focal-point crop geometry, ascending alpha accumulation and a 12% screen highlight pass.
- Spin currently rotates around a pivot without the HTML dynamic arbitrary-pivot overscan calculation. The HTML also uses specific frame/angle defaults, ascending alpha accumulation and a 10% screen highlight pass.
- The authoritative details are recorded in [HTML_REFERENCE_AUDIT.md](../docs/HTML_REFERENCE_AUDIT.md).

## Next execution steps

1. M1: choose and validate the camera foundation; connect preview, still capture and video.
2. M2: calibrate the actual physical camera mapping and continuous 0.5×–18× zoom.
3. M3: port and compare the HTML Zoom Burst and Spin algorithms.
4. M4: implement multi-image registration, reference-frame centre lock and frame exclusion.
5. M5: connect capture, effects, Studio, Gallery and export into complete workflows.

See [ROADMAP_M1_M5.md](../docs/ROADMAP_M1_M5.md), [FEATURE_CHECKLIST.md](../docs/FEATURE_CHECKLIST.md) and [DEVICE_TEST_PLAN.md](../docs/DEVICE_TEST_PLAN.md).

## Camera foundation / licensing gate

Open Camera is being considered as a camera-engine foundation. Its upstream project is GPL-3.0-or-later, while this repository currently has an MIT LICENSE. Do not copy or integrate upstream source until the distribution/licensing approach has been reviewed and decided. Preserve the current GUI and source on a backup branch before any structural migration.
