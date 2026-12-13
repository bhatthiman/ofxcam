# Implementation status

| Area | Status |
|---|---|
| Native Compose navigation | Scaffolded |
| Camera2 rear preview | Implemented; requires device validation |
| High-resolution JPEG capture | Implemented using largest reported JPEG stream; requires orientation/device testing |
| Runtime physical-camera metadata | Implemented best-effort inspection |
| Continuous zoom UI | Implemented |
| Camera2 zoom ratio request | Implemented; HAL lens switching requires device verification |
| HTML-derived single-image Zoom Burst | Processor implemented; UI/media input not wired |
| HTML-derived single-image Spin | Processor implemented; UI/media input not wired |
| Spiral Zoom Burst | Planned |
| Multi-image capture | Planned |
| Centre lock + frame registration | Data contract only; algorithm planned |
| Video recording, 720p export | Planned |
| Strobo / Echo / Studio effects | Planned |
| GitHub APK workflow | Implemented |

## Fidelity notes

The Zoom Burst processor follows the supplied HTML implementation: geometric scale progression, focal-point crop, `1/(i+1)` source-over weighting and a 12% screen highlight pass.

The Spin processor follows the supplied HTML implementation: arbitrary-pivot overscan calculation, incremental rotation, `1/(i+1)` weighting and a 10% screen highlight pass.

No circular anchor mask is added. Multi-image registration is intentionally not folded into either single-image algorithm.
