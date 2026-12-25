package app.petalbook.android

/** The colors of what the app draws itself: from Core's `web/src/index.css`, without a palette, but for the bar's. */
class Look private constructor(val brand: Int, val text: Int, val muted: Int, val onBrand: Int, val bar: Bar) {
    /** Of the bar at the bottom: Material's roles in our pink. [chosen]: the icon in the [pill] and the name under it. */
    data class Bar(val ground: Int, val pill: Int, val chosen: Int, val muted: Int, val count: Int, val onCount: Int)

    companion object {
        private val light = Look(0xFFBA1F5A.toInt(), 0xFF0A0A0A.toInt(), 0xFF737373.toInt(), 0xFFFFFFFF.toInt(),
            Bar(0xFFF8F1F3.toInt(), 0xFFF7D5DF.toInt(), 0xFF8F0F3E.toInt(), 0xFF6B6B6B.toInt(), 0xFFE7000B.toInt(), 0xFFFFFFFF.toInt()))
        private val dark = Look(0xFFEE86A0.toInt(), 0xFFFAFAFA.toInt(), 0xFFA1A1A1.toInt(), 0xFF0A0A0A.toInt(),
            Bar(0xFF1C1A1B.toInt(), 0xFF5A2436.toInt(), 0xFFFFD9E2.toInt(), 0xFFA3A3A3.toInt(), 0xFFE7000B.toInt(), 0xFFFFFFFF.toInt()))
        fun of(isDark: Boolean) = if (isDark) dark else light
    }
}
