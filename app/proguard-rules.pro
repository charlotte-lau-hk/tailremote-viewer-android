# Keep ZXing classes used via reflection
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }

# Keep WebView @JavascriptInterface methods (clipboard bridge & blob downloads)
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
