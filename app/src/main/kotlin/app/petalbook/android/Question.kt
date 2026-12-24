package app.petalbook.android

/** What the page asks with `alert`, `confirm` or `prompt`. */
data class Question(val kind: Kind, val text: String, /** What stands in the field. */ val typed: String = "") {
    enum class Kind { ALERT, CONFIRM, PROMPT }

    val canRefuse get() = kind != Kind.ALERT
    val hasField get() = kind == Kind.PROMPT
}

/** The one answer to a question. The page stands still until it has it, and takes no second. */
class Reply(private val yes: (String) -> Unit, private val no: () -> Unit) {
    private var isGiven = false

    fun yes(typed: String) = once { yes.invoke(typed) }
    fun no() = once(no)

    private fun once(give: () -> Unit) {
        if (isGiven) return
        isGiven = true
        give()
    }
}
