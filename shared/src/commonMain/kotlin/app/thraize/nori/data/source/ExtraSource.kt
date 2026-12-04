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

    suspend fun manga(id: String): Manga
    suspend fun chapters(mangaId: String): List<Chapter>

    /** The newest few readable chapters, for the Updates tab. */
    suspend fun recent(mangaId: String, count: Int): List<Chapter> =
        chapters(mangaId).sortedByDescending { it.publishedAt.orEmpty() }.take(count)

    suspend fun similar(manga: Manga, limit: Int): List<Manga> = emptyList()

    suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages
}
