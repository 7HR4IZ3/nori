package app.thraize.nori.data

import app.thraize.nori.core.files.PdfPages
import app.thraize.nori.core.files.PickedFile
import app.thraize.nori.core.storage.AppDirs
import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.core.storage.JsonStore
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.data.downloads.SavedChapter
import app.thraize.nori.data.downloads.SavedManga
import app.thraize.nori.domain.LOCAL_COVER_PREFIX
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.SourceKind
import app.thraize.nori.domain.sourceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ImportNameTest {
    @Test
    fun aVolumeNumberBelongsToTheVolumeAndTheTitleLosesIt() {
        val n = parseImportName("Berserk v03.cbz")
        assertEquals(ImportName("Berserk", "3", "3"), n)
    }

    @Test
    fun aChapterNumberWithoutAMarkerIsAChapter() {
        assertEquals(ImportName("One Piece", "1010", null), parseImportName("One Piece 1010.cbz"))
        assertEquals(ImportName("One Piece", "12.5", null), parseImportName("One_Piece_Ch._012.5.cbz"))
    }

    @Test
    fun scanTagsAreDroppedFromTheTitle() {
        assertEquals(ImportName("Vagabond", "2", "2"), parseImportName("[Group] Vagabond Vol.02 (Digital) (2021).cbz"))
    }

    @Test
    fun aNameThatIsOnlyANumberKeepsItAsTheTitle() {
        assertEquals(ImportName("86", null, null), parseImportName("86.pdf"))
    }

    @Test
    fun aPlainNameIsTheTitle() {
        assertEquals(ImportName("My Hero Academia", null, null), parseImportName("My Hero Academia.cbz"))
    }

    @Test
    fun numbersLoseTheirLeadingZeros() {
        assertEquals("1", normalizeNumber("001"))
        assertEquals("3.5", normalizeNumber("003.50"))
        assertEquals("0", normalizeNumber("0"))
        assertEquals("10", normalizeNumber("10"))
    }

    @Test
    fun pagesSortTheWayPeopleCount() {
        assertEquals(listOf("p1.jpg", "p2.jpg", "p10.jpg"), listOf("p10.jpg", "p1.jpg", "p2.jpg").sortedWith(::naturalCompare))
        assertEquals(listOf("a2", "B10"), listOf("B10", "a2").sortedWith(::naturalCompare))
    }

    @Test
    fun theSameTitleIsTheSameIdWhateverItsPunctuation() {
        assertEquals(titleId("Berserk"), titleId("berserk!"))
        assertTrue(titleId("Berserk").startsWith("lc-"))
        assertEquals(SourceKind.Local, sourceOf(titleId("Berserk")))
        assertFalse(titleId("Berserk") == titleId("Vagabond"))
    }
}

/** A "saved chapters" store with nothing but what the importer needs. */
private class FakeShelf : ImportedShelf {
    val titles = mutableMapOf<String, SavedManga>()
    var coverFile: String? = null

    override fun savedTitle(mangaId: String): SavedManga? = titles[mangaId]

    override fun addImported(manga: Manga, chapters: List<SavedChapter>, coverFile: String?) {
        val existing = titles[manga.id] ?: SavedManga(manga)
        val byId = existing.chapters.associateBy { it.chapter.id } + chapters.associateBy { it.chapter.id }
        titles[manga.id] = existing.copy(manga = manga, coverFile = coverFile ?: existing.coverFile, chapters = byId.values.toList())
        this.coverFile = coverFile
    }
}

/** A stored (uncompressed) ZIP: enough to read back, and no zip writer to depend on. */
private fun zip(vararg files: Pair<String, String>): ByteArray {
    val out = Buffer()
    val central = Buffer()
    files.forEach { (name, text) ->
        val data = text.encodeToByteArray()
        val crc = crc32(data)
        val offset = out.size.toInt()
        val nameBytes = name.encodeToByteArray()
        out.writeIntLe(0x04034b50).writeShortLe(20).writeShortLe(0).writeShortLe(0).writeShortLe(0).writeShortLe(0x21)
            .writeIntLe(crc).writeIntLe(data.size).writeIntLe(data.size).writeShortLe(nameBytes.size).writeShortLe(0)
            .write(nameBytes).write(data)
        central.writeIntLe(0x02014b50).writeShortLe(20).writeShortLe(20).writeShortLe(0).writeShortLe(0).writeShortLe(0).writeShortLe(0x21)
            .writeIntLe(crc).writeIntLe(data.size).writeIntLe(data.size).writeShortLe(nameBytes.size).writeShortLe(0).writeShortLe(0)
            .writeShortLe(0).writeShortLe(0).writeIntLe(0).writeIntLe(offset).write(nameBytes)
    }
    val centralOffset = out.size.toInt()
    val centralSize = central.size.toInt()
    out.writeAll(central)
    out.writeIntLe(0x06054b50).writeShortLe(0).writeShortLe(0).writeShortLe(files.size).writeShortLe(files.size)
        .writeIntLe(centralSize).writeIntLe(centralOffset).writeShortLe(0)
    return out.readByteArray()
}

private fun crc32(data: ByteArray): Int {
    var crc = -1
    for (b in data) {
        crc = crc xor (b.toInt() and 0xff)
        repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xEDB88320.toInt() else crc ushr 1 }
    }
    return crc.inv()
}

class LocalImporterTest {
    private val fs = FakeFileSystem()
    private val dirs = AppDirs("/data".toPath(), "/cache".toPath())
    private val scope = AppScope(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
    private val shelf = FakeShelf()
    // The library saves itself in the background, on another thread. FakeFileSystem isn't thread-safe, so it gets its own
    // (these tests only look at the library in memory); sharing the importer's made imports fail now and then.
    private val library = LibraryStore(JsonStore(FakeFileSystem(), dirs.data / "library.json", LibraryData.serializer(), LibraryData()), scope)

    private fun importer(pdfPages: Int = 0) = LocalImporter(
        fs, dirs, shelf, library,
        object : PdfPages {
            override suspend fun render(pdf: Path, into: Path, maxWidth: Int, onPage: (done: Int, total: Int) -> Unit): List<String> =
                (1..pdfPages).map { i ->
                    val name = i.toString().padStart(3, '0') + ".jpg"
                    fs.write(into / name) { writeUtf8("page $i") }
                    onPage(i, pdfPages)
                    name
                }
        },
        scope, EmptyCoroutineContext,
    )

    private fun picked(name: String, bytes: ByteArray): PickedFile {
        fs.createDirectories("/cache/picked".toPath())
        val path = "/cache/picked/$name".toPath()
        fs.write(path) { write(bytes) }
        return PickedFile(path, name)
    }

    @Test
    fun anArchiveBecomesAChapterWithItsPagesInOrder() = runTest {
        val file = picked("Berserk v02.cbz", zip("10.jpg" to "ten", "2.jpg" to "two", "1.jpg" to "one", "notes.txt" to "skip", "__MACOSX/1.jpg" to "junk"))

        val result = importer().import(file)

        val done = assertIs<ImportResult.Imported>(result)
        assertEquals("Berserk", done.title)
        assertEquals(1, done.chapters)
        assertEquals(3, done.pages)
        val saved = shelf.titles.getValue(done.mangaId)
        val chapter = saved.chapters.single()
        assertEquals("2", chapter.chapter.number)
        assertEquals("2", chapter.chapter.volume)
        assertEquals(DownloadState.Done, chapter.state)
        assertEquals(listOf("001.jpg", "002.jpg", "003.jpg"), chapter.pageFiles)
        val dir = dirs.downloads / done.mangaId / chapter.chapter.id
        assertEquals(listOf("one", "two", "ten"), chapter.pageFiles.map { fs.read(dir / it) { readUtf8() } })
        assertTrue(library.contains(done.mangaId))
        // The cover is the first page, named so the image loader can find it.
        assertTrue(saved.manga.coverFile!!.startsWith(LOCAL_COVER_PREFIX))
        assertEquals("one", fs.read(dirs.downloads / done.mangaId / "cover.jpg") { readUtf8() })
        // The copy the picker made is cleaned up.
        assertFalse(fs.exists(file.path))
    }

    @Test
    fun volumesImportedOneByOneGatherUnderOneTitle() = runTest {
        val first = importer().import(picked("Vagabond v01.cbz", zip("1.jpg" to "a")))
        val second = importer().import(picked("Vagabond v02.cbz", zip("1.jpg" to "b", "2.jpg" to "c")))

        val a = assertIs<ImportResult.Imported>(first)
        val b = assertIs<ImportResult.Imported>(second)
        assertEquals(a.mangaId, b.mangaId)
        assertEquals(listOf("1", "2"), shelf.titles.getValue(a.mangaId).chapters.mapNotNull { it.chapter.number }.sorted())
        assertEquals(1, library.items.value.size)
    }

    @Test
    fun importingTheSameFileAgainReplacesItsChapter() = runTest {
        importer().import(picked("Solo.cbz", zip("1.jpg" to "old", "2.jpg" to "old")))
        val again = assertIs<ImportResult.Imported>(importer().import(picked("Solo.cbz", zip("1.jpg" to "new"))))

        val chapters = shelf.titles.getValue(again.mangaId).chapters
        assertEquals(1, chapters.size)
        assertEquals(listOf("001.jpg"), chapters.single().pageFiles)
        assertEquals("new", fs.read(dirs.downloads / again.mangaId / chapters.single().chapter.id / "001.jpg") { readUtf8() })
    }

    @Test
    fun foldersInsideAnArchiveAreChapters() = runTest {
        val file = picked("Anthology.zip", zip("Ch 2/1.jpg" to "b1", "Ch 1/1.jpg" to "a1", "Ch 1/2.jpg" to "a2"))

        val done = assertIs<ImportResult.Imported>(importer().import(file))

        assertEquals(2, done.chapters)
        val chapters = shelf.titles.getValue(done.mangaId).chapters.associate { it.chapter.number!! to it.pageFiles.size }
        assertEquals(mapOf("1" to 2, "2" to 1), chapters)
    }

    @Test
    fun anArchiveWithNoPicturesIsRefusedAndNothingIsKept() = runTest {
        val result = importer().import(picked("Empty.cbz", zip("readme.txt" to "hi")))

        assertIs<ImportResult.Failed>(result)
        assertTrue(shelf.titles.isEmpty())
        assertTrue(library.items.value.isEmpty())
    }

    @Test
    fun aFileThatIsNotAnArchiveFailsWithoutCrashing() = runTest {
        val result = importer().import(picked("Broken.cbz", "this is not a zip".encodeToByteArray()))

        assertIs<ImportResult.Failed>(result)
        assertTrue(shelf.titles.isEmpty())
    }

    @Test
    fun anUnknownKindOfFileIsTurnedDown() = runTest {
        val result = importer().import(picked("Notes.txt", "hello".encodeToByteArray()))

        assertEquals("Pick a CBZ, ZIP or PDF file.", assertIs<ImportResult.Failed>(result).reason)
    }

    @Test
    fun aPdfBecomesAChapterFromItsRenderedPages() = runTest {
        val result = importer(pdfPages = 3).import(picked("Artbook.pdf", "%PDF".encodeToByteArray()))

        val done = assertIs<ImportResult.Imported>(result)
        assertEquals("Artbook", done.title)
        assertEquals(3, done.pages)
        assertEquals("page 1", fs.read(dirs.downloads / done.mangaId / "cover.jpg") { readUtf8() })
    }

    @Test
    fun aPdfWithNoPagesKeepsNothing() = runTest {
        val result = importer(pdfPages = 0).import(picked("Blank.pdf", "%PDF".encodeToByteArray()))

        assertIs<ImportResult.Failed>(result)
        assertNull(shelf.titles.values.firstOrNull())
    }
}
