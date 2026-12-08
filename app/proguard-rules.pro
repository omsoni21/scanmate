# ProGuard rules for ScanMate

# Keep OpenCV classes and native methods
-keep class org.opencv.** { *; }
-dontwarn org.opencv.**
-keepclassmembers class * {
    native <methods>;
}

# Keep ML Kit Text Recognition
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.** { *; }
-dontwarn com.google.mlkit.**

# Keep Apache PDFBox
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**

# Keep Room entities and Domain models
-keep class com.example.data.local.** { *; }
-keep class com.example.domain.model.** { *; }

# Keep Kotlin Serialization
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keepclassmembers class * {
    @kotlinx.serialization.Serializer *;
}
