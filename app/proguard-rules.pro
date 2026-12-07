# Keep native JNI entry points and reflected classes for OpenCV
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# Keep ML Kit Document Scanner API & Play Services callbacks
-keep class com.google.mlkit.vision.documentscanner.** { *; }
-dontwarn com.google.mlkit.**

# Keep Room database, entities, and DAOs
-keep class ro.denis.scanner.data.local.** { *; }

# Keep ML Kit Text Recognition v2 (Latin bundled model)
-keep class com.google.mlkit.vision.text.** { *; }

# Keep PdfBox-Android & FontBox resources and classes
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn com.tom_roush.fontbox.**
-dontwarn org.bouncycastle.**

# Keep Tesseract4Android & Leptonica JNI native methods and classes
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-dontwarn com.googlecode.tesseract.android.**
-dontwarn com.googlecode.leptonica.android.**
