package app.thraize.nori.data.source

import app.thraize.nori.data.ImageQuality
import app.thraize.nori.data.pages.PageRequest
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.SourceKind

/** A chapter's pages as one source hands them out: file names, and how to request each page. */
class SourcePages(val names: List<String>, val request: (Int) -> PageRequest)

/**
 * A reading source next to MangaDex. The repository fans every browse and search out to all of
 * them at once and merges the answers; sources never appear as a selector. A source answers only
 * for ids that start with its [kind] prefix, and a failing source is skipped, never fatal.
 */
interface ExtraSource {
    val kind: SourceKind

    suspend fun popular(limit: Int): List<Manga>

    /** Titles with a fresh chapter, newest first; empty for a source with no such feed. */
    suspend fun latest(limit: Int): List<Manga>

    /** Popular titles of one genre (by its name, e.g. "Fantasy"); empty when the source has no such genre. */
    suspend fun byGenre(genre: String, limit: Int): List<Manga> = emptyList()

    /** Name (and author) matches for [query], best first. */
    suspend fun search(query: String, limit: Int): List<Manga>

    /**
     * Page [page] (0-based) of the popular / newest / one-genre feed, for screens that load more as you scroll. A source
     * that can't page hands over its one batch on page 0 and nothing after, which simply ends the list.
     */
    suspend fun popularPage(page: Int, limit: Int): List<Manga> = if (page == 0) popular(limit) else emptyList()
    suspend fun latestPage(page: Int, limit: Int): List<Manga> = if (page == 0) latest(limit) else emptyList()
    suspend fun genrePage(genre: String, page: Int, limit: Int): List<Manga> = if (page == 0) byGenre(genre, limit) else emptyList()

    /** Drops whatever this source remembers, so the next request asks the site again (pull to refresh). */
    fun forget() {}

    suspend fun manga(id: String): Manga
    suspend fun chapters(mangaId: String): List<Chapter>

    /** The newest few readable chapters, for the Updates tab. */
    suspend fun recent(mangaId: String, count: Int): List<Chapter> =
        chapters(mangaId).sortedByDescending { it.publishedAt.orEmpty() }.take(count)

    suspend fun similar(manga: Manga, limit: Int): List<Manga> = emptyList()

    suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages
}
