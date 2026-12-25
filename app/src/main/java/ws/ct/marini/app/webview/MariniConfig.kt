package ws.ct.marini.app.webview

object MariniConfig {
    const val SITE_URL = "https://marini.ct.ws/"
    const val ALLOWED_HOST = "marini.ct.ws"

    fun isAllowedHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val normalized = host.lowercase()
        return normalized == ALLOWED_HOST || normalized.endsWith(".$ALLOWED_HOST")
    }
}
