# ofxcam M1–M5 device test plan

Target test device: user's Android phone (Motorola Signature was previously identified as the primary target; reconfirm exact model/build before final acceptance).

## Build and install

- [ ] GitHub Actions completes successfully.
- [ ] APK installs cleanly over the prior prototype or with documented clean-install steps.
- [ ] Camera and media permissions are requested only when needed.
- [ ] App launches and returns correctly after background/foreground.

## Camera foundation

- [ ] Rear live preview starts and fills the preview area correctly.
- [ ] Front/rear switch works if included in the milestone.
- [ ] Still capture saves a readable image with correct orientation.
- [ ] Video starts, stops and saves a playable file.
- [ ] Camera can be reopened after app pause/resume.
- [ ] Denied permission and camera-busy states show actionable errors.

## Zoom

For each sweep, record requested zoom, reported zoom, active physical camera ID (where available), frame dimensions and any visible framing/exposure jump.

- [ ] 0.5× → 18× slow sweep
- [ ] 18× → 0.5× slow sweep
- [ ] 0.5× → 18× fast sweep
- [ ] Repeated sweeps across each lens boundary
- [ ] Zoom while video recording
- [ ] No frozen preview, black frame, crash or stuck camera
- [ ] Record optical vs digital regions honestly

## Effects

Use a fixed set of source images: detailed outdoor scene, indoor low-light scene, high-contrast scene and an off-centre focal/pivot subject.

- [ ] Zoom Burst inward and outward at centre.
- [ ] Zoom Burst inward and outward at off-centre focal points.
- [ ] Compare Android output with HTML using identical parameters.
- [ ] Spin clockwise and anticlockwise at centre.
- [ ] Spin clockwise and anticlockwise at off-centre pivots.
- [ ] Confirm overscan prevents unintended black borders.
- [ ] Compare Android output with HTML using identical parameters.
- [ ] Confirm output dimensions and EXIF/orientation policy.

## Multi-image registration

- [ ] Stable tripod sequence.
- [ ] Small handheld translation sequence.
- [ ] Handheld translation plus rotation sequence.
- [ ] Moving subject / parallax stress case.
- [ ] Poor frame detection and exclusion.
- [ ] Centre remains locked after alignment.
- [ ] Original frames remain unchanged.
- [ ] Output is saved separately.

## Performance and reliability

- [ ] No UI freeze during processing.
- [ ] Progress and cancellation work.
- [ ] Test at the highest supported still resolution.
- [ ] Monitor peak memory, processing time and thermal throttling.
- [ ] Repeated processing does not leak bitmaps or crash.
- [ ] Low-storage and interrupted-save behaviour is handled.
