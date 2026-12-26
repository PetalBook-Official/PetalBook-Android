package app.petalbook.android

/**
 * What the window keeps of the person who is signed in, with the [fields] of [Shell] that hold it. A new field of `Shell` that
 * keeps something of theirs belongs here: `OfPersonTest` asks for a decision about each. [isOfPage]: it belongs to a question
 * of the page's, and goes only where the page goes as well. [waits]: where it is not known who is there it is hidden and not
 * taken away, as the same person may be back.
 */
enum class OfPerson(vararg val fields: String, val isOfPage: Boolean = false, val waits: Boolean = false) {
    /** The picture that lies over the page just now. */
    OVER_PAGE("stage", "gesture"),
    PICTURES("pictures", "camera"),
    /** The menu of an entry, what the page still waits for of it, and the field that is to follow. */
    MENU("menu", "lastMenu", "menuTurn", "fieldWait"),
    SHEET("sheet"),
    MESSAGE("message"),
    DOWNLOADS("downloads", "saidDownloads", "unsaid", waits = true),
    CHOICE("choosing", isOfPage = true),
}

/** When what goes. [shows]: who is there from now on, and whether nothing of theirs may be shown all the same. */
class Forgetting(private val shows: (who: Who?, isHidden: Boolean) -> Unit, private val forget: (OfPerson) -> Unit) {
    private var who: Who? = null
    private var isAtSignIn = false
    /** The page shows what needs no sign-in. */
    private var isSignedOutPage = false
    /** Who was there as the sign-in came up. */
    private var before: Who? = null
    private var shown: Who? = null
    private var said: Pair<Who?, Boolean>? = null

    /** The person has signed out, and the page goes too. */
    fun signedOut() = OfPerson.entries.forEach(forget)

    /** Somebody has signed in on the page that stays, and nobody can say whether it is the same person: they see nothing of the one before. */
    fun somebodyElse() = OfPerson.entries.filterNot { it.isOfPage }.forEach(forget)

    /** The app knows who is there, or, with null, that it does not. */
    fun isThere(who: Who?) {
        // The page has gone on already: somebody has signed in there, or the server has taken what it refused.
        if (!isSignedOutPage && who?.isRefused == false && (!isBefore(who) || this.who?.isRefused == true)) isAtSignIn = false
        this.who = who
        if (isAtSignIn && before == null) before = who
        show()
    }

    private fun isBefore(who: Who?) = who?.key != Who.NOBODY && who?.key == before?.key && who?.turn == before?.turn

    /**
     * The page is at [path]. Without a sign-in that says more than the app has heard so far: the server may have ended it. So the one before
     * is not back with a page that is open to all, nor with any other, as back may lead to, where the server has refused them or a sign-in is not finished.
     */
    fun isAt(path: String) {
        val wasAtSignIn = isAtSignIn
        isSignedOutPage = Route.isSignInPage(path) || Route.isOpenPage(path)
        isAtSignIn = Route.isSignInPage(path) || isAtSignIn && (who == null || isBefore(who) && (isSignedOutPage || who?.isRefused == true))
        if (isAtSignIn && !wasAtSignIn) before = who
        show()
    }

    private fun show() {
        val now = who.takeIf { !isAtSignIn }
        val isSame = now?.key == shown?.key
        shown = now
        val says = who to isAtSignIn
        if (says != said) shows(who, isAtSignIn)
        said = says
        if (!isSame) OfPerson.entries.filterNot { it.isOfPage || it.waits }.forEach(forget)
    }
}
