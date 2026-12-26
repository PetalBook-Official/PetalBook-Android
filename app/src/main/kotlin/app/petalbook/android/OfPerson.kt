package app.petalbook.android

/**
 * What the window keeps of the person who is signed in, with the [fields] of [Shell] that hold it. A new field of `Shell` that
 * keeps something of theirs belongs here: `OfPersonTest` asks for a decision about each. [isOfPage]: it belongs to a question
 * of the page's, and goes only where the page goes as well.
 */
enum class OfPerson(vararg val fields: String, val isOfPage: Boolean = false) {
    /** The picture that lies over the page just now. */
    OVER_PAGE("stage", "gesture"),
    PICTURES("pictures", "camera"),
    /** The menu of an entry, what the page still waits for of it, and the field that is to follow. */
    MENU("menu", "lastMenu", "menuTurn", "fieldWait"),
    SHEET("sheet"),
    MESSAGE("message"),
    DOWNLOADS("downloads", "saidDownloads", "unsaid"),
    CHOICE("choosing", isOfPage = true),
}

/** When what goes. */
class Forgetting(private val forget: (OfPerson) -> Unit) {
    /** The person has signed out, and the page goes too. */
    fun signedOut() = OfPerson.entries.forEach(forget)

    /** Somebody else has signed in on the page that stays: they see nothing of the one before. */
    fun somebodyElse() = OfPerson.entries.filterNot { it.isOfPage }.forEach(forget)
}
