package app.petalbook.android

/** One line of a menu that the page asks for: `menu.choose`, Core's docs/design/apps.md §7.6. [icon]: a name of Material Symbols. */
data class MenuChoice(val id: String, val label: String, val detail: String?, val icon: String?, val isEnabled: Boolean) {
    companion object {
        /** More are no menu any more: the page may show them as it likes. */
        const val MOST = 20
        /** No line shows more than that. */
        const val LONGEST = 200

        /** All of them or a refusal, as the page then draws them itself: none is left out unseen. */
        fun read(list: Any?): List<MenuChoice> {
            val all = (list as? List<*>)?.takeIf { it.size in 1..MOST } ?: throw Refusal.denied()
            return all.map(::one).also { if (it.distinctBy(MenuChoice::id).size < it.size) throw Refusal.denied() }
        }

        private fun one(said: Any?): MenuChoice {
            val one = said as? Map<*, *> ?: throw Refusal.denied()
            val disabled = one["disabled"] ?: false
            return MenuChoice(
                id = (one["id"] as? String)?.takeIf { it.length in 1..LONGEST } ?: throw Refusal.denied(),
                label = line(one["label"]) ?: throw Refusal.denied(),
                detail = line(one["detail"]),
                icon = (one["icon"] as? Map<*, *>)?.get("android") as? String,
                isEnabled = !(disabled as? Boolean ?: throw Refusal.denied()),
            )
        }

        private fun line(said: Any?): String? {
            val text = (said ?: return null) as? String ?: throw Refusal.denied()
            val cut = text.take(LONGEST * 2).replace(Regex("[\\s\\p{Cc}\u2028\u2029]+"), " ").trim().take(LONGEST)
            return cut.dropLastWhile(Char::isHighSurrogate).ifEmpty { null }
        }
    }
}

/** Sees to it that every call has exactly one answer, whatever becomes of the menu, and that a press and its menu stay together. */
class MenuTurn {
    private var answer: ((String?) -> Unit)? = null
    private var pressed: Long? = null
    private var hasFailed = false
    private var takenBack: Long? = null

    val isOpen get() = answer != null

    /** The page asks. A call that still waits is answered: nothing was chosen. */
    fun begins(answer: (String?) -> Unit) {
        pressed = null
        hasFailed = false
        val before = this.answer
        this.answer = answer
        before?.invoke(null)
    }

    /** Chosen, or gone without. */
    fun ends(id: String?) {
        val answer = answer ?: return
        this.answer = null
        answer(id)
    }

    /** The menu cannot be shown: the page draws its own from now on, and wants to hear every press. */
    fun failed() {
        pressed = null
        hasFailed = true
    }

    /**
     * An entry of the bar is pressed; [asks]: the page asks for a menu then. False: the page is not told, as it has not answered the press before
     * yet. It would take the second one for the wish to close, and the menu of the first would come up with nobody waiting for it.
     */
    fun presses(asks: Boolean, now: Long): Boolean {
        val before = pressed
        val waits = !hasFailed && before != null && now - before in 0 until WAITS
        if (asks && waits) return false
        takenBack = now.takeIf { !asks && waits }
        pressed = now.takeIf { asks }
        return true
    }

    /** False: another entry was pressed before the page could ask. It has gone on to that one and waits for no menu any more. */
    fun isWanted(now: Long): Boolean = (takenBack?.let { now - it in 0 until WAITS } != true).also { takenBack = null }

    /** Another document is there. */
    fun forget() {
        pressed = null
        takenBack = null
        hasFailed = false
        ends(null)
    }

    companion object {
        /** How long a page may take to ask for the menu, in milliseconds. */
        const val WAITS = 1500L
    }
}

/**
 * After a choice in the menu the page may enter a field, as after a press on something of its own. But the press was not the page's:
 * the web view brings up no keyboard for a page that nobody has touched. So the app does it, once for each choice, and only for a
 * field that the page enters soon after. Whatever the person does meanwhile ends it.
 */
class FieldWait {
    enum class Step { ASK, LOOK_AGAIN, END }

    private var since: Long? = null
    private var until: Long? = null
    private var wasUp = false

    fun chosen(now: Long) {
        forget()
        since = now
    }

    /** A touch, another document, the app is left. */
    fun forget() {
        since = null
        until = null
        wasUp = false
    }

    /** The page has entered a field. True: the keyboard belongs to it. */
    fun entered(now: Long): Boolean {
        val isSoon = since?.let { now - it in 0..LONGEST } == true
        forget()
        if (isSoon) until = now + ASKS
        return isSoon
    }

    /**
     * What to do now, asked every [LOOKS] milliseconds. One request is not enough: the web view may take the keyboard away again a
     * moment later, as it does when the field is not known to it yet. So it ends when the keyboard was up twice in a row.
     */
    fun step(now: Long, isUp: Boolean, isInField: Boolean): Step {
        val end = until ?: return Step.END
        if (now > end || isUp && wasUp) {
            forget()
            return Step.END
        }
        wasUp = isUp
        return if (!isUp && isInField) Step.ASK else Step.LOOK_AGAIN
    }

    companion object {
        /** For a page that is made on the server first. The script that watches the page has the same. */
        const val LONGEST = 5000L
        /** How long the keyboard is asked for, and how often, in milliseconds. */
        const val ASKS = 1500L
        const val LOOKS = 100L
    }
}

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int)

object MenuPlace {
    /** Past this an icon would be larger than what it stands beside. The same as in the web's own menus. */
    private const val MOST = 1.5f

    /** How much larger an icon is beside words of [text] pixels that have [plain] at the usual size of the system's text. */
    fun growth(text: Float, plain: Float) = (text / plain).coerceIn(1f, MOST)

    /** Over the entry from [from] to [to], whose bar begins at [top], inside what is [free]. [gap]: to the bar and to what is above; [side]: to the sides. */
    fun over(from: Int, to: Int, top: Int, free: Box, wide: Int, tall: Int, gap: Int, side: Int): Box {
        val room = free.left + side to free.right - side
        val width = wide.coerceIn(0, maxOf(0, room.second - room.first))
        val left = ((from + to - width) / 2).coerceIn(room.first, maxOf(room.first, room.second - width))
        val bottom = top - gap
        val height = tall.coerceIn(0, maxOf(0, bottom - free.top - gap))
        return Box(left, bottom - height, left + width, bottom)
    }
}
