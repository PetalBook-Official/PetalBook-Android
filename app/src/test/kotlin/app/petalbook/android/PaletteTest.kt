package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Test

class PaletteTest {
    /** A palette as the page sends it. The values are for this test alone. */
    private val nordLight = mapOf(
        "ground" to "#eceff4", "text" to "#2e3440", "muted" to "#4c566a", "accent" to "#5e81ac", "onAccent" to "#ffffff",
        "bar" to "#e3e8ef", "chosen" to "#ced8e4", "onChosen" to "#3f5a7c", "danger" to "#bf616a", "onDanger" to "#ffffff",
    )
    private val nordDark = mapOf(
        "ground" to "#2e3440", "text" to "#eceff4", "muted" to "#aab4c5", "accent" to "#88c0d0", "onAccent" to "#2e3440",
        "bar" to "#343b49", "chosen" to "#4c606f", "onChosen" to "#b8dce6", "danger" to "#bf616a", "onDanger" to "#ffffff",
    )
    private val nord = mapOf<String, Any?>("light" to nordLight, "dark" to nordDark)
    private fun refused(payload: Map<String, Any?>) = (runCatching { Palette.read(payload) }.exceptionOrNull() as? Refusal)?.code

    @Test fun bothFormsAreReadByTheirNames() {
        val read = Palette.read(nord)
        assertEquals(0xFFECEFF4.toInt(), read.light.ground)
        assertEquals(0xFF5E81AC.toInt(), read.light.accent)
        assertEquals(0xFF3F5A7C.toInt(), read.light.onChosen)
        assertEquals(0xFF2E3440.toInt(), read.dark.ground)
        assertEquals(0xFFBF616A.toInt(), read.dark.danger)
        assertEquals(read.dark, read.of(isDark = true))
        assertEquals(read.light, read.of(isDark = false))
        // Large letters are the same color.
        assertEquals(read, Palette.read(nord + ("light" to nordLight + ("ground" to "#ECEFF4"))))
    }

    @Test fun aFormIsMissingOrThereIsAThird() {
        assertEquals("denied", refused(emptyMap()))
        assertEquals("denied", refused(mapOf("light" to nordLight)))
        assertEquals("denied", refused(mapOf("dark" to nordDark)))
        assertEquals("denied", refused(nord + ("sepia" to nordLight)))
        assertEquals("denied", refused(nord + ("mode" to "dark")))
    }

    @Test fun aFormIsNoSetOfColors() {
        for (wrong in listOf(null, "#eceff4", 1, true, listOf("#eceff4"), emptyMap<String, Any?>())) {
            assertEquals("$wrong", "denied", refused(nord + ("light" to wrong)))
            assertEquals("$wrong", "denied", refused(nord + ("dark" to wrong)))
        }
    }

    @Test fun aColorIsMissingOrThereIsOneMore() {
        for (name in Colors.names) {
            assertEquals(name, "denied", refused(nord + ("light" to nordLight - name)))
            assertEquals(name, "denied", refused(nord + ("dark" to nordDark - name)))
        }
        assertEquals("denied", refused(nord + ("dark" to nordDark + ("border" to "#000000"))))
        // Under another name it is one more and one missing.
        assertEquals("denied", refused(nord + ("light" to nordLight - "onAccent" + ("onaccent" to "#ffffff"))))
    }

    @Test fun aColorIsNotWrittenAsSixDigits() {
        val wrong = listOf(
            null, 0xECEFF4, 1.5, true, listOf("#eceff4"), "", "#", "eceff4", "#eceff", "#eceff4a", "#eceff4ff", "#fff", "#gggggg", " #eceff4", "#eceff4 ", "#eceff4\n",
            "rgb(236, 239, 244)", "oklch(0.95 0.01 250)", "white", "transparent", "var(--background)", "0xeceff4", "#ece ff4", "＃eceff4", "#ecef٤4",
        )
        for (name in Colors.names) for (value in wrong) {
            assertEquals("$name $value", "denied", refused(nord + ("light" to nordLight + (name to value))))
            assertEquals("$name $value", "denied", refused(nord + ("dark" to nordDark + (name to value))))
        }
    }

    /**
     * What `Look.kt` had written in it before the page said its colors. Core's default palette is the same but for four places,
     * none of them on the bar: the quieter text beside the bar was #737373 and #a1a1a1 and is now the bar's own, which is a
     * little stronger; a filled button's text in the light form was #ffffff; and the dark petal color was #ee86a0.
     */
    @Test fun theDefaultIsWhatTheAppHadWrittenInIt() {
        for (isDark in listOf(false, true)) {
            val before = Look.of(isDark)
            val now = Palette.DEFAULT.of(isDark)
            assertEquals(Ground.plain(isDark).color, now.ground)
            assertEquals(before.text, now.text)
            assertEquals(before.bar.muted, now.muted)
            assertEquals(before.bar.ground, now.bar)
            assertEquals(before.bar.pill, now.chosen)
            assertEquals(before.bar.chosen, now.onChosen)
            assertEquals(before.bar.count, now.danger)
            assertEquals(before.bar.onCount, now.onDanger)
        }
        assertEquals(Look.of(false).brand, Palette.DEFAULT.light.accent)
        assertEquals(Look.of(true).onBrand, Palette.DEFAULT.dark.onAccent)
        // The four places.
        assertEquals(listOf(0xFF737373.toInt(), 0xFF6B6B6B.toInt()), listOf(Look.of(false).muted, Palette.DEFAULT.light.muted))
        assertEquals(listOf(0xFFA1A1A1.toInt(), 0xFFA3A3A3.toInt()), listOf(Look.of(true).muted, Palette.DEFAULT.dark.muted))
        assertEquals(listOf(0xFFFFFFFF.toInt(), 0xFFFAFAFA.toInt()), listOf(Look.of(false).onBrand, Palette.DEFAULT.light.onAccent))
        assertEquals(listOf(0xFFEE86A0.toInt(), 0xFFEF86A0.toInt()), listOf(Look.of(true).brand, Palette.DEFAULT.dark.accent))
    }

    @Test fun whatWasKeptIsThereAtTheNextStart() {
        val read = Palette.read(nord)
        assertEquals(read, Palette.kept(read.text()))
        assertEquals(Palette.DEFAULT, Palette.kept(Palette.DEFAULT.text()))
    }

    @Test fun withNothingKeptOrSomethingThatIsNotWholeItIsTheDefault() {
        val kept = Palette.read(nord).text()
        for (wrong in listOf(null, "", " ", kept.dropLast(1), kept.drop(7), "$kept 000000", kept.replace("eceff4", "ECEFF4"), kept.replace("eceff4", "#eceff"), kept.replace(" ", ","), "{\"light\":{}}"))
            assertEquals("$wrong", Palette.DEFAULT, Palette.kept(wrong))
    }

    @Test fun onTheWayFromOneToAnotherEachColorGoesStraight() {
        val from = Palette.DEFAULT.light
        val to = Palette.read(nord).light
        assertEquals(from, from.toward(to, 0f))
        assertEquals(to, from.toward(to, 1f))
        // #ffffff to #eceff4, and #ba1f5a to #5e81ac.
        assertEquals(0xFFF6F7FA.toInt(), from.toward(to, 0.5f).ground)
        assertEquals(0xFF8C5083.toInt(), from.toward(to, 0.5f).accent)
        assertEquals(0xFF000000.toInt(), Colors.mix(0xFF000000.toInt(), 0xFF000000.toInt(), 0.3f))
    }
}
