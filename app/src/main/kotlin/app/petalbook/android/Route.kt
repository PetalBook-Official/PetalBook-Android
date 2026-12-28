package app.petalbook.android

/** Whose a path under the server's address is: Core's docs/design/apps.md §6.9. */
sealed interface Route {
    /** The server's: the web view sends the request itself, as the app is not given what a request carries. */
    data object Server : Route
    /** A file of the interface. */
    data class File(val name: String) : Route
    /** The engine's, of the spaces that are kept on this device: Core's docs/api.md, "Kept spaces on a phone". */
    data object Device : Route
    /** The same of the pages of this device that no account has, for the page of an account: Core's docs/api.md, "A phone without an account". */
    data object DeviceLocal : Route
    /** A file of what another app shared, which the app has: `/device/share/{id}/{n}`. */
    data class Shared(val id: String, val n: Int) : Route
    data object Nothing : Route

    companion object {
        /** [path] is decoded, so that "/%61pi" is "/api" here as it is on the server. */
        fun of(path: String): Route {
            val parts = path.split('/').filter { it.isNotEmpty() }
            return when {
                parts.any { it == "." || it == ".." } || '\\' in path || '\u0000' in path -> Nothing
                // The app's own, with credentials that the page never sees. However it is written: something on the way to the
                // server may not mind the case.
                parts.firstOrNull().equals("oauth", ignoreCase = true) || parts.size > 1 && parts[0].equals("api", ignoreCase = true) && parts[1].equals("app", ignoreCase = true) -> Nothing
                parts.firstOrNull() == "api" -> Server
                path.startsWith("/device/api/") && parts.size > 2 -> Device
                path.startsWith("$OF_LOCAL/") && parts.size > 3 -> DeviceLocal
                parts.firstOrNull() == "device" -> SHARED.matchEntire(path)?.destructured?.let { (id, n) -> Shared(id, n.toInt()) } ?: Nothing
                isPage(parts) -> File("index.html")
                else -> File(parts.joinToString("/"))
            }
        }

        const val OF_ENGINE = "/device/api"
        private val SHARED = Regex("/device/share/([a-z0-9-]{1,64})/(0|[1-9][0-9]?)")
        const val OF_LOCAL = "/device/local/api"

        /** What an account's page asks of the pages of this device, as their engine knows it. */
        fun ofLocal(path: String) = path.takeIf { it.startsWith("$OF_LOCAL/") }?.let { OF_ENGINE + it.removePrefix(OF_LOCAL) }

        /** The one thing that an account's page writes there: what was copied to the account. */
        fun isHandover(method: String, path: String) = method == "PUT" && Regex("$OF_LOCAL/handover/[A-Za-z0-9_-]{1,64}").matches(path)

        /** Whether the server or the engine has a file of a space there: a link to one, opened as a page, is saved instead. */
        fun isFile(path: String): Boolean {
            if (of(path) == Device) return isFile(path.removePrefix("/device"))
            val parts = path.split('/').filter { it.isNotEmpty() }
            val at = when (parts.getOrNull(1)) { "spaces" -> 3; "shared" -> 4; else -> return false }
            return of(path) == Server && parts.size > at + 1 && parts[at] == "files"
        }

        /**
         * What the page asks for in a sign-in: what makes a session, and what one that is not finished still reaches (Core's
         * docs/api.md, "The sign-in of an app"). Only these go with its secret, and of no other write the app is handed the body.
         */
        fun isSignIn(method: String, path: String) = path in signIns[method].orEmpty()

        /** What makes a session: the same as Core's `MAKES_SESSION`. */
        val makesSession = setOf("/api/setup", "/api/login", "/api/register/confirm", "/api/invites/accept", "/api/auth/passkey/finish", "/api/auth/email/finish", "/api/auth/email/signup")

        val signIns = mapOf(
            "GET" to setOf("/api/session", "/api/meta", "/api/auth/providers", "/api/account", "/api/account/passkeys", "/api/session/reverify"),
            "POST" to makesSession + setOf(
                "/api/account/terms", "/api/account/password", "/api/account/passkeys/begin", "/api/account/passkeys/finish", "/api/logout",
                // Who takes long to choose a new password is asked who they are.
                "/api/session/reverify/password", "/api/session/reverify/email/begin", "/api/session/reverify/email/finish",
                "/api/session/reverify/passkey/begin", "/api/session/reverify/passkey/finish", "/api/session/reverify/signin/start",
            ),
        )

        private fun first(path: String) = path.split('/').firstOrNull { it.isNotEmpty() }

        /** Where the interface has somebody sign in, or make or get back an account: whoever that is. */
        fun isSignInPage(path: String) = first(path) in setOf("login", "setup", "invite", "register", "verify-email", "forgot", "reset-password")

        /** What the interface shows also without a sign-in, so that nobody has signed in only because it is there. With the ones above: `OUTSIDE` of Core's `orgAddress`. */
        fun isOpenPage(path: String) = first(path) in setOf("rules", "report", "l", "as") || first(path) == "shared" && path.count { it == '/' } > 1

        /** Whether the interface draws a page there. */
        fun isInterface(path: String) = of(path) == File("index.html")

        // As Core's own server does it (client/webui): the names of spaces, folders, tags and pages may have a dot.
        private fun isPage(parts: List<String>) = parts.isEmpty() || parts[0] in setOf("s", "f", "t", "p") || '.' !in parts.last()

        /** Whether what comes back would be shown as a page or in a frame, by what the web view says of the request. */
        fun isShown(mainFrame: Boolean, headers: Map<String, String>): Boolean {
            fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
            return mainFrame || header("Accept")?.startsWith("text/html") == true ||
                header("Sec-Fetch-Dest") in setOf("document", "iframe", "frame", "embed", "object")
        }

        fun type(name: String) = when (name.substringAfterLast('.', "")) {
            "html" -> "text/html"
            "js", "mjs" -> "text/javascript"
            "css" -> "text/css"
            "txt" -> "text/plain"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "ico" -> "image/x-icon"
            "woff2" -> "font/woff2"
            "webmanifest" -> "application/manifest+json"
            "json", "map" -> "application/json"
            "wasm" -> "application/wasm"
            else -> "application/octet-stream"
        }
    }
}
