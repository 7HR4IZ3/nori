package app.thraize.nori.data

import app.thraize.nori.core.files.NoPlatformFiles
import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.storage.AppDirs
import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.core.storage.JsonStore
import app.thraize.nori.core.ui.AppIconSwitcher
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.KSerializer
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private class FakeIcon : AppIconSwitcher {
    var noir: Boolean? = null
    override fun setNoir(on: Boolean) { noir = on }
}

/** One "device": its own empty file system, and every store and the backup manager over it. */
private class Device {
    val fs = FakeFileSystem()
    val dirs = AppDirs("/data".toPath(), "/cache".toPath())
    private val scope = AppScope(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))

    private fun <T> store(name: String, serializer: KSerializer<T>, default: T) = JsonStore(fs, dirs.data / name, serializer, default)

    val settings = Settings(store("settings.json", SettingsData.serializer(), SettingsData()), scope)
    val stats = StatsStore(store("stats.json", StatsData.serializer(), StatsData()), scope)
    val progress = ProgressStore(store("progress.json", ProgressData.serializer(), ProgressData()), scope, stats)
    val bookmarks = BookmarkStore(store("bookmarks.json", BookmarkData.serializer(), BookmarkData()), scope)
    val library = LibraryStore(store("library.json", LibraryData.serializer(), LibraryData()), scope)
    val titlePrefs = TitlePrefsStore(store("title-prefs.json", TitlePrefsData.serializer(), TitlePrefsData()), scope)
    val shelves = ShelfStore(store("shelves.json", ShelfData.serializer(), ShelfData()), scope)
    val icon = FakeIcon()
    val backup = BackupManager(
        fs, dirs, NoPlatformFiles, settings, stats, progress, bookmarks, library, titlePrefs, shelves, NoirMode(settings, icon),
    )

    /** What this device had on disk before its stores were created, written the way the app writes it. */
    fun <T> seed(name: String, serializer: KSerializer<T>, value: T) {
        fs.createDirectories(dirs.data)
        fs.write(dirs.data / name) { writeUtf8(NoriJson.encodeToString(serializer, value)) }
    }
}

private fun manga(id: String, title: String) = Manga(
    id = id, title = title, description = "", coverFile = null, authors = emptyList(), status = MangaStatus.Ongoing,
    year = null, contentRating = ContentRating.Safe, tags = emptyList(), originalLanguage = "ja",
)

class BackupManagerTest {
    private fun source(): String {
        val a = Device()
        a.seed("library.json", LibraryData.serializer(), LibraryData(listOf(manga("m1", "One"), manga("m2", "Two"))))
        a.seed("progress.json", ProgressData.serializer(), ProgressData(mapOf("m1" to MangaProgress("c3", "Ch. 3", 4, setOf("c1", "c2", "c3"), 7))))
        a.seed("settings.json", SettingsData.serializer(), SettingsData(noir = true, librarySort = LibrarySort.Title))
        return a.backup.bundle()
    }

    @Test
    fun whatOneDeviceBacksUpComesBackOnAnotherWithoutARestart() {
        val b = Device()

        val result = b.backup.restoreFrom(source())

        assertEquals(RestoreResult.Restored(titles = 2, read = 3), result)
        assertEquals(listOf("One", "Two"), b.library.items.value.map { it.title })
        assertEquals(setOf("c1", "c2", "c3"), b.progress.progress.value.getValue("m1").readChapterIds)
        assertTrue(b.settings.current.noir)
        assertEquals(LibrarySort.Title, b.settings.current.librarySort)
        // The launcher icon follows the restored Noir setting.
        assertEquals(true, b.icon.noir)
    }

    @Test
    fun aFileThatIsNotANoriBackupChangesNothing() {
        val b = Device()
        b.seed("library.json", LibraryData.serializer(), LibraryData(listOf(manga("keep", "Keep me"))))
        b.library.reload()

        assertIs<RestoreResult.Invalid>(b.backup.restoreFrom("not json at all"))
        assertIs<RestoreResult.Invalid>(b.backup.restoreFrom("""{"app":"other","version":1,"files":{"library.json":"{}"}}"""))
        assertIs<RestoreResult.Invalid>(b.backup.restoreFrom("""{"app":"nori","version":99,"files":{"library.json":"{}"}}"""))
        assertIs<RestoreResult.Invalid>(b.backup.restoreFrom("""{"app":"nori","version":1,"files":{}}"""))

        assertEquals(listOf("Keep me"), b.library.items.value.map { it.title })
    }

    @Test
    fun aDamagedFileInsideStopsTheWholeRestoreSoGoodDataIsNeverReplacedByBad() {
        val b = Device()
        b.seed("library.json", LibraryData.serializer(), LibraryData(listOf(manga("keep", "Keep me"))))
        b.library.reload()

        val result = b.backup.restoreFrom(
            """{"app":"nori","version":1,"files":{"settings.json":"{}","library.json":"{ this is not json"}}""",
        )

        assertIs<RestoreResult.Invalid>(result)
        assertEquals(listOf("Keep me"), b.library.items.value.map { it.title })
    }

    @Test
    fun onlyTheKnownFilesAreWrittenSoABackupCannotPlantOtherFiles() {
        val b = Device()

        b.backup.restoreFrom("""{"app":"nori","version":1,"files":{"library.json":"{\"items\":[]}","../evil.json":"{}","downloads.json":"{}"}}""")

        assertFalse(b.fs.exists("/evil.json".toPath()))
        assertFalse(b.fs.exists(b.dirs.data / "downloads.json"))
        assertTrue(b.fs.exists(b.dirs.data / "library.json"))
    }
}

class IncognitoTest {
    @Test
    fun onlyAdultSourceTitlesInNoirWithIncognitoOnLeaveNoTrace() {
        val settings = settingsForTest()
        assertFalse(settings.isIncognito("nh-1")) // Noir is off

        settings.update { it.copy(noir = true) }
        assertFalse(settings.isIncognito("nh-1")) // incognito is off

        settings.update { it.copy(noirIncognito = true) }
        assertTrue(settings.isIncognito("nh-1"))
        assertTrue(settings.isIncognito("om-some-series~chapter-1"))
        assertFalse(settings.isIncognito("wt-95")) // an ordinary source is never hidden
        assertFalse(settings.isIncognito("32d76d19-8a05-4db0-9fc2-e0b0648fe9d0"))
    }
}
