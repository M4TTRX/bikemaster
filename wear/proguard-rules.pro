# Proguard rules for Velo Wear

# Keep shared contract and models annotated with @androidx.annotation.Keep
-keep class com.velo.shared.** { *; }
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keepclassmembers enum * {
    @androidx.annotation.Keep *;
}

# Wearable APIs public interfaces
-keep class com.google.android.gms.wearable.** {
    public protected *;
}

# Wear Compose public interfaces
-keep class androidx.wear.compose.** {
    public protected *;
}

# Strip debug and verbose logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}
