# Creative Camera HTML reference audit

**Reference:** [Gen / creativecam / index.html](https://github.com/bhatthiman/Gen/blob/main/creativecam/index.html)  
**Branch:** main  
**Blob SHA at audit:** a540008b7bf280f335664c27bb76a62f10929568

This file records the HTML behaviour that the Android implementation must preserve for the M3 core effects. Re-audit if the source blob SHA changes.

## Zoom controls and camera source

- HTML requests an ideal 3840×2160, 30 fps camera stream.
- Rear cameras are enumerated from video inputs and selected by device ID.
- The selected camera's hardware zoom is reset to its minimum when supported.
- HTML's animation zoom is rendered by cropping the video source; it is not equivalent to a native Camera2 optical lens calibration.
- Zoom curve options include linear, optical/geometric, ease-in-out and fast-start. Android's expanded 0.5×–18× camera zoom is a separate new specification and must not be confused with this HTML canvas zoom implementation.

## Zoom Burst — HTML single-frame algorithm

Controls:
- Strength default 1.6; accepted range 1.15–3.0.
- Steps default 72; accepted range 24–120.
- Direction: Zoom In or Zoom Out.
- Focal point defaults to image centre and is clamped to normalized 0.05–0.95.

Processing:
1. Capture one source frame at the source video's dimensions.
2. Create a same-size streak canvas.
3. For each step, compute geometric scale: `startS * pow(endS / startS, t)`, where `t = i / (steps - 1)`.
4. Crop around the selected focal point. The source crop width/height are image width/height divided by scale; crop origin is focal coordinate multiplied by image dimension and by `(1 - 1/scale)`.
5. Draw each crop to the full output canvas with high-quality smoothing and alpha `1 / (i + 1)`, in ascending iteration order.
6. Copy the streak canvas to the result, then apply a screen composite of the streak canvas at 0.12 alpha.

No circular anchor mask is used.

## Spin — GPU / single-frame algorithm

Controls:
- Engine: GPU (single frame) or Live (multi-frame).
- Frames default 24; accepted range 4–120.
- Angle default 25°; accepted range 5–180°.
- Duration default 1.5 seconds; accepted range 0.2–15 seconds (Live engine).
- Direction: clockwise or anticlockwise.
- Pivot defaults to centre and is clamped to normalized 0.15–0.85.

Overscan:
- Convert pivot to pixel coordinates.
- Sample all four image corners through the angular interval. Sample count is `max(12, ceil(abs(maxRad) * 180 / PI / 2))`.
- Compute the required scale so rotated corners remain within all four image boundaries.
- Multiply the result by 1.015.

Processing:
1. Capture one full-resolution source frame.
2. For each frame index, compute `t = i / (frames - 1)`, angle `maxRad * t * sign`, and alpha `1 / (i + 1)`.
3. Translate to pivot, rotate, scale by overscan and draw the source frame with high-quality smoothing in ascending iteration order.
4. Apply a 10% screen composite of the streak canvas to the final result.

## Spin — Live / multi-frame algorithm

- Capture actual live camera frames at evenly spaced target times across the selected duration.
- For each captured frame, compute the corresponding incremental rotation and alpha.
- Draw each live frame into the streak canvas.
- Update a live effect preview while capture progresses.
- Apply the 10% screen highlight pass at the end.

The HTML Live Spin path is multi-frame capture, but it does not perform feature-based handheld frame registration. Registration is a new M4 capability.

## Android porting requirements

- Match the HTML operation order, coordinate conventions, crop geometry, alpha accumulation and highlight compositing.
- Preserve HTML defaults and input limits for these effect modes unless a deliberate product decision is recorded.
- Use captured full-resolution stills for final still outputs; the HTML's browser capture source resolution may differ by device.
- Keep M4 registration as a separate pre-processing stage, then apply the same effect mathematics to aligned frames.
- Validate with fixed source images and a reproducible comparison set; screenshots of controls are not sufficient.
