package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RowChangeTest {
    private data class Row(val id: Int, val state: String)
    private fun change(old: List<Row>, vararg wanted: Pair<Int, String>) = RowChange.of(old, wanted.toList(), { it.id to it.state }, { it }) { Row(it.first, it.second) }

    @Test fun rowsThatStayKeepTheirView() {
        val old = listOf(Row(2, "done"), Row(1, "running"))
        val new = change(old, 3 to "running", 2 to "done", 1 to "running")
        assertSame(old[0], new.rows[1])
        assertSame(old[1], new.rows[2])
        assertEquals(listOf(Row(3, "running")), new.come)
        assertEquals(emptyList<Row>(), new.gone)
    }

    @Test fun onlyTheRowsThatChangedComeAndGo() {
        val old = listOf(Row(3, "done"), Row(2, "failed"), Row(1, "running"))
        val new = change(old, 1 to "running")
        assertEquals(listOf(old[0], old[1]), new.gone)
        assertEquals(emptyList<Row>(), new.come)
        assertEquals(emptyList<Pair<Row, Row>>(), new.replaced)
    }

    @Test fun aDownloadThatEndsChangesInItsPlace() {
        val old = listOf(Row(1, "running"))
        val new = change(old, 1 to "done")
        assertEquals(listOf(old[0] to Row(1, "done")), new.replaced)
        assertEquals(emptyList<Row>(), new.come + new.gone)
    }

    @Test fun aRowThatLeavesKeepsItsPlaceUntilItIsGone() {
        val children = mutableListOf("c", "b", "a")
        RowChange.arrange(children, listOf("d", "c", "a"), { it == "b" }, { children.remove(it) }, { view, at -> children.add(at, view) })
        assertEquals(listOf("d", "c", "b", "a"), children)
    }

    @Test fun aRowThatMovedIsPutWhereItBelongs() {
        val children = mutableListOf("a", "b", "c")
        RowChange.arrange(children, listOf("c", "a", "b"), { false }, { children.remove(it) }, { view, at -> children.add(at, view) })
        assertEquals(listOf("c", "a", "b"), children)
    }
}
