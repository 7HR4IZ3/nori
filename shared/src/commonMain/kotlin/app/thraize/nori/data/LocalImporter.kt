package app.thraize.nori.data

import app.thraize.nori.core.files.PdfPages
import app.thraize.nori.core.files.PickedFile
import app.thraize.nori.core.storage.AppDirs
import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.data.downloads.SavedChapter
import app.thraize.nori.data.downloads.SavedManga
import app.thraize.nori.data.pages.pageFileName
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.LOCAL_COVER_PREFIX
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.SourceKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.openZip
import okio.use
import kotlin.coroutines.CoroutineContext

/** Where imported chapters are kept: the saved-chapters store, seen from the importer. */
interface ImportedShelf {
    fun savedTitle(mangaId: String): SavedManga?
    fun addImported(manga: Manga, chapters: List<SavedChapter>, coverFile: String?)
}

/** Where an import stands, for the screen that started it. */
sealed interface ImportState {
    data object Idle : ImportState
    data class Working(val name: String, val done: Int, val total: Int) : ImportState
    data class Finished(val result: ImportResult) : ImportState
}

sealed interface ImportResult {
    data class Imported(val mangaId: String, val title: String, val chapters: Int, val pages: Int) : ImportResult
    data class Failed(val reason: String) : ImportResult
}

/**
 * Brings CBZ / ZIP archives and PDFs into the app: their pages are unpacked into the saved-chapters folder, so they read, list and
 * delete exactly like downloaded chapters, and the title is added to the library. A file whose name carries a volume or chapter number
 * ("Berserk v03.cbz") joins the title of the same name, so volumes imported one by one gather in one place.
 */
class LocalImporter(
    private val fs: FileSystem,
    private val dirs: AppDirs,
    private val downloads: ImportedShelf,
    private val library: LibraryStore,
    private val pdf: PdfPages,
    private val app: AppScope,
    /** Where the unpacking runs: off the main thread. Tests pass the empty context. */
    private val workContext: CoroutineContext = Dispatchers.IO,
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    fun dismiss() {
        if (_state.value is ImportState.Finished) _state.value = ImportState.Idle
    }

    /** Starts importing [file] in the background; follow it through [state]. */
    fun start(file: PickedFile) {
        if (_state.value is ImportState.Working) return
        _state.value = ImportState.Working(file.name, 0, 0)
        app.scope.launch {
            val result = import(file)
            _state.value = ImportState.Finished(result)
        }
    }

    suspend fun import(file: PickedFile): ImportResult {
        val ext = file.name.substringAfterLast('.', "").lowercase()
        return try {
            withContext(workContext) {
                when (ext) {
                    "cbz", "zip" -> importArchive(file)
                    "pdf" -> importPdf(file)
                    else -> ImportResult.Failed("Pick a CBZ, ZIP or PDF file.")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnsupportedOperationException) {
            ImportResult.Failed(e.message ?: "This kind of file can't be opened here.")
        } catch (e: Exception) {
            ImportResult.Failed("Couldn't read ${file.name}. The file may be damaged.")
        } finally {
            runCatching { fs.delete(file.path) } // the picker's copy is no longer needed
        }
    }

    // region Archives

    private fun importArchive(file: PickedFile): ImportResult {
        val zip = fs.openZip(file.path)
        val images = zip.listRecursively("/".toPath())
            .filter { isPage(it) }
            .toList()
        if (images.isEmpty()) return ImportResult.Failed("No pictures were found in ${file.name}.")

        val named = parseImportName(file.name)
        // Pictures in one folder are one chapter; pictures spread over several folders are a chapter each.
        val groups = images.groupBy { it.parent?.toString().orEmpty() }
            .toList().sortedWith { a, b -> naturalCompare(a.first, b.first) }
        val total = images.size
        var done = 0
        _state.value = ImportState.Working(file.name, 0, total)

        val mangaId = titleId(named.title)
        val planned = if (groups.size == 1) {
            listOf(PlannedChapter(named.number, named.volume, named.volume?.let { "Volume $it" }, groups[0].second, fileKey = file.name))
        } else {
            groups.mapIndexed { i, (folder, pages) ->
                val label = folder.substringAfterLast('/').ifBlank { named.title }
                val n = trailingNumber(label) ?: (i + 1).toString()
                PlannedChapter(n, null, null, pages, fileKey = "$i")
            }
        }

        val chapters = mutableListOf<SavedChapter>()
        var firstPage: Path? = null
        for (plan in planned) {
            val sorted = plan.pages.sortedWith { a, b -> naturalCompare(a.toString(), b.toString()) }
            val chapterId = chapterId(mangaId, plan.number, plan.fileKey)
            val dir = dirs.downloads / mangaId / chapterId
            fs.deleteRecursively(dir)
            fs.createDirectories(dir)
            val names = sorted.mapIndexed { i, page ->
                val target = dir / pageFileName(i, page.name)
                fs.write(target) { zip.source(page).use { writeAll(it) } } // closing it also lets go of the archive file
                done++
                _state.value = ImportState.Working(file.name, done, total)
                target.name
            }
            if (firstPage == null) firstPage = dir / names.first()
            chapters += saved(mangaId, chapterId, plan, names, dir)
        }
        return finish(mangaId, named.title, file.name, chapters, firstPage)
    }

    // endregion

    // region PDF

    private suspend fun importPdf(file: PickedFile): ImportResult {
        val named = parseImportName(file.name)
        val mangaId = titleId(named.title)
        val chapterId = chapterId(mangaId, named.number, file.name)
        val dir = dirs.downloads / mangaId / chapterId
        fs.deleteRecursively(dir)
        fs.createDirectories(dir)
        _state.value = ImportState.Working(file.name, 0, 0)
        val names = try {
            pdf.render(file.path, dir, PDF_PAGE_WIDTH) { done, total -> _state.value = ImportState.Working(file.name, done, total) }
        } catch (e: Exception) {
            fs.deleteRecursively(dir)
            throw e
        }
        if (names.isEmpty()) {
            fs.deleteRecursively(dir)
            return ImportResult.Failed("${file.name} has no pages.")
        }
        val plan = PlannedChapter(named.number, named.volume, named.volume?.let { "Volume $it" }, emptyList(), fileKey = file.name)
        return finish(mangaId, named.title, file.name, listOf(saved(mangaId, chapterId, plan, names, dir)), dir / names.first())
    }

    // endregion

    private class PlannedChapter(val number: String?, val volume: String?, val title: String?, val pages: List<Path>, val fileKey: String)

    private fun saved(mangaId: String, chapterId: String, plan: PlannedChapter, names: List<String>, dir: Path): SavedChapter {
        val bytes = names.sumOf { fs.metadataOrNull(dir / it)?.size ?: 0L }
        val chapter = Chapter(
            id = chapterId, mangaId = mangaId, number = plan.number ?: "1", volume = plan.volume, title = plan.title,
            language = "en", pages = names.size, group = null, publishedAt = null,
        )
        return SavedChapter(chapter, DownloadState.Done, names, bytes)
    }

    private fun finish(mangaId: String, title: String, fileName: String, chapters: List<SavedChapter>, firstPage: Path?): ImportResult {
        val folder = dirs.downloads / mangaId
        val existing = downloads.savedTitle(mangaId)
        // The first import gives the title its cover; later ones keep it.
        val coverFile = existing?.coverFile ?: firstPage?.let { page ->
            val name = "cover.${page.name.substringAfterLast('.', "jpg")}"
            fs.copy(page, folder / name)
            name
        }
        val manga = existing?.manga ?: Manga(
            id = mangaId, title = title, description = "Imported from $fileName.",
            coverFile = coverFile?.let { "$LOCAL_COVER_PREFIX$mangaId/$it" },
            authors = emptyList(), status = MangaStatus.Unknown, year = null, contentRating = ContentRating.Safe,
            tags = emptyList(), originalLanguage = null,
        )
        downloads.addImported(manga, chapters, coverFile)
        library.add(manga)
        return ImportResult.Imported(mangaId, manga.title, chapters.size, chapters.sumOf { it.pageFiles.size })
    }

    private companion object {
        /** Pages are drawn about this wide: sharp on a phone, a few hundred KB each. */
        const val PDF_PAGE_WIDTH = 1500
    }
}

// region Names

/** What a file name says about its title: `Berserk v03.cbz` is volume 3 of "Berserk"; `Berserk 12` is chapter 12. */
data class ImportName(val title: String, val number: String?, val volume: String?)

private val TAGS = Regex("""\[[^\]]*]|\([^)]*\)""")
private val NUMBERED = Regex("""^(.*?)[\s._-]*(?:(vol(?:ume)?|v|ch(?:apter)?|c|#)\.?\s*)?(\d+(?:\.\d+)?)$""", RegexOption.IGNORE_CASE)

fun parseImportName(fileName: String): ImportName {
    val bare = fileName.substringBeforeLast('.', fileName).replace('_', ' ')
    val cleaned = bare.replace(TAGS, " ").replace(Regex("""\s+"""), " ").trim().ifBlank { bare.trim() }
    val m = NUMBERED.matchEntire(cleaned)
    val base = m?.groupValues?.get(1)?.trim(' ', '-', '.')
    if (m == null || base.isNullOrBlank()) return ImportName(cleaned.ifBlank { "Imported file" }, null, null)
    val number = normalizeNumber(m.groupValues[3])
    val isVolume = m.groupValues[2].lowercase().startsWith("v")
    return ImportName(base, number, if (isVolume) number else null)
}

/** "01" is "1", "003.5" is "3.5". */
fun normalizeNumber(raw: String): String {
    val whole = raw.substringBefore('.').trimStart('0').ifEmpty { "0" }
    val fraction = raw.substringAfter('.', "").trimEnd('0')
    return if (fraction.isEmpty()) whole else "$whole.$fraction"
}

private fun trailingNumber(label: String): String? =
    Regex("""(\d+(?:\.\d+)?)\s*$""").find(label.trim())?.groupValues?.get(1)?.let(::normalizeNumber)

private val PAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")

private fun isPage(path: Path): Boolean {
    if (path.toString().split('/').any { it.startsWith(".") || it == "__MACOSX" }) return false
    return path.name.substringAfterLast('.', "").lowercase() in PAGE_EXTENSIONS
}

/** One title per name, whatever the case or punctuation, so "Berserk v1" and "berserk - v2" land together. */
fun titleId(title: String): String = SourceKind.Local.prefix + fingerprint(title.lowercase().filter { it.isLetterOrDigit() })

private fun chapterId(mangaId: String, number: String?, fileKey: String): String =
    if (number != null) "$mangaId-n$number" else "$mangaId-f${fingerprint(fileKey)}"

/** A short, stable hex name for a string (FNV-1a), the same on every platform and every run. */
private fun fingerprint(text: String): String {
    var h = -0x340d631b7bdddcdbL // FNV offset basis
    for (c in text) {
        h = h xor c.code.toLong()
        h *= 0x100000001b3L
    }
    return h.toULong().toString(16).padStart(16, '0').take(12)
}

/** Orders "page2" before "page10": runs of digits compare as numbers. */
fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            var ie = i; while (ie < a.length && a[ie].isDigit()) ie++
            var je = j; while (je < b.length && b[je].isDigit()) je++
            val x = a.substring(i, ie).trimStart('0')
            val y = b.substring(j, je).trimStart('0')
            if (x.length != y.length) return x.length - y.length
            val c = x.compareTo(y)
            if (c != 0) return c
            i = ie; j = je
        } else {
            val c = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (c != 0) return c
            i++; j++
        }
    }
    return (a.length - i) - (b.length - j)
}

// endregion
