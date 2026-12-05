package app.thraize.nori.data.source

import app.thraize.nori.domain.SourceKind

/** A search typed with a leading source name: which source, and what's left to search for. */
data class ScopedQuery(val kind: SourceKind, val text: String)

private val SHORT = mapOf(
    SourceKind.MangaDex to listOf("md"),
    SourceKind.MangaPlus to listOf("mp"),
    SourceKind.Webtoon to listOf("wt"),
    SourceKind.MangaPill to listOf("pill", "pl"),
    SourceKind.WeebCentral to listOf("weeb", "wc"),
    SourceKind.Local to emptyList(), // never searched by name: it is not a source you can pick
    SourceKind.NHentai to listOf("nh"),
    SourceKind.OmegaScans to listOf("omega", "om"),
)

private val FULL = mapOf(
    SourceKind.MangaDex to listOf("mangadex"),
    SourceKind.MangaPlus to listOf("mangaplus", "manga plus"),
    SourceKind.Webtoon to listOf("webtoon", "webtoons"),
    SourceKind.MangaPill to listOf("mangapill"),
    SourceKind.WeebCentral to listOf("weebcentral", "weeb central"),
    SourceKind.Local to emptyList(),
    SourceKind.NHentai to listOf("nhentai"),
    SourceKind.OmegaScans to listOf("omegascans", "omega scans"),
)

private fun names(kind: SourceKind) = FULL.getValue(kind) + SHORT.getValue(kind)

/**
 * Reads a source name off the front of [raw] once it is fully typed, so it can become a chip:
 * - `@weeb berserk`, `@webtoon: tower`   (any name or short name after an @)
 * - `mangapill: berserk`, `pill:berserk` (any name or short name before a colon)
 * - `webtoon tower of god`               (a full name followed by a space; short names need @ or a colon, so ordinary words are left alone)
 * Returns null while nothing has been recognised, e.g. `webtoon` with no space yet.
 */
fun extractSourceToken(raw: String): ScopedQuery? {
    val text = raw.trimStart()
    val lower = text.lowercase()
    val all = SourceKind.entries.flatMap { kind -> names(kind).map { it to kind } }.sortedByDescending { it.first.length }

    if (lower.startsWith("@")) {
        for ((name, kind) in all) {
            val rest = lower.drop(1)
            if (rest.startsWith(name) && rest.length > name.length && rest[name.length] in " :") {
                return ScopedQuery(kind, text.drop(1 + name.length).trimStart(' ', ':'))
            }
        }
        return null
    }
    for ((name, kind) in all) {
        if (lower.startsWith("$name:")) return ScopedQuery(kind, text.drop(name.length + 1).trimStart())
    }
    for (kind in SourceKind.entries) {
        for (name in FULL.getValue(kind).sortedByDescending { it.length }) {
            if (lower.startsWith("$name ")) return ScopedQuery(kind, text.drop(name.length + 1).trimStart())
        }
    }
    return null
}
