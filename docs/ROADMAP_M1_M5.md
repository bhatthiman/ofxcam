# ofxcam development roadmap — M5 target

**Target:** deliver a usable Android APK that reaches feature parity with the original Creative Camera HTML app for the agreed core features, with the expanded 0.5×–18× zoom specification.

This roadmap is the execution plan. A control visible in the UI is not considered implemented. A feature is complete only when it works on-device and passes its acceptance test.

## Scope through M5

1. Native camera preview, photo capture and video capture.
2. Smooth requested zoom range 0.5×–18×, calibrated to the actual rear-camera hardware.
3. HTML-faithful single-image Zoom Burst and Spin.
4. Multi-image capture/import, frame registration, centre lock and effect processing.
5. Integrated Effects and Studio workflows, with saving/export and a usable Gallery path.

Other HTML features remain in the broader product backlog. They must not delay M5.

## Milestones and exit criteria

### M1 — Working camera foundation

- [ ] Decide and document the camera-engine integration path.
- [ ] Preserve the current Compose GUI on a backup branch before replacing or restructuring anything.
- [ ] Resolve the Open Camera GPL-3.0-or-later compatibility implications before copying or linking its source into this repository. The repository currently contains an MIT LICENSE; do not silently combine incompatible distribution assumptions.
- [ ] Build an unmodified camera-foundation baseline APK.
- [ ] Connect a real camera preview to the ofxcam Capture tab.
- [ ] Connect still capture and save the original image.
- [ ] Connect video recording and stop/finalize recording.
- [ ] Handle permission denial, lifecycle pause/resume, camera errors and unavailable cameras.

**Exit test:** ofxcam itself shows a live rear-camera preview and can save a photo and a video. The separately installed Open Camera app does not count as this test.

### M2 — Calibrated 0.5×–18× zoom

Target lens ranges (not assumed hardware guarantees):

| Range | Intended camera |
|---|---|
| 0.5×–1.2× | Ultra-wide |
| 1×–3× | Main |
| 3×–9× | Periscope / telephoto |
| 9×–18× | Digital crop |

- [ ] Read Camera2 logical and physical camera metadata at runtime.
- [ ] Record physical camera IDs, focal lengths, sensor sizes, active arrays and zoom capabilities.
- [ ] Determine actual lens handover thresholds on the target device.
- [ ] Map requested magnification to the correct physical/logical camera and crop.
- [ ] Interpolate zoom continuously; avoid abrupt framing jumps at handover.
- [ ] Match exposure, white balance, focus behaviour and field of view as far as hardware permits.
- [ ] Support smooth zoom in both directions and while recording video.
- [ ] Display the actual active lens / zoom state for debugging.

**Exit test:** repeatable 0.5×→18× and 18×→0.5× sweeps with no app-level discontinuity, black preview, crash or stuck camera. Record any unavoidable hardware handover discontinuity. Do not label the whole range lossless: optical coverage and digital crop quality are device-dependent.

### M3 — HTML-faithful single-image effects

The source of truth is `Gen/creativecam/index.html` on the main branch. Pin the source revision/hash in the implementation notes whenever the HTML algorithm changes.

#### Zoom Burst

- [ ] Port the geometric scale sequence exactly.
- [ ] Preserve inward/outward direction.
- [ ] Preserve focal-point crop geometry and focal-point limits.
- [ ] Preserve step count, alpha accumulation order and 12% screen highlight pass.
- [ ] Preserve the HTML defaults and parameter limits.
- [ ] Process the captured still at its actual source resolution; do not silently use the preview frame as the final still.

HTML reference defaults: strength 1.6, 72 steps; strength input range 1.15–3.0, steps 24–120; focal point clamped to 0.05–0.95. Scale progresses geometrically from 1.0 to the selected strength (or reverse for Zoom Out). Each iteration uses alpha 1/(i+1), followed by a 12% screen blend of the accumulated streak image.

#### Spin — GPU / single-frame mode

- [ ] Port arbitrary-pivot rotation.
- [ ] Port the dynamic overscan calculation, including corner sampling and 1.015 safety multiplier.
- [ ] Preserve clockwise / anticlockwise direction, angle, frame/iteration count and alpha accumulation order.
- [ ] Preserve the 10% screen highlight pass.
- [ ] Ensure the pivot stays within the HTML 0.15–0.85 normalized bounds.
- [ ] Process the full-resolution still.

HTML reference defaults: 24 frames, 25 degrees, clockwise; angle range 5–180 degrees; frame range 4–120; pivot 0.15–0.85. GPU mode uses one captured frame, rotated in incremental steps.

#### Spin — Live / multi-frame mode

- [ ] Capture real camera frames at evenly spaced intervals across the selected duration.
- [ ] Apply the corresponding incremental rotation and blending to each captured frame.
- [ ] Preserve the HTML defaults: 24 frames, 25 degrees and 1.5 seconds.
- [ ] Keep this capture mode distinct from the registered multi-image Studio workflow in M4.

**Important audit finding:** the current `CreativeEffects.kt` is a preliminary approximation, not a faithful port. Its Zoom Burst uses a linear scale and different defaults; its Spin does not implement the HTML arbitrary-pivot overscan. Do not mark either effect complete until corrected and compared against reference outputs.

**Exit test:** use identical test images, focal/pivot coordinates, directions and parameters in HTML and Android. Compare output dimensions, geometry, crop, blend order and visual output. Maintain a small reference-image test set.

### M4 — Multi-image capture and registration

- [ ] Support selecting or capturing a sequence of images.
- [ ] Let the user choose a reference frame.
- [ ] Estimate frame-to-reference transforms (initial candidate: feature matching + robust transform estimation).
- [ ] Provide confidence / quality scores and reject or let users exclude poor frames.
- [ ] Apply transforms to align frames before the creative effect.
- [ ] Lock the effect centre in reference-image coordinates and map it consistently to each aligned frame.
- [ ] Provide manual correction / frame exclusion when automatic registration fails.
- [ ] Keep registration separate from the original single-image effect algorithms.
- [ ] Manage memory by processing full-resolution frames in bounded batches or tiles where necessary.

**Exit test:** a handheld sequence can be aligned to a reference frame; the chosen centre remains stable; excluded frames are not used; the registered sequence can be processed with Zoom Burst or Spin and exported without losing the original files.

### M5 — Integrated usable workflow

- [ ] Capture tab uses the real camera, photo/video capture and zoom controls.
- [ ] Zoom tab exposes calibrated 0.5×–18× zoom and lens status.
- [ ] Effects tab launches working Zoom Burst and Spin capture workflows.
- [ ] Studio can import/select one image or a multi-image sequence.
- [ ] Studio exposes centre/pivot, direction, strength/angle, iterations/frames and duration as applicable.
- [ ] Studio previews the result and applies processing without blocking the UI.
- [ ] Save processed output separately from the original; retain source sequences.
- [ ] Gallery can browse originals, sequences and processed results.
- [ ] Show progress, allow safe cancellation, and report processing errors.
- [ ] Build and install a fresh debug APK through GitHub Actions.

**Exit test:** complete both workflows on the target Android phone:
1. Open ofxcam → capture a still → run Zoom Burst or Spin → preview → save.
2. Open Studio → select multiple images → align/register → lock centre → run Zoom Burst or Spin → preview → save.

## Engineering rules

- Preserve originals; never overwrite source media.
- Single-image algorithms and multi-image registration remain separate stages.
- Use full-resolution stills for final exports; preview frames are for UI feedback only.
- Camera capabilities and physical lens mapping must be discovered at runtime.
- Avoid claiming 0.5×–18× optical or lossless zoom. Only calibrated optical ranges are optical; the remaining range may be crop/digital zoom.
- Keep processing off the UI thread. Add memory and thermal safeguards for high-resolution images.
- No milestone is complete from UI appearance alone. Require an installable APK and device acceptance test.

## Current project reality (baseline)

The installed APK is a GUI prototype. In the current source, the Capture screen explicitly shows a placeholder labelled "Camera2 preview surface / Preview integration pending". The `Camera2Controller` exists but is not connected to the Compose screen. Effect controls are not wired to media import/capture or processing. `MultiFramePipeline.kt` contains only a placeholder registrar.

This is the baseline against which M1–M5 progress must be measured.
