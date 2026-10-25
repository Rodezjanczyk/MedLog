# Room, CameraX, ML Kit and WorkManager ship their own consumer rules.
# App-specific keeps:

# Event payloads are parsed by string key via org.json — no reflection on our types,
# but keep enum names we persist by name.
-keepclassmembers enum pl.medlog.data.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ML Kit text/barcode: keep native-adjacent classes (belt and suspenders).
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
