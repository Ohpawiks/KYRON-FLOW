# KYRON FLOW

A mobile-first video motion studio for Android.

KYRON FLOW is being built as a native Android application with Kotlin, Jetpack Compose, and AndroidX Media3. The original Kivy screen was a visual prototype; the native project under app/ is now the active application.

## Current build: 0.2.0 — Native foundation

Working in this milestone:
- Import a video through Android's system document picker.
- Keep access to the selected document using a persistable read grant.
- Preview and play the selected clip with Media3 ExoPlayer.
- Read basic clip metadata (duration and resolution).
- Run unit tests for the duration formatter.

Not implemented yet:
- Frame interpolation / optical-flow frame generation.
- Motion-blur processing.
- Render queue and video export.

Those processing features are intentionally shown as planned, not as working controls. A real interpolation engine requires frame-level processing; simply changing playback speed or writing a higher FPS metadata value would not create new frames.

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
1. Native import and playback foundation.
2. Frame analysis and a measurable interpolation prototype.
3. Motion-blur processing controls.
4. Export pipeline with progress, cancellation, and output validation.
5. Device testing and performance tuning.

The processing roadmap will be implemented and tested as real video operations before being presented as finished features.