package ws.ct.marini.app.webview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import ws.ct.marini.app.BuildConfig

object MariniWebViewFactory {

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        webViewClient: MariniWebViewClient,
        webChromeClient: MariniWebChromeClient,
        onDownloadRequested: (
            url: String,
            userAgent: String,
            contentDisposition: String,
            mimeType: String
        ) -> Unit
    ): WebView {
        // Depuração remota ativa somente em builds de debug
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)

            settings.apply {
                // Requisitos essenciais para o site funcionar corretamente
                javaScriptEnabled = true
                domStorageEnabled = true
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)

                // Layout responsivo em retrato e paisagem
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false

                // Cache e multimídia
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = false

                // Geolocalização (controlada no WebChromeClient com permissão de runtime)
                setGeolocationEnabled(true)

                // Segurança: HTTPS estrito, sem conteúdo misto e sem acesso arbitrário a arquivos
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                allowFileAccess = false
                allowContentAccess = true
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = true
                }
            }

            // Cookies e sessões persistentes
            val activeWebView = this
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setAcceptThirdPartyCookies(activeWebView, true)
            }

            // Ponte para downloads originados de URLs blob:
            addJavascriptInterface(
                DownloadHelper.BlobBridge(context, this),
                DownloadHelper.BLOB_BRIDGE_NAME
            )

            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                onDownloadRequested(url, userAgent, contentDisposition, mimeType)
            }

            this.webViewClient = webViewClient
            this.webChromeClient = webChromeClient
        }
    }
}
