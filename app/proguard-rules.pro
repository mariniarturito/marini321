# Preserva a ponte JavaScript usada apenas para downloads blob:
-keepclassmembers class ws.ct.marini.app.webview.DownloadHelper$BlobBridge {
    @android.webkit.JavascriptInterface <methods>;
}
