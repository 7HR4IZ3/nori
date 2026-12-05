package app.thraize.nori.feature.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.data.Settings
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.data.downloads.SavedManga
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.Manga
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import okio.Path

data class ActiveDownload(
    val manga: Manga,
    val chapter: Chapter,
    val state: DownloadState,
    val done: Int,
    val total: Int,
)

data class SavedItem(val saved: SavedManga, val coverPath: Path?)

data class DownloadsUi(
    val active: List<ActiveDownload> = emptyList(),
    val saved: List<SavedItem> = emptyList(),
    val totalBytes: Long = 0,
    /** Something was interrupted or failed and can be resumed. */
    val canResume: Boolean = false,
    /** Something is waiting or downloading and can be paused. */
    val canPause: Boolean = false,
)

class DownloadsViewModel(private val downloads: DownloadManager, private val settings: Settings) : ViewModel() {

    val state: StateFlow<DownloadsUi> = combine(
        combine(downloads.saved, settings.noir) { saved, _ -> saved.filterKeys { settings.isVisible(it) } },
        downloads.progress,
    ) { saved, progress ->
        val active = saved.values.flatMap { m ->
            m.chapters
                .filter { it.state != DownloadState.Done }
                .map { c ->
                    val p = progress[c.chapter.id]
                    ActiveDownload(m.manga, c.chapter, c.state, p?.done ?: 0, p?.total ?: c.chapter.pages)
                }
        }.sortedBy { if (it.state == DownloadState.Downloading) 0 else 1 }

        val items = saved.values
            .filter { it.doneChapters.isNotEmpty() }
            .sortedBy { it.manga.title.lowercase() }
            .map { SavedItem(it, downloads.coverPath(it)) }

        DownloadsUi(
            active = active,
            saved = items,
            totalBytes = saved.values.sumOf { it.bytes },
            canResume = active.any { it.state == DownloadState.Paused || it.state == DownloadState.Failed },
            canPause = active.any { it.state == DownloadState.Downloading || it.state == DownloadState.Queued },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUi())

    fun resumeAll() = downloads.resumeAll()

    fun pauseAll() = downloads.pauseAll()

    fun pause(item: ActiveDownload) = downloads.pause(item.manga.id, setOf(item.chapter.id))

    fun resume(item: ActiveDownload) = downloads.resume(item.manga.id, setOf(item.chapter.id))

    fun cancel(item: ActiveDownload) = downloads.remove(item.manga.id, setOf(item.chapter.id))

    fun removeManga(mangaId: String) = downloads.removeManga(mangaId)
}
