package ws.ct.marini.app.webview

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import ws.ct.marini.app.R

class MariniWebViewClient(
    private val context: Context,
    private val onPageFinished: (WebView) -> Unit,
    private val onHistoryUpdated: (Boolean) -> Unit,
    private val onMainFrameError: (title: String, detail: String) -> Unit,
    private val onClearError: () -> Unit
) : WebViewClient() {

    private var mainFrameFailed = false

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        mainFrameFailed = false
        onHistoryUpdated(view?.canGoBack() ?: false)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        if (view != null) {
            if (!mainFrameFailed) {
                onClearError()
            }
            onPageFinished.invoke(view)
            onHistoryUpdated(view.canGoBack())
        }
    }

    override fun shouldOverrideUrlLoading(
        view: WebView?,
        request: WebResourceRequest?
    ): Boolean {
        val uri = request?.url ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()

        // Links do próprio domínio MARINI permanecem na WebView e sempre em HTTPS
        if ((scheme == "https" || scheme == "http") && MariniConfig.isAllowedHost(uri.host)) {
            if (scheme == "http") {
                val upgraded = uri.buildUpon().scheme("https").build().toString()
                view?.loadUrl(upgraded)
                return true
            }
            return false
        }

        // Links externos (outros sites, tel:, mailto:, whatsapp:, intent:, etc.)
        return openExternalUri(uri)
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame != true) return

        mainFrameFailed = true
        val detail = when (error?.errorCode) {
            ERROR_HOST_LOOKUP,
            ERROR_CONNECT,
            ERROR_TIMEOUT -> context.getString(R.string.error_no_internet_detail)
            ERROR_FAILED_SSL_HANDSHAKE -> context.getString(R.string.error_ssl_detail)
            else -> context.getString(R.string.error_generic_detail)
        }
        onMainFrameError(context.getString(R.string.error_connection_title), detail)
    }

    override fun onReceivedSslError(
        view: WebView?,
        handler: SslErrorHandler?,
        error: SslError?
    ) {
        // Nunca ignorar erros de certificado SSL
        handler?.cancel()
        mainFrameFailed = true
        onMainFrameError(
            context.getString(R.string.error_ssl_title),
            context.getString(R.string.error_ssl_detail)
        )
    }

    private fun openExternalUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase().orEmpty()

        if (scheme == "intent") {
            return try {
                val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                } else {
                    val fallbackUrl = intent.getStringExtra("browser_fallback_url")
                    if (!fallbackUrl.isNullOrBlank()) {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    } else {
                        showUnavailableAppToast()
                    }
                }
                true
            } catch (_: Exception) {
                showUnavailableAppToast()
                true
            }
        }

        return try {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            showUnavailableAppToast()
            true
        }
    }

    private fun showUnavailableAppToast() {
        Toast.makeText(
            context,
            context.getString(R.string.error_external_app),
            Toast.LENGTH_SHORT
        ).show()
    }
}
