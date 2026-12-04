package app.thraize.nori.data.remote

/*
 * Small helpers for sources that are read as HTML. Pure functions over text, shared by every
 * HTML-based source, so one fix to entity handling fixes all of them.
 */

private val TAGS = Regex("""<[^>]+>""")

/** Strips tags, decodes entities, collapses whitespace. */
internal fun cleanText(raw: String): String =
    decodeEntities(raw.replace(TAGS, "")).replace(Regex("""[ \t ]+"""), " ").lines().joinToString("\n") { it.trim() }.trim()

private val NAMED = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    "hellip" to "…", "ndash" to "–", "mdash" to "—", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
)

internal fun decodeEntities(text: String): String =
    Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""").replace(text) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") -> e.drop(2).toIntOrNull(16)?.let(::codePointToString)
            e.startsWith("#") -> e.drop(1).toIntOrNull()?.let(::codePointToString)
            else -> NAMED[e]
        } ?: m.value
    }

/** A Unicode code point as a string (surrogate pair above the basic plane); null for impossible values. Common code, so no JVM-only calls. */
private fun codePointToString(cp: Int): String? = when {
    cp < 0 || cp > 0x10FFFF || cp in 0xD800..0xDFFF -> null
    cp < 0x10000 -> cp.toChar().toString()
    else -> {
        val v = cp - 0x10000
        charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
    }
}
