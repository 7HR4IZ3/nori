package app.thraize.nori.data

private val PLAIN_NUMBER = Regex("""\d+(\.\d+)?""")

/**
 * The whole-number chapter a chapter belongs to when "merge chapters" is on: "21", "21.0" and "21.5" are all "21".
 * Unnumbered chapters (specials, oneshots) and odd labels have no base, so they are never merged into anything.
 */
fun chapterBase(number: String?): String? =
    number?.trim()?.takeIf { PLAIN_NUMBER.matches(it) }?.substringBefore('.')?.trimStart('0')?.ifEmpty { "0" }
