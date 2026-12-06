# KYRON FLOW

A mobile-first video motion studio for Android.

KYRON FLOW is a native Android application built with Kotlin, Jetpack Compose, and AndroidX Media3. The original Kivy screen is preserved under `archive/kivy-prototype/`; the native project under `app/` is the active application.

## Current build: 0.7.0 — Bidirectional, confidence-weighted interpolation preview

Working:
- Import videos through Android's system document picker and retain read access.
- Preview and play clips with Media3 ExoPlayer.
- Inspect movement at 0.25×, 0.5×, 1×, and 2× playback speeds.
- Scrub the clip timeline and seek backward or forward by one second.
- Read basic clip metadata (duration and resolution).
- Decode video sequentially with Android MediaExtractor and MediaCodec for interpolation preview.
- Use decoded frames' actual presentation timestamps to select the two frames surrounding the requested playhead time.
- Capture decoder output through an ImageReader surface and convert YUV_420_888 frames to reduced-resolution ARGB bitmaps.
- Fall back to MediaMetadataRetriever with estimated frame timing when a device cannot use the MediaCodec/ImageReader capture path.
- Estimate block motion using an in-app CPU block-matching implementation with local parabolic sub-pixel refinement.
- Calculate block-motion confidence from best-match uniqueness and photometric error.
- Reduce the influence of low-confidence motion vectors during frame warping.
- Estimate and retain separate forward and backward motion fields across both directions of the frame pair.
- Penalize vectors whose reverse matches fail to return near their source blocks, while preserving both corrected directional fields for rendering.
- Estimate motion coarse-to-fine across a compact image pyramid, scaling coarse displacement predictions into finer search windows to recover larger movement.
- Inverse-warp the first and second source frames with their own directional motion fields rather than assuming the two flows are exact opposites.
- Weight the two warped source samples using their direction-specific motion confidence, with a stable temporal cross-fade when neither direction is reliable.
- Generate a single bidirectional, motion-compensated intermediate-frame preview.
- Plan constant-frame-rate output timestamps using rational frame rates, including fractional rates such as 30000/1001.
- Map planned output timestamps to actual source presentation-timestamp pairs, including variable-frame-rate source timing.
- Run pixel extraction, motion estimation, and interpolation away from the UI thread.
- Unit tests cover timing, timestamp selection, exhaustive-reference validation of the early-exit matcher, opposing forward/backward motion, confidence-weighted frame interpolation, and output frame scheduling.

## Interpolation limitations

The current interpolation engine is an original, experimental CPU implementation. It uses integer-window block matching in both directions, local parabolic sub-pixel refinement, a forward/backward consistency penalty, separate inverse warps for each source frame, confidence-weighted source compositing, interpolated motion vectors, and bilinear sampling. These directional confidence signals can reduce ghosting when one source path is less reliable, but they are only an approximate occlusion cue—not a complete visibility or disocclusion model. The engine is not dense optical flow or a trained neural model. Occlusions, repeated textures, fast motion, and block boundaries can still reduce quality.

The MediaCodec path decodes sequentially and uses actual output presentation timestamps for pair selection. It captures frames through an ImageReader surface and converts YUV_420_888 pixels to ARGB. Device codec compatibility and colour conversion can vary, so the app keeps a retriever fallback.

The output-frame schedule is a tested planning component only. It does not yet render all frames, encode MP4, mux audio/video, or create an export file. The generated interpolation result remains a single-frame preview.

## Not implemented yet
- Robust occlusion handling beyond the initial forward/backward consistency check.
- Motion-blur processing.
- Frame-accurate editor navigation and trim-range editing.
- Full-clip source decoding and output-frame rendering.
- Hardware-accelerated MP4 encoding, audio handling, and muxing.
- Export queue, progress, cancellation, and output verification.
- Device-level performance and visual-quality validation.
- App icon, logo, and final interface polish.

## Tech stack
- Kotlin
- Jetpack Compose + Material 3
- AndroidX Media3 ExoPlayer
- Android MediaExtractor + MediaCodec
- Android ImageReader
- Android Storage Access Framework (OpenDocument)
- Gradle + Android Gradle Plugin

## Build

Requirements: JDK 17, Android SDK 36, and Gradle 8.13.

Run `gradle --no-daemon testDebugUnitTest assembleDebug` from the repository root. The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions runs unit tests, builds the debug APK, and uploads it as a workflow artifact for pushes to `main` and `feat/**`, pull requests, and manual runs.

## Project layout
- `app/src/main/` — native Android application
- `app/src/test/` — unit tests
- `archive/kivy-prototype/` — original Kivy mockup, retained for reference

## Roadmap
1. Import, playback, and navigation foundation.
2. Sequential decoding and timestamp-driven interpolation preview.
3. Improve motion estimation, confidence, and occlusion handling.
4. Motion-blur processing controls.
5. Full-clip output scheduling, rendering, audio handling, and MP4 export.
6. Device testing, output-quality evaluation, and performance tuning.
7. App logo, icon, and final product polish.

Features will be described as complete only after their actual video-processing path is implemented and validated.