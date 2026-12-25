package ws.ct.marini.app.webview

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import org.json.JSONObject
import ws.ct.marini.app.R
import java.io.File
import java.io.FileOutputStream

object DownloadHelper {

    const val BLOB_BRIDGE_NAME = "MariniBlobBridge"
    private const val MAX_BLOB_BYTES = 25 * 1024 * 1024 // 25 MB

    fun enqueue(
        context: Context,
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "http") {
            Toast.makeText(
                context,
                context.getString(R.string.download_unsupported),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val fileName = sanitizeFileName(
            URLUtil.guessFileName(url, contentDisposition, mimeType)
        )

        val request = DownloadManager.Request(uri).apply {
            if (mimeType.isNotBlank()) {
                setMimeType(mimeType)
            }
            setTitle(fileName)
            setDescription(context.getString(R.string.download_in_progress))
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)

            val cookie = CookieManager.getInstance().getCookie(url)
            if (!cookie.isNullOrBlank()) {
                addRequestHeader("Cookie", cookie)
            }
            if (userAgent.isNotBlank()) {
                addRequestHeader("User-Agent", userAgent)
            }
        }

        try {
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            Toast.makeText(
                context,
                context.getString(R.string.download_started, fileName),
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Exception) {
            Toast.makeText(
                context,
                context.getString(R.string.download_failed),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun downloadBlob(webView: WebView, blobUrl: String, mimeType: String) {
        if (!blobUrl.startsWith("blob:", ignoreCase = true)) return
        val safeUrl = JSONObject.quote(blobUrl)
        val safeMime = JSONObject.quote(mimeType)
        val script = """
            (function() {
              fetch($safeUrl)
                .then(function(r) { return r.blob(); })
                .then(function(b) {
                  if (b.size > $MAX_BLOB_BYTES) {
                    window.$BLOB_BRIDGE_NAME.onError('size');
                    return;
                  }
                  var reader = new FileReader();
                  reader.onloadend = function() {
                    var result = reader.result || '';
                    var base64 = result.indexOf(',') >= 0 ? result.split(',')[1] : '';
                    window.$BLOB_BRIDGE_NAME.saveBase64(base64, b.type || $safeMime);
                  };
                  reader.readAsDataURL(b);
                })
                .catch(function() {
                  window.$BLOB_BRIDGE_NAME.onError('fetch');
                });
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return cleaned.ifBlank { "marini_download" }
    }

    class BlobBridge(
        private val context: Context,
        private val webView: WebView
    ) {
        @JavascriptInterface
        fun saveBase64(base64Data: String, mimeType: String) {
            webView.post {
                val currentUri = webView.url?.let(Uri::parse)
                val isTrusted = currentUri?.scheme.equals("https", ignoreCase = true) &&
                    MariniConfig.isAllowedHost(currentUri?.host)
                if (!isTrusted || base64Data.isBlank()) return@post

                try {
                    val bytes = Base64.decode(base64Data, Base64.DEFAULT)
                    if (bytes.size > MAX_BLOB_BYTES) return@post

                    val ext = MimeTypeMap.getSingleton()
                        .getExtensionFromMimeType(mimeType)
                        ?: "bin"
                    val fileName = sanitizeFileName(
                        "MARINI_${System.currentTimeMillis()}.$ext"
                    )

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
                            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        }
                        val resolver = context.contentResolver
                        val targetUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            ?: return@post
                        resolver.openOutputStream(targetUri)?.use { it.write(bytes) }
                    } else {
                        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        if (!dir.exists()) dir.mkdirs()
                        FileOutputStream(File(dir, fileName)).use { it.write(bytes) }
                    }

                    Toast.makeText(
                        context,
                        context.getString(R.string.download_started, fileName),
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (_: Exception) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.download_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        @JavascriptInterface
        fun onError(@Suppress("UNUSED_PARAMETER") reason: String) {
            webView.post {
                Toast.makeText(
                    context,
                    context.getString(R.string.download_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}
