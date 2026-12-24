package app.petalbook.android

/** The name a file is saved under. It comes from the server or the page, and in the end from whoever made the file. */
object FileName {
    /** [disposition]: the answer's header `Content-Disposition`. [wished]: the link's `download`. [path]: of the address, decoded. */
    fun of(disposition: String?, wished: String?, path: String?): String =
        listOf(fromHeader(disposition), wished, path?.substringAfterLast('/')).firstNotNullOfOrNull { it?.let(::clean) } ?: "download"

    /** One name and no path, that shows what it is. Null: nothing is left of it. */
    fun clean(name: String): String? {
        val kept = buildString {
            for (c in name.substringAfterLast('/').substringAfterLast('\\')) when {
                // A mark that turns the writing round makes "gpj.exe" of what reads "exe.jpg"; the others cannot be seen.
                c.isISOControl() || c.category == CharCategory.FORMAT || c.category == CharCategory.LINE_SEPARATOR || c.category == CharCategory.PARAGRAPH_SEPARATOR -> {}
                c in "<>:\"|?*" -> append('_')
                else -> append(c)
            }
        }.trim().trimStart('.').trimEnd('.', ' ')
        return shorten(kept).ifEmpty { null }
    }

    /** With a number of its own before the ending. */
    fun numbered(name: String, number: Long): String {
        val ending = endingOf(name)
        return shorten(name.removeSuffix(ending), " $number$ending")
    }

    /** A file system counts bytes, and a letter in Chinese has three. The ending stays, as it says what the file is. */
    private fun shorten(name: String): String {
        if (name.encodeToByteArray().size <= MOST) return name
        val ending = endingOf(name)
        return shorten(name.removeSuffix(ending), ending)
    }

    private fun endingOf(name: String) = name.substringAfterLast('.', "").let { if (it.isEmpty() || it.length > 10) "" else ".$it" }

    private fun shorten(start: String, ending: String): String {
        var stem = start
        while ((stem + ending).encodeToByteArray().size > MOST) stem = stem.dropLast(if (stem.last().isLowSurrogate()) 2 else 1)
        return stem.trimEnd() + ending
    }

    /** `filename*` before `filename`, which can only be ASCII. */
    private fun fromHeader(header: String?): String? {
        if (header == null) return null
        val parts = Regex(""";\s*(filename\*?)\s*=\s*("(?:[^"\\]|\\.)*"|[^;]*)""", RegexOption.IGNORE_CASE).findAll(header).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
        val long = parts["filename*"]?.trim('"')?.split('\'', limit = 3)?.takeIf { it.size == 3 && it[0].equals("utf-8", ignoreCase = true) }?.let { decoded(it[2]) }
        return long ?: parts["filename"]?.let { if (it.startsWith('"')) it.removeSurrounding("\"").replace(Regex("""\\(.)"""), "$1") else it }
    }

    private fun decoded(text: String): String? {
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            if (text[i] != '%') bytes.write(text[i++].toString().encodeToByteArray())
            else {
                bytes.write(text.drop(i + 1).take(2).takeIf { it.length == 2 }?.toIntOrNull(16) ?: return null)
                i += 3
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    private const val MOST = 200
}
