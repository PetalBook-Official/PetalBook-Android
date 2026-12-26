package app.petalbook.android

import kotlin.math.roundToInt

/** The ten colors of one form of a palette, by the names of `theme.colors`: Core's docs/design/apps.md §7.2. */
interface Tones {
    /** The page's ground, its text and its quieter text, which is read on the bar too. */
    val ground: Int
    val text: Int
    val muted: Int
    /** The petal color, and what is written on it. */
    val accent: Int
    val onAccent: Int
    /** The bar at the bottom, the capsule of the entry that is open, and that entry's icon and name. */
    val bar: Int
    val chosen: Int
    val onChosen: Int
    /** A count. */
    val danger: Int
    val onDanger: Int
}

/** One form, the light or the dark one. Every color is opaque. */
data class Colors(
    override val ground: Int, override val text: Int, override val muted: Int, override val accent: Int, override val onAccent: Int,
    override val bar: Int, override val chosen: Int, override val onChosen: Int, override val danger: Int, override val onDanger: Int,
) : Tones {
    private val all get() = listOf(ground, text, muted, accent, onAccent, bar, chosen, onChosen, danger, onDanger)

    /** So far on the way [to] another: what the picture of the one shows as it fades out over the other. */
    fun toward(to: Colors, part: Float) = of(all.zip(to.all) { from, next -> mix(from, next, part) })

    /** As they are kept. */
    fun toKeep() = all.joinToString(" ") { Integer.toHexString(it and 0xFFFFFF).padStart(6, '0') }

    companion object {
        val names = listOf("ground", "text", "muted", "accent", "onAccent", "bar", "chosen", "onChosen", "danger", "onDanger")
        private val written = Regex("#[0-9a-f]{6}")

        fun of(colors: List<Int>) = Colors(colors[0], colors[1], colors[2], colors[3], colors[4], colors[5], colors[6], colors[7], colors[8], colors[9])

        /** These ten and nothing else, each written `#rrggbb` in small letters, as the contract has it. */
        fun read(said: Any?): Colors {
            val colors = (said as? Map<*, *>)?.takeIf { it.keys == names.toSet() } ?: throw Refusal.denied()
            return of(names.map { name -> (colors[name] as? String)?.takeIf(written::matches)?.let { opaque(it.substring(1).toInt(16)) } ?: throw Refusal.denied() })
        }

        fun opaque(color: Int) = 0xFF shl 24 or (color and 0xFFFFFF)

        /** [part] of the way from one color to another, each of red, green and blue by itself. */
        fun mix(from: Int, to: Int, part: Float): Int {
            fun one(shift: Int): Int { val start = from shr shift and 255; return (start + ((to shr shift and 255) - start) * part).roundToInt() shl shift }
            return opaque(one(16) or one(8) or one(0))
        }
    }
}

/** What the web says with `theme.colors`: both forms of the chosen palette, always together. */
data class Palette(val light: Colors, val dark: Colors) {
    fun of(isDark: Boolean) = if (isDark) dark else light

    /** To be kept on the device, and read again with [kept]. */
    fun toKeep() = "${light.toKeep()} ${dark.toKeep()}"

    companion object {
        /** Before the page has ever said one: Core's default palette (`web/src/lib/appColors.ts`, `DEFAULT`). */
        val DEFAULT = Palette(
            Colors(0xFFFFFFFF.toInt(), 0xFF0A0A0A.toInt(), 0xFF6B6B6B.toInt(), 0xFFBA1F5A.toInt(), 0xFFFAFAFA.toInt(), 0xFFF8F1F3.toInt(), 0xFFF7D5DF.toInt(), 0xFF8F0F3E.toInt(), 0xFFE7000B.toInt(), 0xFFFFFFFF.toInt()),
            Colors(0xFF0A0A0A.toInt(), 0xFFFAFAFA.toInt(), 0xFFA3A3A3.toInt(), 0xFFEF86A0.toInt(), 0xFF0A0A0A.toInt(), 0xFF1C1A1B.toInt(), 0xFF5A2436.toInt(), 0xFFFFD9E2.toInt(), 0xFFE7000B.toInt(), 0xFFFFFFFF.toInt()),
        )
        private val forms = setOf("light", "dark")
        private val keptColor = Regex("[0-9a-f]{6}")

        /** Checked as a whole: one thing that is not right, and nothing of it is taken. */
        fun read(payload: Map<String, Any?>): Palette {
            if (payload.keys != forms) throw Refusal.denied()
            return Palette(Colors.read(payload["light"]), Colors.read(payload["dark"]))
        }

        /** The one that was kept. Without one, or with one that is not whole, the default. */
        fun kept(text: String?): Palette {
            val colors = text?.split(" ")?.takeIf { it.size == 2 * Colors.names.size && it.all(keptColor::matches) }?.map { Colors.opaque(it.toInt(16)) } ?: return DEFAULT
            return Palette(Colors.of(colors.take(Colors.names.size)), Colors.of(colors.drop(Colors.names.size)))
        }
    }
}
