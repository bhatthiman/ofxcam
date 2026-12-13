# ofxcam — GUI specification

## Navigation

Five persistent bottom tabs:

1. **Capture** — full-screen native preview, capture, quick zoom values and camera indicators.
2. **Zoom** — continuous 0.5×–18× control and lens-range explanation.
3. **Effects** — live capture modes: Zoom Burst, Spiral Zoom Burst, Spin, Strobo and Echo.
4. **Studio** — import photo/video, choose the same creative effects plus portrait blur, long exposure, motion sequence, motion trails, kaleidoscope and time effects.
5. **Gallery** — originals, source sequences, editable projects and exports.

## Global interaction rules

- Dark, minimal UI with preview-first layout.
- Primary controls visible; advanced parameters collapsed by default.
- Preserve originals; processing creates separate output files.
- Effect centre defaults to image centre and can be tapped or dragged by the user.
- Zoom Burst, Spiral Zoom Burst and Spin exist in both Effects and Studio.
- Studio single-image processing is separate from multi-image registration.

## Effect controls

### Zoom Burst

- Centre point, inward/outward direction, strength, iterations, blend/highlight amount.
- Single-image defaults preserve the supplied HTML algorithm.
- Multiple-image path supports reference frame, centre lock, registration, manual correction and frame exclusion.

### Spiral Zoom Burst

- Zoom Burst controls plus rotation angle, direction and zoom/rotation balance.

### Spin

- Centre point, clockwise/anticlockwise direction, angle, iterations and blend/highlight amount.
- Single-image defaults preserve the supplied HTML GPU algorithm and overscan calculation.
- Multi-image mode is a separate registered-sequence workflow.

### Other effects

Strobo, Echo, Portrait Blur, Long Exposure, Motion Sequence, Motion Trails, Kaleidoscope, Timelapse and Slow Motion expose a simple default control set plus advanced parameters.

## Output defaults

- Still capture: largest supported JPEG stream, retaining the original.
- Processed video: target 720p by default (video export pipeline is pending).
- Preserve source aspect ratio unless the user explicitly chooses another output ratio.
