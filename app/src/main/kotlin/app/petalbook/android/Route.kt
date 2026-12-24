package app.petalbook.android

/** Whose a path under the server's address is: Core's docs/design/apps.md §6.9. */
sealed interface Route {
    /** The server's: the web view sends the request itself, as the app is not given what a request carries. */
    data object Server : Route
    /** A file of the interface. */
    data class File(val name: String) : Route
    data object Nothing : Route

    companion object {
        /** [path] is decoded, so that "/%61pi" is "/api" here as it is on the server. */
        fun of(path: String): Route {
            val parts = path.split('/').filter { it.isNotEmpty() }
            return when {
                parts.any { it == "." || it == ".." } || '\\' in path || '\u0000' in path -> Nothing
                parts.firstOrNull() == "api" -> Server
                // The engine's, which a phone does not have.
                parts.firstOrNull() == "device" -> Nothing
                isPage(parts) -> File("index.html")
                else -> File(parts.joinToString("/"))
            }
        }

        /** Whether the server has a file of a space there: a link to one, opened as a page, is saved instead. */
        fun isFile(path: String): Boolean {
            val parts = path.split('/').filter { it.isNotEmpty() }
            val at = when (parts.getOrNull(1)) { "spaces" -> 3; "shared" -> 4; else -> return false }
            return of(path) == Server && parts.size > at + 1 && parts[at] == "files"
        }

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
