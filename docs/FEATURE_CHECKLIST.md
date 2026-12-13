# ofxcam feature checklist

Status vocabulary: **Not started** · **In progress** · **Implemented (not device-tested)** · **Device-tested**.

A visible UI control does not count as implementation.

## M1 — Camera foundation

- [ ] Camera engine decision and licence review
- [ ] Backup existing GUI branch
- [x] Live rear-camera preview connected to Capture tab (implemented; device test pending)
- [x] Still capture connected and original saved (implemented; device test pending)
- [x] Camera2 video recording with MP4 save, optional microphone audio, configurable smooth zoom-in and auto-stop (implemented; device test pending)
- [x] Lifecycle, permissions and Camera2 status/error handling (implemented; device test pending)
- [ ] Device-tested camera baseline APK

## M2 — Smooth 0.5×–18× zoom

- [x] Runtime logical/physical camera inventory (implemented; device test pending)
- [ ] Focal-length / sensor / crop calibration
- [ ] Ultra-wide 0.5×–1.2× mapping
- [ ] Main 1×–3× mapping
- [ ] Periscope 3×–9× mapping
- [ ] Digital 9×–18× mapping
- [ ] Continuous interpolation and lens handover
- [ ] Exposure / white-balance / focus transition handling
- [ ] Forward and reverse sweep tests
- [ ] Video zoom test
- [ ] Device-tested zoom report

## M3 — Single-image effects

### Zoom Burst

- [x] HTML geometric zoom curve (implemented; pixel comparison pending)
- [x] Inward / outward direction
- [x] Focal point and crop geometry
- [x] HTML step count and alpha order
- [x] 12% screen highlight pass
- [x] HTML parameter defaults and limits
- [ ] Full-resolution still input
- [ ] HTML-vs-Android reference comparison
- [ ] Device-tested output and memory behaviour

### Spin — GPU / single frame

- [x] HTML arbitrary-pivot rotation
- [x] Dynamic overscan and 1.015 safety multiplier
- [x] Clockwise / anticlockwise direction
- [x] HTML angle and iteration defaults / limits
- [x] HTML alpha order and 10% screen highlight pass
- [ ] Full-resolution still input
- [ ] HTML-vs-Android reference comparison
- [ ] Device-tested output and memory behaviour

### Spin — Live

- [ ] Timed real-frame capture
- [ ] Incremental rotation and blending
- [ ] HTML duration / frame / angle defaults
- [ ] Device-tested capture timing

## M4 — Multi-image registration

- [ ] Multi-image import / sequence capture
- [ ] Reference-frame selection
- [ ] Feature detection and matching (current baseline uses grayscale normalized cross-correlation)
- [ ] Rotation/scale/perspective estimation (translation-only baseline implemented)
- [x] Translation registration confidence scoring (implemented; thresholding/poor-frame rejection pending)
- [x] Excluded-frame handling in registration result generation (implemented; UI pending)
- [ ] Centre lock in reference coordinates
- [ ] Manual correction
- [ ] Registered Zoom Burst
- [ ] Registered Spin
- [ ] Bounded memory processing
- [ ] Device-tested sequence workflow

## M5 — Integrated workflow

- [x] Capture tab camera workflow (preview + still capture)
- [ ] Zoom tab device-calibrated control (generic HAL zoom control implemented; lens calibration pending)
- [ ] Effects tab Zoom Burst capture
- [ ] Effects tab Spin capture
- [x] Studio single-image import / processing
- [ ] Studio multi-image import / processing
- [x] Centre/pivot selection and parameter controls
- [ ] Progress and cancellation
- [ ] Original and processed-media separation
- [x] Gallery browsing (app-owned images; device test pending)
- [ ] Export and share
- [x] GitHub Actions APK build and artifact upload
- [ ] Complete on-device M5 acceptance run

## Remaining gaps

- Video recording uses Camera2 + MediaRecorder, saves MP4 to Movies/ofxcam and includes microphone audio when permission is granted. Optional smooth zoom-in uses eased camera zoom updates and auto-stops at the selected target; physical-device testing remains pending.
- Zoom range and physical camera metadata are read from Camera2, but lens handover, focal-length calibration and 0.5×–18× device acceptance are not implemented.
- HTML-vs-Android pixel comparisons and physical-device performance/memory tests remain pending.
- Full-resolution Studio import is capped at 4096 px on the longest side to bound memory use.
- Effects tab is not yet connected to timed multi-frame camera capture.
- TranslationFrameRegistrar now provides deterministic grayscale normalized-cross-correlation alignment for translation only. Rotation, scale, perspective, parallax handling, automatic poor-frame rejection and end-to-end sequence rendering remain pending.
- Gallery currently browses ofxcam-owned images; arbitrary device-library browsing and share/export actions remain pending.
- Emulator CI is best-effort because hosted runner emulator boot can time out; build/lint/unit tests and APK upload run independently.
