package app.petalbook.android.update

/** What Android reads in a package, or knows of the app that runs. [signers]: SHA-256 of each certificate. */
data class PackageSays(val name: String, val code: Long, val signers: Set<String>) {
    /** Whether a package that says this of itself may take the place of the [running] app, as [offer] has it. Android looks once more, but this is asked before it is ever given the file. */
    fun check(running: PackageSays, offer: Offer) {
        if (name != running.name) throw Refused("the package is of another app")
        if (code != offer.code) throw Refused("the package has another version than the list says")
        if (code <= running.code) throw Refused("the package is not newer than the app")
        if (signers.isEmpty() || signers != running.signers) throw Refused("the package is signed by somebody else")
    }
}
