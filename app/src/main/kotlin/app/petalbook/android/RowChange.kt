package app.petalbook.android

/**
 * What becomes of a list's rows. [rows]: those of the new list, where a row that stays is the one it was. [come] and [gone]:
 * of what was not there before, and is there no longer. [replaced]: the same one in another state, which needs another row.
 */
class RowChange<R> private constructor(val rows: List<R>, val come: List<R>, val gone: List<R>, val replaced: List<Pair<R, R>>) {
    companion object {
        /** A key: which one it is, and in what state. */
        fun <R, W> of(old: List<R>, wanted: List<W>, key: (R) -> Pair<Int, Any>, wantedKey: (W) -> Pair<Int, Any>, make: (W) -> R): RowChange<R> {
            val before = old.associateBy { key(it).first }
            val come = mutableListOf<R>()
            val replaced = mutableListOf<Pair<R, R>>()
            val rows = wanted.map { one ->
                val was = before[wantedKey(one).first]
                if (was != null && key(was) == wantedKey(one)) was
                else make(one).also { if (was == null) come += it else replaced += was to it }
            }
            val ids = wanted.map { wantedKey(it).first }.toSet()
            return RowChange(rows, come, old.filter { key(it).first !in ids }, replaced)
        }

        /** Brings [children] into the order of [wanted]. Those on their way out keep their places, and are not counted. */
        fun <V> arrange(children: List<V>, wanted: List<V>, isLeaving: (V) -> Boolean, remove: (V) -> Unit, add: (V, Int) -> Unit) {
            var at = 0
            for (view in wanted) {
                while (at < children.size && isLeaving(children[at])) at++
                if (children.getOrNull(at) !== view) {
                    if (view in children) remove(view)
                    add(view, at)
                }
                at++
            }
        }
    }
}
