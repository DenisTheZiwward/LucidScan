# Lucid Scan

**Lucid Scan** is a free, privacy-first Android document scanner and PDF toolkit — **no ads, no watermarks, no accounts, and no cloud uploads**. Scan physical documents, clean them up with OpenCV filters, make them searchable with offline OCR, and merge or reorganize PDFs directly on your phone.

*(Interface currently in Romanian.)*

---

## Features

### Scanning & Document Management
- **Multi-page scanning** via Google ML Kit Document Scanner (camera capture + gallery import, up to 50 pages per scan).
- **Import external PDFs** from device storage into your local history.
- **Full-text search** on the Home screen matching both document titles and OCR-extracted text (diacritic-insensitive).
- **Multi-select mode** (long-press any card) for batch delete, rename, and ordered PDF merging.

### Page Editor & Image Processing
- **Manual perspective crop editor** with 4 corner + 4 edge midpoint handles, a live circular zoom loupe, OpenCV automatic edge detection, 90° rotation, and non-destructive reset to the original photo.
- **7 OpenCV image filters** with live previews and an *Apply to all pages* option:
  - *Original*, *Enhanced Color* (CLAHE + saturation), *Sharp Color*, *Grayscale*, *No Shadows*, *B&W*, and *Sharp B&W*.
  - Originals are never overwritten.
- **Drag-and-drop page reordering** with haptic feedback, 90° rotation, page deletion with 5-second Undo, and appending new pages at any time.

### Offline OCR & Searchable PDFs
- **Two offline OCR engines:**
  - **Rapid (Latin):** Bundled ML Kit Text Recognition v2 — works immediately with no downloads.
  - **Precis (Tesseract LSTM):** Downloadable `tessdata_fast` language packs managed in *Settings > Limbi OCR* for **14 languages** (Romanian, English, Hungarian, German, French, Italian, Spanish, Portuguese, Polish, Bulgarian, Russian, Ukrainian, Turkish, Greek) plus optional **OSD** (90°/180°/270° orientation & script detection).
- **OpenCV OCR preprocessing** (upscaling, text-line deskewing, contrast-gated adaptive thresholding) and **column-aware invisible PDF text layers** so multi-column pages copy cleanly without mixing columns.
- **Copy text** from any page directly to the clipboard.

### PDF Export & Lossless PDF Merge
- **Flexible PDF export:** Choose *Original* (exact aspect ratio at 200 DPI), *A4*, or *Letter*; *Small / Medium / Large* quality presets with live MB size estimation; save to `Documents/Scanner` or share directly, with mid-export cancellation support.
- **Merge PDFs without rasterization:** Combine multiple exported or imported PDFs (no page limit), reorder source files or individual pages via drag-and-drop with lazy-loaded thumbnails and color-coded source tags, rotate or remove pages with Undo, and export using `PdfBox-Android` page copying — preserving original quality, file size, and existing OCR text layers.

### Privacy & Offline Design
- Works completely offline for scanning, editing, filtering, OCR, exporting, and merging.
- The `INTERNET` permission is used **strictly** to download optional Tesseract `tessdata_fast` language packs from GitHub — zero analytics, zero tracking, and zero document uploads.

---

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose (Material 3), Liquid Glass styling (Haze blur + AGSL shader)
- **Architecture:** MVVM, Hilt DI, Coroutines & Flow, Room, Jetpack DataStore
- **Document & Imaging Pipeline:** OpenCV 5, ML Kit Document Scanner, ML Kit Text Recognition v2, Tesseract4Android (OpenMP), PdfBox-Android, Android `PdfRenderer`, Coil 3
- **Compatibility:** Android 8.0+ (`minSdk 26`)
