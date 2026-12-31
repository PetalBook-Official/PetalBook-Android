package app.petalbook.android

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.WebView
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

/** Android's part of [Sending]: fetches the files and makes the intent of the system's sheet. */
class Outgoing private constructor(private val context: Context) {
    private val origin = Origin(BuildConfig.ORIGIN)
    private val folder = File(context.cacheDir, FOLDER)
    private val working = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // Of the start before this one.
    init { working.execute { Sending.sweep(folder, Long.MAX_VALUE) } }

    fun sweepOld() = working.execute { Sending.sweep(folder, System.currentTimeMillis() - DAY) }

    /** The person has signed out. */
    fun clear() = working.execute { Sending.sweep(folder, Long.MAX_VALUE) }

    /** [done], on the main thread: the sheet to open. */
    fun sheet(place: Place, call: Call.ShareOpen, done: (Result<Intent>) -> Unit) {
        working.execute {
            val result = runCatching { if (call.files.isEmpty()) words(call) else files(place, call) }.map(::chooser)
            main.post { done(result) }
        }
    }

    /** [done], on the main thread: the sheet with the PDF of the page in [view]. */
    fun pdf(view: WebView, call: Call.ShareOpen, done: (Result<Intent>) -> Unit) {
        sweepOld()
        val own = File(folder, UUID.randomUUID().toString())
        val name = FileName.clean(call.pdf!!) ?: "page.pdf"
        // After the sweeps that are waiting.
        working.execute {
            val isMade = own.mkdirs()
            main.post {
                if (!isMade) return@post done(Result.failure(Refusal.failed()))
                Pdf.write(view, File(own, name), context.resources.configuration.locales[0].country) { isWhole ->
                    if (isWhole) done(Result.success(chooser(given(listOf(File(own, name)), "application/pdf", call.title))))
                    else {
                        working.execute { own.deleteRecursively() }
                        done(Result.failure(Refusal.failed()))
                    }
                }
            }
        }
    }

    private fun words(call: Call.ShareOpen) = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Sending.words(call.text, call.url)).named(call.title)

    private fun Intent.named(title: String?) = apply { if (title != null) putExtra(Intent.EXTRA_TITLE, title).putExtra(Intent.EXTRA_SUBJECT, title) }

    private fun files(place: Place, call: Call.ShareOpen): Intent {
        sweepOld()
        val files = Sending.fetch(folder, call.files, free = { StatFs(context.cacheDir.path).availableBytes }) { get(place, it) }
        return given(files, Sending.type(files.map { it.name }, MimeTypeMap.getSingleton()::getMimeTypeFromExtension), call.title)
    }

    /** What gives [files] of [folder] to whoever is chosen. */
    private fun given(files: List<File>, type: String, title: String?): Intent {
        val uris = ArrayList(files.map { FileProvider.getUriForFile(context, "${context.packageName}.files", it) })
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        // The right to read goes with these, and with nothing else.
        intent.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        return intent.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).named(title)
    }

    /** As the page would, with its session. */
    private fun get(place: Place, path: String): Sending.Fetched {
        if (Route.of(Uri.decode(path.substringBefore('?'))) == Route.Device) {
            val answer = (if (place == Place.LOCAL) LocalPages.of(context).answer("GET", path, emptyMap(), ofAccount = false) else SignIn.ofEngine(path)) ?: throw Refusal.failed()
            fun header(name: String) = answer.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
            return Sending.Fetched(answer.status, header("Content-Type"), header("Content-Disposition"), answer.body)
        }
        // The pages of this device have no server.
        if (place == Place.LOCAL) throw Refusal.denied()
        val url = origin.text + path
        val connection = Dev.connect(context, URL(url)) as HttpURLConnection
        connection.connectTimeout = PATIENCE
        connection.readTimeout = PATIENCE
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty(Client.HEADER, Client.ours.header)
        CookieManager.getInstance().getCookie(url)?.let { connection.setRequestProperty("Cookie", it) }
        val status = connection.responseCode
        val body = (if (status < 400) connection.inputStream else null) ?: "".byteInputStream()
        return Sending.Fetched(status, connection.contentType, connection.getHeaderField("Content-Disposition"), body)
    }

    /** The system's sheet, without the app's own entry in it. */
    fun chooser(intent: Intent): Intent = Intent.createChooser(intent, intent.getStringExtra(Intent.EXTRA_TITLE))
        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context.packageName, "${context.packageName}.Receive")))

    companion object {
        /** As res/xml/files.xml names it. */
        private const val FOLDER = "sent"
        private const val PATIENCE = 30_000
        private const val DAY = 24L * 60 * 60 * 1000

        @SuppressLint("StaticFieldLeak") // The application's context, which is there as long as this.
        private var one: Outgoing? = null
        @Synchronized fun of(context: Context) = one ?: Outgoing(context.applicationContext).also { one = it }
    }
}
