# Proguard rules for Velo

# Tighten Nordic BLE Library: retain public and protected API surface and callbacks
-keep class no.nordicsemi.android.ble.** {
    public protected *;
}
-keep interface no.nordicsemi.android.ble.** {
    public protected *;
}

# Keep models and members annotated with @androidx.annotation.Keep for DataStore / serialization
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}
-keepclassmembers enum * {
    @androidx.annotation.Keep *;
}

# Strip debug and verbose logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

