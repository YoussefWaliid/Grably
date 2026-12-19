# Keep BuildConfig fields used by the updater, version checks, and debug timing logs
-keep class com.example.BuildConfig { *; }

# Keep @Keep-annotated classes and members
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <fields>;
    @androidx.annotation.Keep <methods>;
}

# Keep youtubedl-android, youtubedl-common, FFmpeg, and native wrapper bindings
-keep class com.yausername.youtubedl.** { *; }
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.youtubedl_common.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
-keep class io.github.junkfood02.youtubedl_android.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class org.apache.commons.io.** { *; }
-dontwarn com.yausername.**
-dontwarn org.apache.commons.compress.**
-dontwarn org.apache.commons.io.**

# Keep Jackson used internally by youtubedl-android ObjectMapper
-keep class com.fasterxml.jackson.** { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-dontwarn com.fasterxml.jackson.**

# Keep Moshi generated adapters, Gson/kotlinx.serialization defensive keeps
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-dontwarn com.google.gson.**
-dontwarn kotlinx.serialization.**

# Keep app DTOs, media models, extraction models, and updater models
-keep class com.example.updater.** { *; }
-keep class com.example.data.model.** { *; }
-keep class com.example.data.engine.QuickMediaPreview { *; }
-keep class com.example.data.engine.CachedMediaEntry { *; }
-keep class com.example.data.engine.ParsedFormat { *; }

# Keep AndroidX Media3 playback components
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Keep Room database entities & DAOs
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }

# Keep OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

# Keep Coil image loader
-keep class coil.** { *; }
-dontwarn coil.**

# Strip verbose/debug/info logs from release builds so no internal URLs or diagnostics leak
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
