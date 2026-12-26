package app.petalbook.android

/** Which entry of the history is on the screen: `nav.page`, Core's docs/design/apps.md §7.6. */
data class PageEntry(
    val key: String,
    /** How far the page is scrolled, in the window or in a box of its own, in CSS pixels. */
    val scroll: Int,
    /** Changes with whatever makes older pictures wrong: the person, the space, the colors, the language. */
    val scope: String,
    /** It shows what no picture may be taken of. */
    val isPrivate: Boolean = false,
    /** Its place in the history. The app's own script adds it for a web that does not say it. Null: not known. */
    val index: Int? = null,
    /** `first`: a place of the bar. The finger goes to no page before it, whatever the history has there. */
    val isRoot: Boolean = false,
)

/**
 * The pictures of pages that back may lead to. In memory only. [B] is a bitmap; the rules do not look into it.
 *
 * A picture belongs to an entry of the history and to the place it was scrolled to. It is asked for with a [Ticket] and comes
 * a moment later, when it is taken only if nothing has changed since.
 */
class Pictures<B : Any> {
    data class Size(val width: Int, val height: Int)
    data class Shot<B>(val key: String, val index: Int, val scroll: Int, val size: Size, val hasBar: Boolean, val image: B)
    data class Ticket(val epoch: Int, val key: String, val index: Int, val scroll: Int, val size: Size, val hasBar: Boolean)

    /** What is known of the page that back leads to. */
    sealed interface Before<out B> {
        data class Picture<B>(val shot: Shot<B>) : Before<B>
        /** It must not be shown: the page's plain ground stands for it. */
        data object Private : Before<Nothing>
        data object Unknown : Before<Nothing>
    }

    private class Entry<B>(val key: String, var scroll: Int, var isPrivate: Boolean, var isRoot: Boolean, var shot: Shot<B>?)
    private val entries = sortedMapOf<Int, Entry<B>>()
    private var scope: String? = null
    private var here: Int? = null
    private var epoch = 0
    val current: PageEntry? get() = here?.let { at -> entries[at]?.run { PageEntry(key, scroll, scope.orEmpty(), isPrivate, at, isRoot) } }
    /** Whether the finger may take hold of the page on the screen for the one before it. */
    val leadsBack get() = current?.isRoot != true
    /** Nothing is before the page on the screen. */
    val isFirst get() = here == 0
    val count get() = entries.values.count { it.shot != null }

    /** The page says where it is. True: it is another entry than before. */
    fun page(page: PageEntry): Boolean {
        if (page.scope != scope) {
            clear()
            scope = page.scope
        }
        // Without its place nobody knows what is before it.
        val index = page.index ?: return clear().let { true }
        val before = here?.let { entries[it]?.key to it }
        // What lay beyond it is not come back to, and an entry that took another's place has nothing of it.
        entries.keys.filter { it > index }.forEach(entries::remove)
        val entry = entries[index]?.takeIf { it.key == page.key } ?: Entry<B>(page.key, page.scroll, page.isPrivate, page.isRoot, null).also { entries[index] = it }
        entry.scroll = page.scroll
        entry.isPrivate = page.isPrivate
        entry.isRoot = page.isRoot
        if (page.isPrivate) entry.shot = null
        here = index
        val isOther = before != page.key to index
        if (isOther || page.isPrivate) epoch++
        return isOther
    }

    /**
     * How far the page is scrolled. [window]: how far the window is; null where it has nothing to scroll. The page then
     * scrolls in a box of its own, as a document does, and only it knows how far.
     */
    fun standsAt(window: Int?) = window ?: current?.scroll ?: 0

    /** [scroll]: where the page is seen to stand; the page itself says so only once it has come to rest. Null: no picture is to be taken now. */
    fun ask(scroll: Int, size: Size, hasBar: Boolean): Ticket? {
        val at = here ?: return null
        val entry = entries[at] ?: return null
        if (entry.isPrivate || size.width <= 0 || size.height <= 0) return null
        return Ticket(epoch, entry.key, at, scroll, size, hasBar)
    }

    /** The picture is there. False: it shows, or may show, something else by now, and is not kept. */
    fun take(ticket: Ticket, image: B): Boolean {
        val entry = entries[ticket.index]
        if (ticket.epoch != epoch || here != ticket.index || entry == null || entry.isPrivate) return false
        entry.shot = ticket.run { Shot(key, index, scroll, size, hasBar, image) }
        // The ones closest to where the person is are kept.
        entries.keys.filter { entries[it]?.shot != null }.sortedDescending().drop(MOST).forEach { entries[it]?.shot = null }
        return true
    }

    /** Of the page on the screen, which stands at [scroll]. */
    fun ofCurrent(size: Size, scroll: Int) = here?.let { entries[it] }?.fitting(size, scroll)

    fun before(size: Size): Before<B> {
        val entry = here?.let { entries[it - 1] } ?: return Before.Unknown
        if (entry.isPrivate) return Before.Private
        return entry.fitting(size)?.let { Before.Picture(it) } ?: Before.Unknown
    }

    private fun Entry<B>.fitting(size: Size, scroll: Int = this.scroll) = shot?.takeIf { it.size == size && near(it.scroll, scroll) }
    private fun near(a: Int, b: Int) = a - b in -1..1

    /** Drops every picture and all that is under way. Which entry is on the screen, and which are private, is still known. */
    fun drop() {
        epoch++
        entries.values.forEach { it.shot = null }
    }

    /** What the page said no longer holds either. */
    fun clear() {
        epoch++
        entries.clear()
        here = null
        scope = null
    }

    companion object {
        /** Some 25 MB on a phone. */
        const val MOST = 10
    }
}
