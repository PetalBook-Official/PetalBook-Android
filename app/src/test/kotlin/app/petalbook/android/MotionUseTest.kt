package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * That what moves takes its time and curve from the table and from nowhere else. There is no Android here to run a view with, so
 * this reads the code; `MotionTest` holds what the table says.
 */
class MotionUseTest {
    private val enter = Curve(0.22, 1.0, 0.36, 1.0)
    private val move = Curve(0.32, 0.72, 0.0, 1.0)
    private val out = Curve(0.0, 0.0, 0.58, 1.0)

    private val sources = File("src/main/kotlin/app/petalbook/android").listFiles()!!.associate { it.name to it.readText() }

    private fun says(file: String, what: String) = assertTrue("$file: $what", Regex(what).containsMatchIn(sources.getValue(file)))

    private fun takes(vararg those: Pair<Moving, Timing>) = those.forEach { (moving, timing) ->
        assertEquals(moving.name, timing, moving.takes(true))
        assertNull("${moving.name} with animations off", moving.takes(false))
    }

    @Test fun theNotice() {
        takes(Moving.NOTICE_COMES to Timing(200, enter), Moving.NOTICE_GOES to Timing(150, out))
        says("Message.kt", """Presence\(Moving\.NOTICE_COMES, Moving\.NOTICE_GOES, Motion::animates""")
    }

    @Test fun theListOfDownloads() {
        takes(Moving.SHEET_COMES to Timing(320, move), Moving.SHEET_GOES to Timing(250, move), Moving.ROW to Timing(200, move))
        // The times of the sheet itself are the resources', which `MotionTest` holds against these.
        says("DownloadsSheet.kt", """setWindowAnimations\(if \(Moving\.SHEET_COMES\.takes\(Motion\.animates\(\)\) != null\) R\.style\.Sheet else R\.style\.Still\)""")
        says("DownloadsSheet.kt", """Moving\.ROW\.takes\(Motion\.animates\(\)\)""")
    }

    @Test fun newsMenu() {
        takes(Moving.MENU_COMES to Timing(320, move), Moving.MENU_GOES to Timing(200, out))
        says("ChoiceMenu.kt", """exitTransition = Moving\.MENU_GOES\.takes\(Motion\.animates\(\)\)""")
        says("ChoiceMenu.kt", """val timing = Moving\.MENU_COMES\.takes\(Motion\.animates\(\)\) \?: return""")
    }

    @Test fun theBar() {
        takes(Moving.BAR_COMES to Timing(320, move), Moving.BAR_GOES to Timing(250, move))
        says("BarMove.kt", """\(if \(shows\) Moving\.BAR_COMES else Moving\.BAR_GOES\)\.takes\(animates\)""")
        says("BottomBar.kt", """val timing = BarMove\.timing\(shown, Motion\.animates\(\)\)""")
    }

    @Test fun backOnceTheFingerLetsGo() {
        takes(Moving.BACK to Timing(200, enter), Moving.BACK_ASKS to Timing(150, enter), Moving.LIFT to Timing(150, out))
        says("BackMotion.kt", """val lets get\(\) = if \(this == LITTLE\) Moving\.BACK_ASKS else Moving\.BACK\b""")
        says("BackStage.kt", """run\(motion\.gone, motion\.lets\)""")
        says("BackStage.kt", """animate\(Moving\.LIFT,""")
        says("BackStage.kt", """val timing = moving\.takes\(Motion\.animates\(\)\)""")
    }

    @Test fun theChosenEntrysGround() {
        takes(Moving.PILL to Timing(200, move))
        says("BottomBar.kt", """val timing = Moving\.PILL\.takes\(Motion\.animates\(\)\)""")
    }

    @Test fun theFailedPage() {
        takes(Moving.FAILURE_COMES to Timing(150, out), Moving.FAILURE_GOES to Timing(150, out))
        says("Shell.kt", """Presence\(Moving\.FAILURE_COMES, Moving\.FAILURE_GOES, Motion::animates""")
    }

    @Test fun theTheme() {
        takes(Moving.THEME to Timing(200, out))
        says("Look.kt", """Moving\.THEME\.takes\(animates\)""")
        says("Shell.kt", """fade\.go\(to, .*isSeen && Motion\.animates\(\)\)""")
    }

    @Test fun theOtherPlace() {
        takes(Moving.PLACE to Timing(200, out))
        says("PlaceCover.kt", """val timing = Moving\.PLACE\.takes\(Motion\.animates\(\)\)""")
    }

    @Test fun theStartScreenAsItGoes() {
        assertEquals(Timing(250, Curve(0.4, 0.0, 0.2, 1.0)), Motion.START_LEAVES)
        says("StartScreen.kt", """val timing = Motion\.START_LEAVES\b""")
    }

    /** Nothing of a person who is gone may be seen going, also what was on its way out already. */
    @Test fun whatIsOfAPersonGoesWithoutMotion() {
        says("Message.kt", """fun forget\(\) \{ if \(isNamed\) drop\(\) \}""")
        says("Shell.kt", """OfPerson\.MESSAGE -> message\.forget\(\)""")
        says("Shell.kt", """OfPerson\.SHEET -> sheet\?\.close\(atOnce = true\)""")
        says("Shell.kt", """OfPerson\.MENU -> \{\s+dropMenu\(\)""")
    }

    @Test fun noTimeAndNoCurveStandsAnywhereElse() {
        // Whatever sets one, by a property or by a call, says where it has it from.
        val sets = Regex("""(?:\bduration =|\binterpolator =|\.setDuration\(|\.setInterpolator\()\s*([\w.]+(?:\(\))?)""")
        val found = sources.flatMap { (file, code) -> sets.findAll(code).map { "$file: ${it.groupValues[1]}" } }
        assertTrue(found.isNotEmpty())
        val table = Regex(""".*: (timing|it)\.(time|interpolator\(\))""")
        assertEquals(emptyList<String>(), found.filterNot(table::matches))
        // Nor in a resource beside the sheet's two and their curve, and that of the start's mark.
        fun those(folder: String) = File("src/main/res").listFiles()!!.filter { it.name.startsWith(folder) }.flatMap { it.list()!!.toList() }.sorted()
        assertEquals(listOf("sheet_comes.xml", "sheet_goes.xml"), those("anim"))
        assertEquals(listOf("ease_move.xml", "start_curve.xml"), those("interpolator"))
        says("Motion.kt", """PathInterpolator\(x1\.toFloat\(\), y1\.toFloat\(\), x2\.toFloat\(\), y2\.toFloat\(\)\)""")
    }
}
