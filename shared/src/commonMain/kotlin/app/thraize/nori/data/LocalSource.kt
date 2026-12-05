package app.thraize.nori.data

import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourcePages
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.SourceKind

/**
 * Titles the user imported from files. They live in the saved-chapters store (see [DownloadManager.addImported]), so this source
 * only answers detail and chapter lookups for them: it has no feeds, no search, and never touches the network.
 */
class LocalSource(private val downloads: Lazy<DownloadManager>) : ExtraSource {
    override val kind = SourceKind.Local

    override suspend fun popular(limit: Int): List<Manga> = emptyList()
    override suspend fun latest(limit: Int): List<Manga> = emptyList()
    override suspend fun search(query: String, limit: Int): List<Manga> = emptyList()

    override suspend fun manga(id: String): Manga =
        downloads.value.saved.value[id]?.manga ?: throw NoSuchElementException("That file is no longer on this device")

    override suspend fun chapters(mangaId: String): List<Chapter> =
        downloads.value.saved.value[mangaId]?.doneChapters?.map { it.chapter }.orEmpty()

    /** Pages are read straight from the saved files, so the reader never asks for these. */
    override suspend fun pages(chapterId: String, quality: ImageQuality): SourcePages =
        throw NoSuchElementException("That file is no longer on this device")
}
