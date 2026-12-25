package app.petalbook.android

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/** The motion is drawn by the system out of a resource: here that is held against Core's docs/design/apps.md §7.10. */
class StartMotionTest {
    private fun read(name: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$name")).documentElement
    private fun Element.all(tag: String) = getElementsByTagName(tag).run { (0 until length).map { item(it) as Element } }
    private fun Element.of(name: String) = getAttribute("android:$name")
    private val motion = read("drawable/start_motion.xml")
    private val whole = read("drawable/start_mark.xml")

    private data class Move(val from: Float, val to: Float, val begins: Int, val takes: Int, val curve: String)
    private fun moves(target: String) = motion.all("target").filter { it.of("name") == target }.flatMap { it.all("objectAnimator") }
        .associate { it.of("propertyName") to Move(it.of("valueFrom").toFloat(), it.of("valueTo").toFloat(), it.of("startOffset").toInt(), it.of("duration").toInt(), it.of("interpolator")) }
    private val curve = "@interpolator/start_curve"

    @Test fun theBudGrowsFromItsFoot() {
        val grows = Move(0.35f, 1f, 100, 450, curve)
        assertEquals(mapOf("scaleX" to grows, "scaleY" to grows), moves("bud"))
        for (part in listOf("budLight", "budDark")) assertEquals(mapOf("fillAlpha" to Move(0f, 1f, 100, 450, curve)), moves(part))
        val bud = motion.all("group").single { it.of("name") == "bud" }
        assertEquals("16" to "20", bud.of("pivotX") to bud.of("pivotY"))
    }

    @Test fun theLeavesUnfoldFromTheirCommonFoot() {
        val grows = Move(0.2f, 1f, 280, 450, curve)
        // Inward is with the clock for the left one.
        for ((name, angle) in listOf("left" to 48f, "right" to -48f)) {
            assertEquals(mapOf("rotation" to Move(angle, 0f, 280, 450, curve), "scaleX" to grows, "scaleY" to grows), moves(name))
            val leaf = motion.all("group").single { it.of("name") == name }
            assertEquals("16" to "24", leaf.of("pivotX") to leaf.of("pivotY"))
        }
    }

    @Test fun theCurve() {
        val curve = read("interpolator/start_curve.xml")
        assertEquals(listOf(".22", "1", ".36", "1").map { it.toFloat() }, listOf("controlX1", "controlY1", "controlX2", "controlY2").map { curve.of(it).toFloat() })
    }

    /** The first picture is the one that the motion begins with, or something would jump as it begins. */
    @Test fun itStandsAsItBegins() {
        for (target in motion.all("target")) {
            val name = target.of("name")
            val part = (motion.all("group") + motion.all("path")).single { it.of("name") == name }
            for ((property, move) in moves(name)) assertEquals("$name $property", move.from, part.of(property).toFloat())
        }
        // And nothing of it is seen: the system's own screen has no mark.
        for (part in motion.all("path")) assertEquals(0f, part.of("fillAlpha").toFloat())
    }

    /** What it ends as is the mark that is there at once where the system's animations are off. */
    @Test fun itEndsAsTheWholeMark() {
        val rest = mapOf("rotation" to 0f, "scaleX" to 1f, "scaleY" to 1f, "fillAlpha" to 1f)
        for (target in motion.all("target")) for ((property, move) in moves(target.of("name"))) assertEquals(rest[property], move.to)
        fun parts(root: Element) = root.all("path").map { it.of("pathData") to it.of("fillColor") }
        assertEquals(parts(whole), parts(motion))
        fun mark(root: Element) = root.all("group").first().run { listOf("pivotX", "pivotY", "scaleX", "scaleY", "translateX", "translateY").map { name -> of(name) } }
        assertEquals(mark(whole), mark(motion))
    }
}
