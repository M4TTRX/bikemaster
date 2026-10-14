# Proguard rules for Velo

# Keep Nordic BLE Library
-keep class no.nordicsemi.android.ble.** { *; }

# Keep DataStore & Kotlin serialization
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Strip debug and verbose logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}
