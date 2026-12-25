package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** The app's times and curves against the table of Core's docs/design/motion.md. */
class MotionTest {
    private val enter = Curve(0.22, 1.0, 0.36, 1.0)
    private val move = Curve(0.32, 0.72, 0.0, 1.0)
    private val out = Curve(0.0, 0.0, 0.58, 1.0)

    @Test fun theTimesAndCurvesAreCores() {
        assertEquals(listOf(150L, 200L, 250L, 320L), listOf(Motion.FAST, Motion.BASE, Motion.SINK, Motion.RISE))
        assertEquals(listOf(enter, move, out), listOf(Motion.ENTER, Motion.MOVE, Motion.OUT))
    }

    @Test fun aNoticeRisesAndGoesSooner() {
        assertEquals(Timing(200, enter), Moving.NOTICE_COMES.takes(true))
        assertEquals(Timing(150, out), Moving.NOTICE_GOES.takes(true))
    }

    @Test fun theListOfDownloadsIsASheetAndItsRowsClose() {
        assertEquals(Timing(320, move), Moving.SHEET_COMES.takes(true))
        assertEquals(Timing(250, move), Moving.SHEET_GOES.takes(true))
        assertEquals(Timing(200, move), Moving.ROW.takes(true))
    }

    /** The system plays a window's animation from resources alone. */
    @Test fun theSheetsResourcesSayTheSame() {
        fun read(file: String) = File("src/main/res/$file").readText()
        fun of(file: String, name: String) = Regex("""$name="([^"]*)"""").find(read(file))!!.groupValues[1]
        fun curve(file: String) = listOf("X1", "Y1", "X2", "Y2").map { of(file, "android:control$it").toDouble() }.let { (a, b, c, d) -> Curve(a, b, c, d) }
        fun time(name: String) = Regex("""<integer name="$name">(\d+)</integer>""").find(read("values/motion.xml"))!!.groupValues[1].toLong()
        assertEquals(Motion.RISE, time("motion_rise"))
        assertEquals(Motion.SINK, time("motion_sink"))
        assertEquals(Motion.MOVE, curve("interpolator/ease_move.xml"))
        for ((file, time) in listOf("anim/sheet_comes.xml" to "motion_rise", "anim/sheet_goes.xml" to "motion_sink")) {
            assertEquals("@integer/$time", of(file, "android:duration"))
            assertEquals("@interpolator/ease_move", of(file, "android:interpolator"))
        }
    }

    @Test fun aMenuIsThatOfTheWebOnAPhone() {
        assertEquals(Timing(320, move), Moving.MENU_COMES.takes(true))
        assertEquals(Timing(200, out), Moving.MENU_GOES.takes(true))
        assertEquals(listOf(0.6f, 0.85f), listOf(Motion.MENU_FROM, Motion.MENU_TO))
    }

    @Test fun theChosenEntrysGroundChangesAsThePageFades() = assertEquals(Timing(200, move), Moving.PILL.takes(true))

    @Test fun theFailedPagesNoticeFades() {
        assertEquals(Timing(150, out), Moving.FAILURE_COMES.takes(true))
        assertEquals(Timing(150, out), Moving.FAILURE_GOES.takes(true))
    }

    @Test fun aThemeChangesOverAsInTheWeb() = assertEquals(Timing(200, out), Moving.THEME.takes(true))

    @Test fun withoutAnimationsNothingTakesTime() {
        for (moving in Moving.entries) assertNull(moving.name, moving.takes(false))
    }
}
