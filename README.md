# KYRON FLOW

A mobile-first video motion studio for Android.

KYRON FLOW is a native Android application built with Kotlin, Jetpack Compose, and AndroidX Media3. The original Kivy screen is preserved under `archive/kivy-prototype/`; the native project under `app/` is the active application.

## Current build: 0.5.0 — Timestamp-driven interpolation preview

Working:
- Import videos through Android's system document picker and retain read access.
- Preview and play clips with Media3 ExoPlayer.
- Inspect movement at 0.25×, 0.5×, 1×, and 2× playback speeds.
- Scrub the clip timeline and seek backward or forward by one second.
- Read basic clip metadata (duration and resolution).
- Decode video sequentially with Android MediaExtractor and MediaCodec for interpolation preview.
- Use decoded frames' actual presentation timestamps to select the two frames surrounding the requested playhead time.
- Capture decoder output through an ImageReader surface and convert YUV_420_888 frames to reduced-resolution ARGB bitmaps.
- Estimate coarse block motion using the in-app CPU block-matching implementation.
- Generate a single motion-compensated intermediate-frame preview.
- Fall back to MediaMetadataRetriever with estimated frame timing when a device cannot use the MediaCodec/ImageReader capture path.
- Run pixel extraction, motion estimation, and interpolation away from the UI thread.
- Unit tests cover duration formatting, nominal timing, timestamp-pair planning, motion estimation, frame blending, and intermediate-frame generation.

## Interpolation limitations

The current interpolation engine is an original, experimental CPU implementation. It uses integer-pixel block matching, interpolated motion vectors, bilinear sampling, and inverse warping. It is not dense optical flow or a trained neural model. Occlusions, repeated textures, fast motion, and block boundaries can reduce quality.

The MediaCodec path decodes sequentially and uses actual output presentation timestamps for pair selection. It currently captures frames through an ImageReader surface and converts YUV_420_888 pixels to ARGB. Device codec compatibility and colour conversion can vary, so the app keeps a retriever fallback.

The generated frame is a single-frame preview. It does not yet convert an entire clip to a higher frame rate or produce an exported video.

## Not implemented yet
- Dense/sub-pixel motion estimation and robust occlusion handling.
- Motion-blur processing.
- Frame-accurate stepping and trim-range editing.
- Full-clip frame-rate conversion, MP4 encoding, and export queue.
- Device-level performance and output-quality validation.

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

GitHub Actions is configured to run unit tests, build the debug APK, and upload it as a workflow artifact for pushes to `main` and `feat/**`, pull requests, and manual runs. A successful CI run and on-device validation are still required before calling this milestone production-ready.

## Project layout
- `app/src/main/` — native Android application
- `app/src/test/` — unit tests
- `archive/kivy-prototype/` — original Kivy mockup, retained for reference

## Roadmap
1. Import, playback, and navigation foundation.
2. Timestamp-driven sequential decoding for interpolation preview.
3. Improve motion estimation and occlusion handling.
4. Motion-blur processing controls.
5. Full-clip interpolation and MP4 export with progress and cancellation.
6. Device testing, quality evaluation, and performance tuning.

Features will be described as complete only after their actual video-processing path is implemented and validated.