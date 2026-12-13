# CreativeCam HTML reference audit

Reference: [Gen/creativecam/index.html](https://github.com/bhatthiman/Gen/blob/main/creativecam/index.html)

Fetched directly from the user's repository for this branch. File size: 164,816 characters. HTML title: Creative Studio Pro.

## Porting rule

The HTML implementation is the behavioural reference. Do not redesign or approximate its single-image algorithms. Port its transformations and parameter mapping faithfully, then add Android-native file and camera integration around them.

## Initial code symbols found

- `liveEchoBuf`
- `liveEchoCtx`
- `postEchoBuf`
- `postEchoCtx`
- `getZoomCycleTotalSec`
- `evaluateZoomTimeline`
- `showForPostZoom`
- `showForBurstSpin`
- `allowZoom`
- `allowBurstSpin`
- `renderZoomBurst`
- `getSpinAngleForFrac`
- `compositeStroboShot`
- `buildLiveZoomConfig`
- `buildPostZoomConfig`
- `drawSinglePostZoomFrame`
- `runPostZoom`
- `runPostBurst`
- `runPostSpin`
- `buildPostStroboBgSmall`
- `runPostStrobo`
- `runPostEcho`

## Required audit before algorithm port

- Identify the exact pixel transform used for Zoom Burst and Spiral Zoom Burst.
- Identify spin direction, angle range, interpolation and centre coordinate convention.
- Record effect-strength parameter mapping and defaults.
- Identify live recording modes versus post-processing-only modes.
- Determine multi-image capture count, frame matching and centre-lock behaviour.
- Preserve source images and export processed outputs separately.

## Acceptance principle

For identical source image, centre point and parameter values, Android output should visually match the HTML reference. Keep a small set of fixed reference images and parameter fixtures for regression checks.
