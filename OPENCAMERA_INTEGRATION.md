# ofxcam Open Camera integration branch

This branch is deliberately separate from `main`, which retains the existing standalone Android prototype.

## Chosen foundation

Use the upstream [Open Camera source](https://sourceforge.net/p/opencamera/code/ci/master/tree/) as the Android camera application foundation. Open Camera is GPL-3.0-or-later and already supplies camera preview, still/video capture, Camera2 support, controls, media saving and device-specific compatibility work.

A GitHub mirror is available at [UDeedIt/Open-Camera](https://github.com/UDeedIt/Open-Camera), but the canonical upstream remains SourceForge. Prefer the canonical source for importing and syncing.

## Licensing decision

This branch is intended to become GPL-3.0-or-later. Open Camera's GPL terms cannot be combined into a distributed MIT-only derivative. Preserve upstream copyright notices, attribution, license texts and notices for bundled dependencies. Do not remove original authorship. This change applies to this branch only; `main` remains untouched.

## Architecture

- Keep Open Camera's existing camera lifecycle, preview, capture, video and storage pipeline.
- Add an ofxcam Effects entry point and Studio screen without replacing the default camera UI.
- Implement deterministic single-image processing as a separate module, ported from the HTML reference.
- Implement live zoom trajectories through Open Camera's camera zoom request path.
- Add GPU/encoder integration only for effects that must be rendered live into video.
- Keep multi-frame alignment separate from single-image transformations.
- Preserve original media; write processed media as new files.

## Development sequence

1. Import upstream Open Camera source and build an unchanged baseline APK.
2. Add ofxcam branding/entry point and a minimal Effects/Studio screen.
3. Port HTML single-image Zoom Burst, Spiral Zoom Burst and Spin exactly.
4. Add smooth zoom-in/out video trajectories using the existing camera controller.
5. Add live Spin, Strobo and Echo only after the first APK is stable.
6. Add multi-image registration and portrait-blur video as later milestones.

## Important status

This commit establishes the isolated branch and integration plan. It does not yet contain imported Open Camera source or a buildable Open Camera-derived APK. The next coding operation is to import the upstream source tree into this branch, then verify an unchanged baseline build before modifying camera code.
