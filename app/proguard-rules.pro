# No logging in release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Native code looks these up by name.
-keep class net.zetetic.database.** { *; }
-keep class io.legere.pdfiumandroid.** { *; }
-dontwarn com.google.errorprone.annotations.**
