package app.thraize.nori.data.pages

import app.thraize.nori.core.storage.AppDirs
import okio.FileSystem
import okio.Path

/**
 * Pages fetched while reading online land here (in the OS-clearable cache directory) so the
 * reader can treat "streamed" and "saved" chapters identically: a list of local image files.
 */
class ReaderCache(
    private val fs: FileSystem,
    private val dirs: AppDirs,
) {
    fun chapterDir(chapterId: String): Path = dirs.readerCache / chapterId

    /** Keeps the cache from growing without bound: past [limitBytes], wipe it at launch. */
    fun trimAtLaunch(limitBytes: Long = 250L * 1024 * 1024) {
        val root = dirs.readerCache
        if (!fs.exists(root)) return
        val size = fs.listRecursively(root).sumOf { fs.metadataOrNull(it)?.size ?: 0L }
        if (size > limitBytes) runCatching { fs.deleteRecursively(root) }
    }
}
