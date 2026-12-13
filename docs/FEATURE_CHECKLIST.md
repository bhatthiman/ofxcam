# ofxcam feature checklist

Status vocabulary: **Not started** · **In progress** · **Implemented (not device-tested)** · **Device-tested**.

A visible UI control does not count as implementation.

## M1 — Camera foundation

- [ ] Camera engine decision and licence review
- [ ] Backup existing GUI branch
- [ ] Live rear-camera preview connected to Capture tab
- [ ] Still capture connected and original saved
- [ ] Video recording connected and finalized
- [ ] Lifecycle, permissions and camera error handling
- [ ] Device-tested camera baseline APK

## M2 — Smooth 0.5×–18× zoom

- [ ] Runtime logical/physical camera inventory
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

- [ ] HTML geometric zoom curve
- [ ] Inward / outward direction
- [ ] Focal point and crop geometry
- [ ] HTML step count and alpha order
- [ ] 12% screen highlight pass
- [ ] HTML parameter defaults and limits
- [ ] Full-resolution still input
- [ ] HTML-vs-Android reference comparison
- [ ] Device-tested output and memory behaviour

### Spin — GPU / single frame

- [ ] HTML arbitrary-pivot rotation
- [ ] Dynamic overscan and 1.015 safety multiplier
- [ ] Clockwise / anticlockwise direction
- [ ] HTML angle and iteration defaults / limits
- [ ] HTML alpha order and 10% screen highlight pass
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
- [ ] Feature detection and matching
- [ ] Robust transform estimation
- [ ] Registration confidence and poor-frame detection
- [ ] Frame exclusion
- [ ] Centre lock in reference coordinates
- [ ] Manual correction
- [ ] Registered Zoom Burst
- [ ] Registered Spin
- [ ] Bounded memory processing
- [ ] Device-tested sequence workflow

## M5 — Integrated workflow

- [ ] Capture tab camera workflow
- [ ] Zoom tab calibrated control
- [ ] Effects tab Zoom Burst capture
- [ ] Effects tab Spin capture
- [ ] Studio single-image import / processing
- [ ] Studio multi-image import / processing
- [ ] Centre/pivot selection and parameter controls
- [ ] Progress and cancellation
- [ ] Original and processed-media separation
- [ ] Gallery browsing
- [ ] Export and share
- [ ] GitHub Actions APK build
- [ ] Complete on-device M5 acceptance run

## Known baseline gaps

- The current Capture screen is a placeholder; Camera2Controller is not connected to the UI.
- The zoom slider is UI state only; it does not currently call Camera2Controller.setZoom.
- Current Kotlin Zoom Burst is not HTML-equivalent (linear rather than geometric scale progression and different parameter defaults).
- Current Kotlin Spin lacks the HTML dynamic arbitrary-pivot overscan calculation.
- Studio import/apply buttons are placeholders.
- MultiFramePipeline uses PendingFrameRegistrar and does not align frames.
