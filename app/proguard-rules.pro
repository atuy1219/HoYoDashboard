# Keep WorkManager worker constructor invoked via reflection
-keep class com.atuy.hoyodashboard.widget.WidgetSyncWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# OkHttp optional TLS platform providers not bundled on Android
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn org.jsoup.**

# Strip verbose/debug logging calls in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
