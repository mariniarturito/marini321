package ws.ct.marini.app.webview

import android.net.Uri
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView

class MariniWebChromeClient(
    private val onShowFileChooser: (
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams?
    ) -> Boolean,
    private val onPermissionRequest: (PermissionRequest) -> Unit,
    private val onGeolocationRequest: (
        origin: String,
        callback: GeolocationPermissions.Callback
    ) -> Unit,
    private val onPageProgressChanged: (WebView?, Int) -> Unit
) : WebChromeClient() {

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        if (filePathCallback == null) return false
        return onShowFileChooser.invoke(webView, filePathCallback, fileChooserParams)
    }

    override fun onPermissionRequest(request: PermissionRequest?) {
        if (request == null) return
        onPermissionRequest.invoke(request)
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String?,
        callback: GeolocationPermissions.Callback?
    ) {
        if (origin.isNullOrBlank() || callback == null) return
        onGeolocationRequest.invoke(origin, callback)
    }

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        onPageProgressChanged(view, newProgress)
    }
}
