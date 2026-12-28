package app.petalbook.android

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

/**
 * The language of the app's own words. It is the page's, which can differ from the system's (`language.set`, Core's
 * docs/design/apps.md §7.6), and is kept, so that the next start has it from its first frame. Before the first one, and
 * for a language the app has no words in, the system's order of languages decides. It is one for both places: each page
 * says its own at every load.
 */
object Words {
    private val TAG = Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{1,8})*")
    /** What `res` has words in. */
    private val OWN = setOf("en", "zh")
    private const val KEY = "tag"

    fun isTag(tag: String) = tag.length <= 35 && TAG.matches(tag)

    /** Null: the app has no words in it. */
    fun own(tag: String?): Locale? = tag?.let(Locale::forLanguageTag)?.takeIf { it.language in OWN }

    private fun kept(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)

    /** True: it is another than the one before. */
    fun keep(context: Context, tag: String): Boolean {
        if (kept(context).getString(KEY, null) == tag) return false
        kept(context).edit().putString(KEY, tag).apply()
        return true
    }

    /** [context], for reading words only: not for views, which would lose the window's theme. */
    fun of(context: Context): Context {
        val locale = own(kept(context).getString(KEY, null)) ?: return context
        return context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocales(LocaleList(locale)) })
    }
}

/** Every word of the app's own is read from here, and never from the activity. */
val Context.words get() = Words.of(this)
