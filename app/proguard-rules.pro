# Keep native JNI entry points and reflected classes for OpenCV
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**

# Keep ML Kit Document Scanner API & Play Services callbacks
-keep class com.google.mlkit.vision.documentscanner.** { *; }
-dontwarn com.google.mlkit.**

# Keep Room database, entities, and DAOs
-keep class ro.denis.scanner.data.local.** { *; }
