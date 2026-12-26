package app.petalbook.android

/**
 * What comes back from a provider when no sign-in is open any more: Android has ended the app meanwhile, or it is an old page of the
 * browser's. The app then comes to the front, and says so where nobody is signed in. Nothing of the address is kept, only that there
 * was one. All of it on the main thread.
 */
class LateReturn(private val origin: String, private val now: () -> Long) {
    private var came: Long? = null

    /** Whether [address] is one. Not while a sign-in is open: that goes on as if nothing had come. */
    fun comes(address: String, outside: Outside?, app: AppSignIn?): Boolean {
        if (outside?.isOpen == true || app?.isOpen == true || ProviderRequest.parts(origin, address) == null) return false
        came = now()
        return true
    }

    /** Once, however many there were. Not where the window came only long after: a web view that is too old has to be updated first. */
    fun take() = came?.let { now() - it < SOON }.also { came = null } == true

    companion object { const val SOON = 60_000L }
}

/** Tells [entered] of each sign-in, also of the first person ever and of the one who was here last, for whom nothing else is cleared. */
class Entering(private val hearer: AppSignIn.Hearer, private val entered: () -> Unit) : AppSignIn.Hearer by hearer {
    override fun changed(user: String?) {
        if (user != null) entered()
        hearer.changed(user)
    }
}
