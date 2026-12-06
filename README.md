# KYRON FLOW

A mobile-first video motion studio for Android.

KYRON FLOW is a native Android application built with Kotlin, Jetpack Compose, and AndroidX Media3. The original Kivy screen was a visual prototype; the native project under app/ is the active application.

## Current build: 0.4.0 — Playback timeline

Working in this milestone:
- Import a video through Android's system document picker.
- Keep access to the selected document using a persistable read grant.
- Restore the selected clip and preview rate when Android recreates the activity.
- Preview and play the selected clip with Media3 ExoPlayer.
- Inspect movement at 0.25×, 0.5×, 1×, and 2× preview playback speeds.
- Scrub across the clip timeline.
- Play/pause and seek backward or forward by one second.
- Read basic clip metadata (duration and resolution).
- Unit tests for duration formatting and bounded timeline seeking.

Not implemented yet:
- Frame-accurate stepping.
- Frame interpolation / optical-flow frame generation.
- Motion-blur processing.
- Trim-range export, render queue, and video export.

Timeline seeking currently uses Media3's seek API and is intended for clip navigation, not frame-accurate editing. Preview speed only changes playback in the monitor; it does not generate new frames or alter exported video.

## Tech stack
- Kotlin
- Jetpack Compose + Material 3
- AndroidX Media3 ExoPlayer
- Android Storage Access Framework (OpenDocument)
- Gradle + Android Gradle Plugin

## Build
Requirements: JDK 17, Android SDK 36, and Gradle 8.13.

Run `gradle --no-daemon testDebugUnitTest assembleDebug` from the repository root. The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions builds the debug APK and uploads it as a workflow artifact on pushes, pull requests, and manual workflow runs.

## Project layout
- app/src/main/ — native Android application
- app/src/test/ — unit tests
- archive/kivy-prototype/ — original Kivy mockup, retained for reference

## Roadmap
1. Import, playback, and navigation foundation.
2. Frame analysis and a measurable interpolation prototype.
3. Frame-accurate navigation and trim-range editing.
4. Motion-blur processing controls.
5. Export pipeline with progress, cancellation, and output validation.
6. Device testing and performance tuning.

The processing roadmap will be implemented and tested as real video operations before being presented as finished features.