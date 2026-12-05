# Scanner

A free, offline, ad-free, watermark-free native Android document scanner (`ro.denis.scanner`).

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Architecture:** Single-activity MVVM, Hilt dependency injection, Kotlin Coroutines & Flow
- **Storage:** Room (metadata), app-private storage (`filesDir`)
- **Min / Target SDK:** API 26 (Android 8.0) / API 37

## Package Structure

- `ui/` — Compose screens, theme, and navigation
- `data/` — Room database, DAOs, entities, and repositories
- `domain/` — Domain models and use cases
- `processing/` — Image filters, PDF generation, and OCR pipelines

## Prerequisites

- JDK 17 or newer
- Android SDK with Platform API 37.2 (`compileSdk`) / API 37 (`targetSdk`) and Build-Tools 36.0.0+

## Build & Run Locally

```bash
# Build debug APK
./gradlew assembleDebug

# Run Android Lint
./gradlew lint

# Build and lint together
./gradlew assembleDebug lint
```

On Windows PowerShell / CMD, use `.\gradlew.bat` instead of `./gradlew`.

### Install on Device

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Continuous Integration

GitHub Actions (`.github/workflows/android.yml`) runs on pushes and pull requests to `main` (and via manual `workflow_dispatch`), builds `assembleDebug` and `lint` on JDK 17, and uploads `app/build/outputs/apk/debug/app-debug.apk` as the `scanner-debug-apk` artifact.
