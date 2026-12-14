# Auto Zoom for Open Camera

A focused Open Camera enhancement: save an Auto Zoom preset once, then trigger it manually during any video recording.

## Default preset

- Start at the camera's minimum available zoom.
- Zoom linearly to 3× in 5 seconds (clamped to the camera's supported range).
- Pause at 3× for 0.3 seconds.
- Reverse smoothly to the starting zoom.
- Run one forward-and-reverse cycle.

## User flow

1. Tap **Auto Zoom** while not recording to review or edit the saved preset.
2. Configure start/end zoom, one-way duration, progression curve, reverse, end pause and cycle count (1–5).
3. Tap **Save**. Preferences persist locally across app restarts.
4. Start video recording normally, then tap **Auto Zoom** to run the saved sequence. Tap again to stop it early. Recording continues.

Available progression curves: Linear, Ease In-Out, Ease In, Ease Out and Optical / Log. Disabling reverse produces a one-way move to the end zoom; cycle count is intended for forward-and-reverse passes.

## Implementation and smoothness

- Open Camera remains responsible for camera preview, recording, media storage and camera compatibility.
- Zoom animation is driven by Android's display-synchronised Choreographer frame callbacks rather than a fixed 16 ms timer.
- Each frame requests an interpolated zoom ratio. This improves timing consistency, but actual smoothness still depends on the camera API, device zoom capabilities and vendor implementation. Camera1 devices may expose discrete zoom steps; Camera2 devices may support finer ratio updates.
- No app-side animation loop can make a camera with discrete zoom steps optically continuous.

## Build

The GitHub Actions workflow checks out the Open Camera submodule, applies the integration patch and builds a debug APK.

## Licensing

This derivative integration is distributed under **GNU GPL version 3 or later**, compatible with Open Camera's GPL-3.0-or-later licensing. Preserve all Open Camera copyright notices, attribution and third-party license notices. See [GNU GPL v3](https://www.gnu.org/licenses/gpl-3.0.html).
