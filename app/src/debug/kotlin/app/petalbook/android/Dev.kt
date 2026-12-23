package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.webkit.WebView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController

/** What only a debug build can do. docs/checks.md */
object Dev {
    /** Lets a computer look into the page, and sends the page's requests to the test server where scripts/dev-server.sh named one. */
    @SuppressLint("DiscouragedApi")
    fun prepare(context: Context, then: () -> Unit) {
        WebView.setWebContentsDebuggingEnabled(true)
        val port = context.resources.getIdentifier("dev_server_port", "integer", context.packageName)
        if (port == 0) return then()
        val proxy = ProxyConfig.Builder().addProxyRule("http://127.0.0.1:${context.resources.getInteger(port)}").build()
        ProxyController.getInstance().setProxyOverride(proxy, context.mainExecutor, then)
    }

    /** `am start … --es path /me` opens that page. */
    fun path(intent: Intent): String? = intent.getStringExtra("path")?.takeIf { it.startsWith("/") && !it.startsWith("//") }
}
