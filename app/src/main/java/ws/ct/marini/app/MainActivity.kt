package ws.ct.marini.app

import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import ws.ct.marini.app.ui.MariniScreen
import ws.ct.marini.app.ui.theme.MariniTheme

class MainActivity : ComponentActivity() {

    private var webViewRef: WebView? = null
    private var savedWebViewState: Bundle? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        savedWebViewState = savedInstanceState?.getBundle(KEY_WEBVIEW_STATE)

        setContent {
            MariniTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MariniScreen(
                        savedState = savedWebViewState,
                        onWebViewCreated = { webView -> webViewRef = webView },
                        onInitialStateRestored = { savedWebViewState = null }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val webView = webViewRef ?: return
        val webBundle = Bundle()
        webView.saveState(webBundle)
        outState.putBundle(KEY_WEBVIEW_STATE, webBundle)
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onStop() {
        CookieManager.getInstance().flush()
        super.onStop()
    }

    companion object {
        private const val KEY_WEBVIEW_STATE = "marini_webview_state"
    }
}
