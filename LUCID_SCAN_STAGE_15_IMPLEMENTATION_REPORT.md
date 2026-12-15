# LUCID SCAN — STAGE 15 IMPLEMENTATION REPORT

**Feature Branch:** `feature/stage-15-professional-scanner`  
**Baseline Commit:** `d062612` (`main`)  
**Engine Version:** `DocumentFilterParams.ALGORITHM_VERSION = 2` (OpenCV `5.1.0` core + imgproc, zero `opencv_contrib` / `ximgproc` dependencies)  
**Date:** 2026-12-15

---

## 1. Implemented Changes Overview

Stage 15 replaces the legacy Stage 13 filter engine with a professional, non-destructive, scale-invariant OpenCV `5.1.0` document scanning pipeline and resolves all P0/P1 reliability defects identified in `LUCID_SCAN_IMAGE_PROCESSING_AUDIT.md`:

- **Phase 1 — Critical P0 Bug Fixes:**
  - `ApplyPageCropUseCase.kt`: preserves `page.filterIntensity` across `applyCrop` and `resetToOriginal` instead of silently resetting custom intensities to `60`.
  - `AppendScannedPagesUseCase.kt`: reads `settingsRepository.settings.first().defaultFilter` and applies the configured default filter to newly appended scan pages with cooperative `coroutineContext.ensureActive()` cancellation and cleanup.
  - `DocumentFilters.kt`: eliminates the `blendAlpha = 0.9077` raw-shadow ghosting defect in `applyLabFlatFieldDocument` so `COLOR_ENHANCED`, `CLEAN_DOCUMENT`, and `GRAYSCALE_ENHANCED` maintain 100% shadow elimination from `intensity >= 20` onward, with smooth fade-in over `0..20` (`intensity = 0` returns exact untouched source).
  - `FilterViewModel.kt` & `CropViewModel.kt`: removes unsafe eager `Bitmap.recycle()` calls on UI-emitted `ImageBitmap`/`Bitmap` instances to eliminate Compose RenderThread use-after-recycle crashes.
  - `FilterScreen.kt` & `FilterViewModel.kt`: passes `page.rotation` and `intensity` directly to `PageFilterProcessor` previews, syncs `selectedFilter` and `intensity` when navigating pages, and removes redundant `.graphicsLayer { rotationZ }` on the large preview so both the large canvas and horizontal thumbnails display upright without clipping.
  - `PdfGeneratorImpl.kt` & `OcrBitmapLoader.kt`: adds `MemoryUsageSetting.setupTempFileOnly()` with a cleaned scratch directory to `generateSearchablePdfWithPdfBox` (matching `PdfMergerImpl`) and fixes `computeInSampleSize` (`&&` -> `||`) so tall narrow receipts downsample cleanly before decode.
  - `TesseractPreprocessor.kt`: replaces global `THRESH_OTSU` inside `estimateSkewAngleDegrees` with `ADAPTIVE_THRESH_GAUSSIAN_C` (`blockSize = 31`, `C = 12.0`) to prevent shadow distortion during deskew estimation.
- **Phase 2 & 3 — Core OpenCV Primitives & 7 Final Filters:**
  - Built `OpenCvImagingPrimitives.kt` (zero full-page JVM `ByteArray`/`IntArray` copies) and rebuilt `DocumentFilters.kt` for all 7 final filters (`ORIGINAL`, `COLOR_ENHANCED`, `BW_ENHANCED`, `GRAYSCALE_ENHANCED`, `CLEAN_DOCUMENT`, `TEXT_HANDWRITING`, `PHOTO_PRINT`).
- **Phase 4 & 5 — Continuous Intensity Slider & Preview/Full-Res Consistency:**
  - Intensity `0` returns untouched source; `1..100` interpolates filter parameters continuously without raw-shadow ghosting or cumulative degradation.
  - Canonical `256 px` background estimation proxy + proportional `maxDim` kernels + quadratic speckle area scaling ensure visual parity across `200 px` thumbnails, `1200 px` previews, and `<= 4096 px` full-res renders.
  - `DocumentFilterEngine` caches `generatePreviews` tiles in a heap-bounded `16–32 MB LruCache`, keys previews with `ALGORITHM_VERSION` + `rotationDegrees`, checks `ensureActive()`, and frees `sourceBitmap` / `outMat` immediately after `Mat`/`Bitmap` transfer.
- **Phase 6 — Backward Compatibility:**
  - Migrated `FilterType` enum to the 7 final names while preserving every legacy Stage 5 and Stage 13 stored filter name in `FilterType.fromName(...)`, updated `AppSettings` / `DataStoreSettingsRepository` default to `COLOR_ENHANCED`, updated Romanian labels, and left Room schema v6 untouched (no destructive DB migration).

---

## 2. Modified and Added Files

### Added Files
- `app/src/main/java/ro/denis/scanner/processing/filters/OpenCvImagingPrimitives.kt`
- `app/src/test/java/ro/denis/scanner/domain/model/FilterTypeCompatibilityTest.kt`
- `app/src/test/java/ro/denis/scanner/domain/usecase/AppendScannedPagesUseCaseTest.kt`
- `app/src/test/java/ro/denis/scanner/domain/usecase/Stage15FilterWorkflowRegressionTest.kt`
- `app/src/test/java/ro/denis/scanner/processing/filters/SyntheticImageMetricsTest.kt`
- `app/src/androidTest/java/ro/denis/scanner/processing/filters/DocumentFiltersInstrumentedTest.kt`
- `LUCID_SCAN_STAGE_15_IMPLEMENTATION_REPORT.md`

### Modified Files
- `app/build.gradle.kts` (`testInstrumentationRunner`, `androidTestImplementation` for JUnit & AndroidX Runner)
- `app/src/main/java/ro/denis/scanner/domain/model/FilterType.kt`
- `app/src/main/java/ro/denis/scanner/domain/model/AppSettings.kt`
- `app/src/main/java/ro/denis/scanner/data/repository/DataStoreSettingsRepository.kt`
- `app/src/main/java/ro/denis/scanner/data/storage/DocumentFileStore.kt`
- `app/src/main/java/ro/denis/scanner/domain/usecase/AppendScannedPagesUseCase.kt`
- `app/src/main/java/ro/denis/scanner/domain/usecase/ApplyPageCropUseCase.kt`
- `app/src/main/java/ro/denis/scanner/domain/usecase/ApplyPageFilterUseCase.kt`
- `app/src/main/java/ro/denis/scanner/processing/filters/PageFilterProcessor.kt`
- `app/src/main/java/ro/denis/scanner/processing/filters/DocumentFilterParams.kt`
- `app/src/main/java/ro/denis/scanner/processing/filters/DocumentFilters.kt`
- `app/src/main/java/ro/denis/scanner/processing/filters/DocumentFilterEngine.kt`
- `app/src/main/java/ro/denis/scanner/processing/ocr/OcrBitmapLoader.kt`
- `app/src/main/java/ro/denis/scanner/processing/ocr/TesseractPreprocessor.kt`
- `app/src/main/java/ro/denis/scanner/processing/pdf/PdfGeneratorImpl.kt`
- `app/src/main/java/ro/denis/scanner/processing/pdf/PdfSizeEstimator.kt`
- `app/src/main/java/ro/denis/scanner/ui/components/FilterTypeLabels.kt`
- `app/src/main/java/ro/denis/scanner/ui/crop/CropViewModel.kt`
- `app/src/main/java/ro/denis/scanner/ui/editor/PageEditorScreen.kt`
- `app/src/main/java/ro/denis/scanner/ui/filters/FilterScreen.kt`
- `app/src/main/java/ro/denis/scanner/ui/filters/FilterViewModel.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/ro/denis/scanner/data/storage/DocumentFileStoreTest.kt`
- `app/src/test/java/ro/denis/scanner/processing/filters/DocumentFilterParamsTest.kt`
- `app/src/test/java/ro/denis/scanner/processing/pdf/PdfSizeEstimatorTest.kt`
- `app/src/test/java/ro/denis/scanner/ui/crop/CropViewModelTest.kt`
- `app/src/test/java/ro/denis/scanner/ui/editor/PageEditorViewModelTest.kt`
- `app/src/test/java/ro/denis/scanner/ui/filters/FilterViewModelTest.kt`
- `app/src/test/java/ro/denis/scanner/ui/home/HomeViewModelTest.kt`
- `app/src/test/java/ro/denis/scanner/ui/reorder/ReorderViewModelTest.kt`
- `app/src/test/java/ro/denis/scanner/ui/settings/SettingsViewModelTest.kt`

---

## 3. Core Algorithm & Filter Descriptions

### Core Primitives (`OpenCvImagingPrimitives.kt`)
1. **Fast Guided Filter (`fastGuidedFilter`):** Implemented in pure OpenCV `CV_32FC1` via subsampled `Imgproc.resize(..., INTER_AREA)` + `Imgproc.boxFilter` on `I`, `P`, `I^2`, `I·P`, achieving $O(N / s^2)$ edge-aware smoothing without `ximgproc`.
2. **Paper & Photo Masks (`buildDocumentMasks256`):** Analyzes a canonical `256 px` `LAB` proxy using Sobel gradient magnitude, $L_1$ chromaticity, and morphological closing (`19×19`) to isolate true paper substrate from stamps and continuous-tone embedded photographs.
3. **Paper-Mask White Balance (`applyPaperMaskWhiteBalance`):** Shifts `a, b` toward neutral `(128, 128)` strictly from paper substrate statistics, weighted smoothly by luminance and `(1 - 0.60 * photoMask)`, preventing Gray-World tinting on colored headers/stamps.
4. **Photo-Safe Flat-Field (`estimateSafeIlluminationFullRes`, `divideFlatFieldFloat`):** Estimates illumination on the canonical `256 px` proxy, pulls photo-masked interiors toward `paperRefL` before `GaussianBlur(sigma = 6.4)` so embedded photos are never bleached, upscales `INTER_LINEAR`, and divides with floor `>= 32.0`.
5. **Smooth Tone + Chroma (`applySmoothToneAndSCurve`, `neutralizePaperChromaSmooth`):** Uses native `Imgproc.calcHist` quantiles, a `C1` smooth-knee + power S-curve LUT, and continuous `smoothstep` chroma neutralization (`lLow..lHigh`, `chromaLow..chromaHigh`) tapered near bright highlights to prevent gamut clipping.
6. **Gradient-Masked Luminance Sharpening (`adaptiveEdgeMaskedUnsharp`):** Applies unsharp masking exclusively to `L` gated by `smoothstep(|Sobel(L)|, noiseFloor, noiseFloor + 26)` so flat paper grain receives zero amplification.
7. **Hybrid Binarization (`binarizeAdaptiveHybrid`):** Evaluates page contrast gap and paper stdDev, selects `OTSU_SAUVOLA_HYBRID`, `SAUVOLA_WOLF_HYBRID` (`T = m - k(1 - s/sMax)(m - M)`), or `SAUVOLA_STANDARD` in $O(N)$ via two `Imgproc.boxFilter` passes on `I` and `I^2`, enforces blank-margin and dark-fill guards, and falls back to `ADAPTIVE_THRESH_GAUSSIAN_C` if output foreground density is degenerate.
8. **Punctuation-Protected Speckle Cleanup (`removeIsolatedSpecklesProtectingPunctuation`):** Uses `connectedComponentsWithStats` without full-image JVM `IntArray` copies, clearing tiny components up to quadratic `minSpeckleAreaPx` **only** if a `protectRadiusPx` bounding-box neighborhood contains no adjacent foreground stroke (preserving periods, `i`/`j` dots, and Romanian diacritics).

### Seven Final Filters (`DocumentFilters.kt`)
1. `ORIGINAL`: Exact untouched clone (`processedPath = null` when persisted).
2. `COLOR_ENHANCED`: LAB conversion → paper-mask AWB → Fast Guided denoise → photo-safe flat-field → smooth tone/S-curve → gradient-masked luminance unsharp → smoothstep chroma neutralization.
3. `BW_ENHANCED`: Ink-aware luminance (`0.75*gray + 0.25*min(R,G,B)`) → Fast Guided denoise → safe flat-field → percentile stretch → hybrid Sauvola/Wolf/Otsu thresholding → quadratic punctuation-protected speckle removal.
4. `GRAYSCALE_ENHANCED`: Direct single-channel `extractInkAwareLuminance` → Fast Guided denoise → flat-field → smooth tone + knee → edge-masked unsharp (no RGB/LAB overhead).
5. `CLEAN_DOCUMENT`: `COLOR_ENHANCED` base + native C++ bleed-through suppression guarded by dilated Sobel stroke-edge protection, chroma weight, and photo mask.
6. `TEXT_HANDWRITING`: Paper-mask AWB → light Fast Guided denoise (`eps = 90`) → gentle `72%` flat-field → low-clip CLAHE (`1.25..1.80`, `8×8`) → local faint-stroke darkening (`L` pull on non-flat strokes) → fine `0.0009*maxDim` edge-masked sharpen.
7. `PHOTO_PRINT`: Conservative paper-mask AWB (`0.35..0.60`) → Guided chroma moiré smoothing on `a, b` (`eps = 350..800`) → Guided halftone descreening on `L` (`eps = 220..540`) → gentle `18–34%` large-sigma (`10.0`) vignette relief without highlight clipping.

---

## 4. Numerical Parameters

| Parameter | Formula / Value | Notes |
| :--- | :--- | :--- |
| `ALGORITHM_VERSION` | `2` | Embedded in preview cache keys and `_v2_` processed filenames |
| `ILLUMINATION_WORK_LONG_EDGE` | `256 px` | Canonical proxy invariant across preview & full-res |
| `ILLUMINATION_CLOSE_KERNEL_256` | `19 × 19` (`ELLIPSE`) | ~7.4% of page long edge on proxy |
| `ILLUMINATION_MEDIAN_KERNEL_256` | `11` | Smooths closing seams |
| `ILLUMINATION_GAUSS_SIGMA_256` | `6.4` | ~2.5% of proxy (`10.0` in `PHOTO_PRINT`) |
| `ILLUMINATION_DIV_FLOOR` | `32.0` (`48.0` in `PHOTO_PRINT`) | Bounds corner shadow amplification `<= 8×` |
| `guidedRadius(maxDim)` | `(maxDim * ratio).roundToInt().coerceIn(2, 10)` | `0.002` standard, `0.0014–0.0015` fine, `0.0035` chroma |
| `bleedDilationKernel(maxDim)` | `oddClamp(maxDim * 0.012, 9, 49)` | Scale-invariant `15 @ 1200 px`, `49 @ 4096 px` |
| `strokeProtectDilationKernel(maxDim)` | `oddClamp(maxDim * 0.003, 3, 13)` | Guards thin handwriting & table lines in `CLEAN_DOCUMENT` |
| `sauvolaWindowSize(maxDim)` | `oddClamp(maxDim * 0.028, 25, 115)` | Proportional (`35 @ 1200`, `69 @ 2480`, `115 @ 4096`) |
| `sauvolaKForIntensity(intensity)` | `0.38 - (intensity / 100.0) * 0.24` | `0.38` clean -> `0.236 @ 60` -> `0.14` bold |
| `unsharpSigma(maxDim)` | `(maxDim * ratio).coerceIn(0.8, 4.5)` | `0.0011` standard (`1.32 @ 1200`), `0.0009` handwriting |
| `minSpeckleAreaPx(maxDim)` | `max(1, round(3.0 * (maxDim / 1200.0)^2))` | Quadratic (`3 @ 1200`, `13 @ 2480`, `35 @ 4096`) |
| `punctuationProtectRadiusPx(maxDim)` | `max(4, round(maxDim * 0.006))` | Protects nearby diacritics & periods |
| `MAX_PROCESSING_DIMENSION_PX` | `4096 px` | Preserves Stage 14 `3500 px` PDF renders & `sourceDpi` |

---

## 5. Executed Verification & Test Results

### Executed Local Commands
1. **Debug Build + Android Lint + Full JVM Unit Test Suite:**
   ```powershell
   .\gradlew.bat clean assembleDebug lint testDebugUnitTest --no-daemon
   ```
   - **Result:** `BUILD SUCCESSFUL in 1m 21s`
   - **Unit Test Aggregation (`app/build/test-results/testDebugUnitTest/TEST-*.xml`):**
     - **Suites:** `28`
     - **Tests Executed:** `84`
     - **Passed:** `84` (`Failures=0`, `Errors=0`, `Skipped=0`)
2. **Instrumented OpenCV Test APK Compilation & Packaging:**
   ```powershell
   .\gradlew.bat compileDebugAndroidTestKotlin assembleDebugAndroidTest --no-daemon
   ```
   - **Result:** `BUILD SUCCESSFUL in 43s`
   - Compiles `DocumentFiltersInstrumentedTest` (all 12 categories, 7 filters, intensities `0/60/100`, resolutions `1200/2480/3500/4096 px`).
3. **Release Build (R8 Minification & Resource Shrinking Enabled):**
   ```powershell
   .\gradlew.bat assembleRelease --no-daemon
   ```
   - **Result:** `BUILD SUCCESSFUL in 3m 48s`

### Non-Executed Checks (Environment Limitation)
- `connectedDebugAndroidTest` could **not** be executed on this workstation because no `adb` binary or connected Android device/emulator is present (`adb` not installed, `$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe` absent). Consequently, OpenCV native runtime image metrics from `DocumentFiltersInstrumentedTest` remain compiled and ready for execution on device, rather than claimed as executed here.

---

## 6. Image Quality Results (Observed vs. Pending Device Run)

- **Verified by executed JVM unit & metric tests (`SyntheticImageMetricsTest`, `FilterTypeCompatibilityTest`, `Stage15FilterWorkflowRegressionTest`, `CropViewModelTest`, `DocumentFilterParamsTest`):**
  - Synthetic paired ground-truth generator confirms all 12 document categories; uneven-lighting flattening strictly increases `PSNR` and `SSIM` while maintaining `Weber contrast > 0.70`, and yellowish paper casts (`chromaticity delta > 20`) are detected accurately.
  - Crop & Reset regression test passes (`filterIntensity = 92` preserved across `Apply` and `Reset`).
  - Filter switching regression test passes (every switch reads `editableSourcePath`, deletes old `processedPath`, never compounds, and restores `processedPath = null` on `ORIGINAL`; PDF export reads updated `processedPath`).
  - All 12+ historical Stage 5 & Stage 13 filter names resolve losslessly to the new 7 enum constants.
- **Pending on physical Android device / emulator:** Live OpenCV `5.1.0` pixel execution metrics from `DocumentFiltersInstrumentedTest` (`margin white mean/std`, stamp redness preservation, runtime duration ms, and `Debug.getNativeHeapAllocatedSize()` deltas across `1200..4096 px`).

---

## 7. Performance & Memory Improvements (Static Code Verification)

- **Zero full-page JVM pixel-array copies in filters:** Removed all 5 simultaneous `ByteArray` allocations (`~63 MB` JVM heap at 12.6 MP) in `suppressBleedThroughWithLocalContrast`, 3 `ByteArray`s in `whitenPaperChroma`, histogram `ByteArray` in `stretchPercentileWhitePoint`, and the `~50 MB` JVM `IntArray` + `12.6 MB` `ByteArray` in `removeSmallBlackSpeckles`. All operations now execute in native C++ `Mat` ops or sub-4 KB compact histograms/ROIs.
- **Peak Bitmap/Mat separation:** `DocumentFilterEngine` recycles `sourceBitmap` immediately after `Utils.bitmapToMat` and releases `outMat` immediately after `Utils.matToBitmap`, avoiding holding decoded `Bitmap` + output `Bitmap` + full intermediate `Mat` graph simultaneously.
- **Single-channel Grayscale:** `GRAYSCALE_ENHANCED` runs on 1-channel luminance instead of 3-channel RGB -> LAB -> RGB -> RGBA, halving filter Mat allocations and CPU work.
- **Bounded preview cache:** `DocumentFilterEngine` scales `LruCache` to `1/8th maxMemory` clamped between `16 MB` and `32 MB` (`clearPreviewCache()` exposed), and caches `generatePreviews` thumbnail tiles cleanly.
- **PDFBox temp-file buffering:** `PdfGeneratorImpl.generateSearchablePdfWithPdfBox` now configures `MemoryUsageSetting.setupTempFileOnly()` matching `PdfMergerImpl`.

---

## 8. Known Limitations & Remaining Issues

1. **On-device OpenCV benchmarks pending:** `DocumentFiltersInstrumentedTest` has been compiled and packaged into `app-debug-androidTest.apk`, but execution against physical Android hardware (such as Samsung S23 Ultra) is still required to gather empirical timing/PSNR/CER tables on real smartphone photos.
2. **Repeated Manual Crop Recompression:** Performing a *second* crop in `CropScreen` still decodes `page.croppedPath` (JPEG Q94) rather than remapping normalized quad coordinates back onto `originalPath`. Original `original/` captures remain untouched so `"Resetează"` still restores the clean master image.
3. **Unsigned Release APK:** `app/build.gradle.kts` has no `signingConfigs.release`, so `assembleRelease` outputs `app-release-unsigned.apk` (standard for local un-signed builds prior to keystore signing).
4. **GitHub Actions Workflow Scope:** `.github/workflows/android.yml` currently triggers only on `push`/`pull_request` to `main` (plus `workflow_dispatch`) and uploads `scanner-debug-apk` (`app-debug.apk`), rather than building on `feature/*` branches or uploading a release APK.

---

## 9. APK Build Artifacts (Verified Locally)

| Artifact | Path (relative to repo root) | Size (bytes) | Notes |
| :--- | :--- | ---: | :--- |
| **Release APK (R8)** | `app/build/outputs/apk/release/app-release-unsigned.apk` | `274,027,055` | R8 minified & resource-shrunk (`isMinifyEnabled = true`) |
| **Debug APK** | `app/build/outputs/apk/debug/app-debug.apk` | `299,690,024` | Verified with `assembleDebug lint testDebugUnitTest` |
| **AndroidTest APK** | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `354,301` | Contains `DocumentFiltersInstrumentedTest` |

---

## 10. Git & Delivery Summary

- **Feature Branch:** `feature/stage-15-professional-scanner`
- **Baseline Commit (`main`):** `d062612`
- **Excluded Unrelated Files:** `LUCID_SCAN_IMAGE_PROCESSING_AUDIT.md` and `Lucid_Scan_Raport.pdf` remain untracked and untouched on disk (not committed).
- **CI Workflow Note:** Per Stage 15 rules, `.github/workflows/android.yml` was not modified and `main` was not touched. Merging into `main` (or enabling a branch trigger + release job after user review) will execute CI on GitHub.
