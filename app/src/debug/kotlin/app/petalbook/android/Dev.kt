package app.petalbook.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.webkit.WebView
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.net.URLConnection

/** What only a debug build can do. docs/checks.md */
object Dev {
    /** Lets a computer look into the page, and sends the page's requests to the test server where scripts/dev-server.sh named one. */
    @SuppressLint("RequiresFeature") // Asked for below.
    fun prepare(context: Context, then: () -> Unit) {
        WebView.setWebContentsDebuggingEnabled(true)
        val port = port(context) ?: return then()
        val proxy = ProxyConfig.Builder().addProxyRule("http://127.0.0.1:$port").build()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) ProxyController.getInstance().setProxyOverride(proxy, context.mainExecutor, then)
        else error("This WebView cannot be sent to the test server")
    }

    /** What the app fetches itself takes the same way as the page's requests. */
    fun connect(context: Context, url: URL): URLConnection {
        val port = port(context) ?: return url.openConnection()
        return url.openConnection(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port)))
    }

    /** An address in Google's place, where `dev/res` has one as `dev_push_address`: nothing is asked of Google then, and `DevPush` brings the messages. */
    fun addresses(context: Context): PushAddresses? {
        @SuppressLint("DiscouragedApi")
        val address = context.resources.getIdentifier("dev_push_address", "string", context.packageName).takeIf { it != 0 }?.let(context.resources::getString) ?: return null
        val kept = context.getSharedPreferences("dev", Context.MODE_PRIVATE)
        return object : PushAddresses {
            override val isPossible = true
            /** Google's library says the address by itself each time it is asked, also where it is the one it had. How often that was is in the settings `dev`. */
            override fun get(): String {
                kept.edit().putInt("asked", kept.getInt("asked", 0) + 1).apply()
                return "$address-${kept.getInt("address", 0)}".also { SystemPush.of(context).registered(it) }
            }
            override fun giveUp() = kept.edit().putInt("address", kept.getInt("address", 0) + 1).apply()
        }
    }

    @SuppressLint("DiscouragedApi") // The number is there only after scripts/dev-server.sh.
    private fun port(context: Context) = context.resources.getIdentifier("dev_server_port", "integer", context.packageName).takeIf { it != 0 }?.let(context.resources::getInteger)

    /** `am start … --es path /me` opens that page. */
    fun path(intent: Intent): String? = intent.getStringExtra("path")?.takeIf { it.startsWith("/") && !it.startsWith("//") }
}
