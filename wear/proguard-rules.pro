# Proguard rules for Velo Wear

# Keep models and members annotated with @androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keepclassmembers enum * {
    @androidx.annotation.Keep *;
}

# Wearable APIs and Health Services public interfaces
-keep class com.google.android.gms.wearable.** {
    public protected *;
}
-keep class androidx.health.services.client.** {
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
