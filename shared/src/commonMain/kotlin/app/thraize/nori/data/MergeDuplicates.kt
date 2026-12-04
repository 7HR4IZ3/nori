package app.thraize.nori.data

import app.thraize.nori.data.remote.normalizeTitle
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.source

/**
 * One card per series: titles with the same name from different sources collapse into the first one in the
 * list (so the list's own ranking decides which source opens), which remembers the others in [Manga.alsoOn].
 * Merging again keeps what earlier merges learned, so paged lists can be merged as they grow.
 */
fun List<Manga>.mergeDuplicates(): List<Manga> {
    val byTitle = LinkedHashMap<String, Manga>()
    for (m in this) {
        val key = normalizeTitle(m.title).ifEmpty { m.id }
        val first = byTitle[key]
        if (first == null) {
            byTitle[key] = m.copy(alsoOn = m.alsoOn.filter { it != m.source }.distinct())
        } else if (first.id != m.id) {
            val others = (first.alsoOn + m.source + m.alsoOn).filter { it != first.source }.distinct()
            byTitle[key] = first.copy(alsoOn = others)
        }
    }
    return byTitle.values.toList()
}
