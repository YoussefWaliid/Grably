# Keep BuildConfig fields used by the updater and version checks
-keep class com.example.BuildConfig { *; }

# Keep youtubedl-android and native wrapper bindings
-keep class com.yausername.youtubedl.** { *; }
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.ffmpeg.** { *; }
-keep class io.github.junkfood02.youtubedl_android.** { *; }
-keep class org.apache.commons.compress.archivers.zip.** { *; }
-dontwarn com.yausername.**
-dontwarn org.apache.commons.compress.**

# Keep Moshi generated adapters and models
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class com.example.updater.** { *; }
-keep class com.example.data.model.UpdateInfo { *; }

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
