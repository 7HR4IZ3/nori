package app.thraize.nori.data

import app.thraize.nori.domain.Chapter

/**
 * Whether to save the next chapters now. Only once per chapter, only from halfway through it (you are clearly reading
 * it, not just looking), and, when asked, only on a connection that is not metered.
 */
fun shouldDownloadAhead(
    count: Int,
    wifiOnly: Boolean,
    metered: Boolean,
    localPage: Int,
    pagesInChapter: Int,
    alreadyQueued: Boolean,
): Boolean = count > 0 && !alreadyQueued && localPage >= pagesInChapter / 2 && !(wifiOnly && metered)

/** The [count] chapters after [currentId], oldest first ([ascending] is the whole list, oldest first). */
fun chaptersAfter(ascending: List<Chapter>, currentId: String, count: Int): List<Chapter> {
    val from = ascending.indexOfFirst { it.id == currentId }
    return if (from < 0) emptyList() else ascending.drop(from + 1).take(count)
}
