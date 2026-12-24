package app.petalbook.android

/** The colors of what the app draws itself, from Core's `web/src/index.css`: as the web's own bar has them, without a palette. */
class Look private constructor(val brand: Int, val text: Int, val muted: Int, val line: Int, val count: Int, val onBrand: Int, val card: Int) {
    companion object {
        private val light = Look(0xFFBA1F5A.toInt(), 0xFF0A0A0A.toInt(), 0xFF737373.toInt(), 0xFFE5E5E5.toInt(), 0xFFE7000B.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt())
        private val dark = Look(0xFFEE86A0.toInt(), 0xFFFAFAFA.toInt(), 0xFFA1A1A1.toInt(), 0x1AFFFFFF, 0xFFFF6467.toInt(), 0xFF0A0A0A.toInt(), 0xFF171717.toInt())
        fun of(isDark: Boolean) = if (isDark) dark else light
    }
}
