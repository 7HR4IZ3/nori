package app.thraize.nori.data.pages

import app.thraize.nori.data.ImageQuality
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.sourceOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.Path

/**
 * Resolves one chapter's page URLs and fetches pages on demand, from whichever source the
 * chapter belongs to: MangaDex through `/at-home/server`, every other source through its own page list.
 *
 * URLs are short-lived (MangaDex's base is good for ~15 minutes and a node can go bad; MANGA Plus
 * signs each page URL), so a failed page triggers a fresh lookup and a retry.
 * Shared by the reader and the downloader.
 */
class ChapterSession(
    private val chapterId: String,
    private val repository: MangaRepository,
    private val fetcher: PageFetcher,
    private val quality: ImageQuality,
) {
    /** One lookup's result: page file names, and how to request page [index]. */
    private class Resolved(val names: List<String>, val request: (Int) -> PageRequest)

    private val lock = Mutex()
    private var source: Resolved? = null

    suspend fun pageNames(): List<String> = current().names

    /** Fetches page [index] into [target]; returns bytes written. */
    suspend fun fetch(index: Int, target: Path): Long {
        var attempt = 0
        while (true) {
            val src = current()
            if (index !in src.names.indices) throw PageFetchException("Page $index missing in chapter $chapterId")
            try {
                return fetcher.fetch(src.request(index), target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (++attempt > MAX_REFRESHES) throw e
                refresh(stale = src)
            }
        }
    }

    private suspend fun current(): Resolved = lock.withLock {
        source ?: resolve().also { source = it }
    }

    private suspend fun refresh(stale: Resolved) = lock.withLock {
        // Another page may already have refreshed it; only replace the one that failed.
        if (source === stale) source = resolve(fresh = true)
    }

    private suspend fun resolve(fresh: Boolean = false): Resolved =
        if (sourceOf(chapterId) == SourceKind.MangaDex) resolveMangaDex(fresh) else resolveOther()

    private suspend fun resolveMangaDex(fresh: Boolean): Resolved {
        val src = repository.atHome(chapterId, fresh)
        val saver = quality == ImageQuality.DataSaver && src.chapter.dataSaver.isNotEmpty()
        val folder = if (saver) "data-saver" else "data"
        val names = if (saver) src.chapter.dataSaver else src.chapter.data
        return Resolved(names) { i -> PageRequest("${src.baseUrl}/$folder/${src.chapter.hash}/${names[i]}") }
    }

    private suspend fun resolveOther(): Resolved {
        val pages = repository.resolvePages(chapterId, quality)
        if (pages.names.isEmpty()) throw PageFetchException("No pages for chapter $chapterId")
        return Resolved(pages.names, pages.request)
    }

    private companion object {
        const val MAX_REFRESHES = 2
    }
}

fun pageFileName(index: Int, remoteName: String): String {
    val ext = remoteName.substringAfterLast('.', "jpg").lowercase()
    return "${(index + 1).toString().padStart(3, '0')}.$ext"
}
