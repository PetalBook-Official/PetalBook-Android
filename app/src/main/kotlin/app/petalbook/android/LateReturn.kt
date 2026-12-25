package app.petalbook.android

/**
 * What comes back from a provider when no sign-in is open any more: Android has ended the app meanwhile, or it is an old page of the
 * browser's. The app then comes to the front, and says so where nobody is signed in. Nothing of the address is kept, only that there
 * was one. All of it on the main thread.
 */
class LateReturn(private val origin: String) {
    private var isWaiting = false

    /** Whether [address] is one. Not while a sign-in is open: that goes on as if nothing had come. */
    fun comes(address: String, outside: Outside?, app: AppSignIn?): Boolean {
        if (outside?.isOpen == true || app?.isOpen == true || ProviderRequest.parts(origin, address) == null) return false
        isWaiting = true
        return true
    }

    /** Once, however many there were. */
    fun take() = isWaiting.also { isWaiting = false }
}
