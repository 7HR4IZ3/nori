package app.thraize.nori.feature.reader

/**
 * One "view" of the reader: a single page, or two pages shown together.
 *
 * Page indices are 0-based into the chapter's pages.
 * [first] is always the page read first; [second] (if any) is read right after it.
 */
data class Spread(val first: Int, val second: Int?)

/** A page position inside a spread, in the reader's own frame (see [ownSlots]). */
data class Slots(val left: Int?, val right: Int?)

/**
 * Groups pages into spreads. There is no end card: pulling past the last page goes on to the next chapter.
 *
 * - Single: one page per spread.
 * - Double + [coverAlone]: page 1 alone, then (2,3), (4,5)... like a printed book.
 * - Double + !coverAlone: (1,2), (3,4)...
 * An odd leftover page stays alone.
 *
 * [widePages] lists pages that are themselves a two-page scan. They always get a spread to
 * themselves, so a wide page is never paired with half of another page next to it.
 */
fun buildSpreads(
    total: Int,
    double: Boolean,
    coverAlone: Boolean,
    widePages: Set<Int> = emptySet(),
    /**
     * Where each chapter begins, when several flow together (continuous reading). Pairing and the lone cover restart at
     * every chapter, so a chapter's last page is never paired with the next chapter's first.
     */
    chapterStarts: List<Int> = emptyList(),
): List<Spread> {
    if (chapterStarts.size > 1 && total > 0) {
        return (chapterStarts + total).zipWithNext().flatMap { (from, to) ->
            buildSpreads(to - from, double, coverAlone, widePages.filter { it in from until to }.mapTo(HashSet()) { it - from })
                .map { Spread(it.first + from, it.second?.plus(from)) }
        }
    }
    if (total <= 0) return listOf(Spread(0, null))
    val spreads = mutableListOf<Spread>()
    if (!double) {
        for (i in 0 until total) spreads += Spread(i, null)
    } else {
        var i = 0
        if (coverAlone) {
            spreads += Spread(0, null)
            i = 1
        }
        while (i < total) {
            spreads += when {
                i in widePages -> Spread(i, null)
                i + 1 < total && (i + 1) !in widePages -> Spread(i, i + 1)
                else -> Spread(i, null)
            }
            i += if (spreads.last().second == null) 1 else 2
        }
    }
    return spreads
}

/**
 * Whether a page is too tall to be shown whole in its slot, and so fills the width and scrolls instead ([pageAspect] and
 * [slotAspect] are height / width). A computer window is wide enough to call every ordinary page tall, so there only a
 * real webtoon strip counts.
 */
fun scrollsInSlot(pageAspect: Float, slotAspect: Float, desktop: Boolean): Boolean {
    val limit = slotAspect * 1.7f
    return pageAspect > if (desktop) maxOf(limit, STRIP_ASPECT) else limit
}

/** Height / width past which a page is a strip, whatever the window's shape. Print pages are around 1.45. */
const val STRIP_ASPECT = 2.4f

/** The spread that contains page [page] (the closing card maps back to the last real page). */
fun spreadIndexOf(spreads: List<Spread>, page: Int): Int {
    val i = spreads.indexOfFirst { it.first == page || it.second == page }
    return if (i >= 0) i else (spreads.lastIndex).coerceAtLeast(0)
}

/** The page a spread should be reported as. */
fun pageOf(spread: Spread, total: Int): Int = spread.first.coerceAtMost((total - 1).coerceAtLeast(0))

/**
 * Where a spread's pages sit when the book's spine is on the left of the reader's own frame
 * (right-to-left reading simply mirrors that frame): the first page of a pair on the left, the second
 * on the right. A lone page is the book's cover (right side) when it opens a chapter, and the leftover
 * last page (left side) otherwise.
 */
fun ownSlots(spread: Spread, indexInList: Int, total: Int, chapterStarts: Set<Int> = emptySet()): Slots = when {
    spread.second != null -> Slots(spread.first, spread.second)
    indexInList == 0 || spread.first in chapterStarts -> Slots(null, spread.first) // cover
    else -> Slots(spread.first, null)                  // last odd page
}
