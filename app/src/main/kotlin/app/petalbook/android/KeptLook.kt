package app.petalbook.android

import android.content.Context
import android.content.res.Configuration

/**
 * What the web last said of its theme and its palette, kept on the device from one start to the next: the first frame is drawn
 * with it, before there is a page. It is the device's and no person's, as the web keeps both in the page's storage and not
 * with the account; after a sign-out the page says anew what it has. Each place has a storage of its own, and so a look of its own.
 */
class KeptLook(private val context: Context, place: Place) {
    private val kept = context.getSharedPreferences(if (place == Place.LOCAL) "look-local" else "look", Context.MODE_PRIVATE)

    var theme = Theme.of(kept.getString(THEME, null)) ?: Theme.SYSTEM
        set(value) {
            field = value
            kept.edit().putString(THEME, value.name.lowercase()).apply()
        }

    var palette = Palette.kept(kept.getString(COLORS, null))
        set(value) {
            field = value
            // The two others: the one color of the page's ground that an older app kept.
            kept.edit().putString(COLORS, value.toKeep()).remove("color").remove("dark").apply()
        }

    val look get() = Look.of(palette, theme, context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)

    private companion object {
        const val THEME = "theme"
        const val COLORS = "colors"
    }
}
