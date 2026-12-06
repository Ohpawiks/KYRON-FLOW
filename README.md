# KYRON FLOW

A mobile-first video motion studio for Android.

KYRON FLOW is a native Android application built with Kotlin, Jetpack Compose, and AndroidX Media3. The original Kivy screen is preserved under `archive/kivy-prototype/`; the native project under `app/` is the active application.

## Current build: 0.4.0 — Playback and interpolation preview

Working:
- Import videos through Android's system document picker and retain read access.
- Preview and play clips with Media3 ExoPlayer.
- Inspect movement at 0.25×, 0.5×, 1×, and 2× playback speeds.
- Scrub the clip timeline and seek backward or forward by one second.
- Read basic clip metadata (duration and resolution).
- Estimate coarse block motion using an in-app CPU block-matching implementation.
- Generate a motion-compensated intermediate-frame preview at the selected playhead position.
- Scale interpolation preview processing to a maximum 480-pixel long edge.
- Run pixel extraction, motion estimation, and interpolation away from the UI thread.
- Unit tests for timing, timestamp-pair planning, motion estimation, frame blending, and intermediate-frame generation.

## Interpolation limitations

The current interpolation engine is an original, experimental CPU implementation. It uses integer-pixel block matching, interpolated motion vectors, bilinear sampling, and inverse warping. It is not dense optical flow or a trained neural model. Occlusions, repeated textures, fast motion, and block boundaries can reduce quality.

The Android preview adapter currently samples frames with MediaMetadataRetriever and estimates a nominal frame interval from video metadata. The timestamp planner is tested independently, but actual sequential MediaCodec decoding and presentation-timestamp-driven frame selection are not yet integrated into the preview path.

The generated frame is a single-frame preview. It does not yet convert an entire clip to a higher frame rate or produce an exported video.

## Not implemented yet
- Sequential hardware-accelerated decoding with actual presentation timestamps.
- Dense/sub-pixel motion estimation and robust occlusion handling.
- Motion-blur processing.
- Frame-accurate stepping and trim-range editing.
- Full-clip frame-rate conversion, MP4 encoding, and export queue.
- Device-level performance and output-quality validation.

## Tech stack
- Kotlin
- Jetpack Compose + Material 3
- AndroidX Media3 ExoPlayer
- Android Storage Access Framework (OpenDocument)
- Gradle + Android Gradle Plugin

## Build

Requirements: JDK 17, Android SDK 36, and Gradle 8.13.

Run `gradle --no-daemon testDebugUnitTest assembleDebug` from the repository root. The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions is configured to run unit tests, build the debug APK, and upload it as a workflow artifact for pull requests, pushes to `main`, and manual runs. A successful run on the latest feature-branch commit is still required before this milestone is considered validated.

## Project layout
- `app/src/main/` — native Android application
- `app/src/test/` — unit tests
- `archive/kivy-prototype/` — original Kivy mockup, retained for reference

## Roadmap
1. Import, playback, and navigation foundation.
2. Experimental single-frame interpolation preview.
3. Timestamp-driven sequential decoding and frame-accurate navigation.
4. Motion-blur processing controls.
5. Full-clip interpolation and MP4 export with progress and cancellation.
6. Device testing, quality evaluation, and performance tuning.

Features will be described as complete only after their actual video-processing path is implemented and validated.