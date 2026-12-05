package app.thraize.nori.data

import app.thraize.nori.core.files.PlatformFiles
import app.thraize.nori.core.network.NoriJson
import app.thraize.nori.core.storage.AppDirs
import kotlinx.serialization.Serializable
import okio.FileSystem

/** One file holding everything that lives only on this device (see [BackupManager]). */
@Serializable
private class BackupBundle(
    val app: String = "nori",
    val version: Int = 1,
    val createdAt: String = "",
    /** File name -> its JSON text, kept as text so a newer app's extra fields survive an older app's restore. */
    val files: Map<String, String> = emptyMap(),
)

/** What a restore did. */
sealed interface RestoreResult {
    data class Restored(val titles: Int, val read: Int) : RestoreResult
    data class Invalid(val reason: String) : RestoreResult
}

/**
 * Backup and restore without an account: the library, shelves and lists, reading progress, bookmarks, per-title reader
 * choices, stats and settings go into one JSON file you keep wherever you like, and come back from it. Saved chapters are
 * pictures, not data, so they are not included (they download again).
 */
class BackupManager(
    private val fs: FileSystem,
    private val dirs: AppDirs,
    private val platformFiles: PlatformFiles,
    private val settings: Settings,
    private val stats: StatsStore,
    private val progress: ProgressStore,
    private val bookmarks: BookmarkStore,
    private val library: LibraryStore,
    private val titlePrefs: TitlePrefsStore,
    private val shelves: ShelfStore,
    private val noir: NoirMode,
) {
    /** Writes the backup and offers it to the user. */
    fun export() {
        val name = "nori-backup-${today()}.json"
        val out = dirs.cache / "backup" / name
        fs.createDirectories(out.parent!!)
        fs.write(out) { writeUtf8(bundle()) }
        platformFiles.export(out, name)
    }

    /** Lets the user pick a backup file and restores from it. */
    fun restore(onResult: (RestoreResult) -> Unit) {
        platformFiles.pick(listOf("json")) { picked ->
            if (picked == null) return@pick
            val text = try {
                fs.read(picked.path) { readUtf8() }
            } catch (e: Exception) {
                onResult(RestoreResult.Invalid("That file could not be read."))
                return@pick
            }
            onResult(restoreFrom(text))
        }
    }

    internal fun bundle(): String {
        val files = FILES.mapNotNull { name ->
            val path = dirs.data / name
            if (fs.exists(path)) name to fs.read(path) { readUtf8() } else null
        }.toMap()
        return NoriJson.encodeToString(BackupBundle.serializer(), BackupBundle(createdAt = today().toString(), files = files))
    }

    /** Validates [text], writes its files and reloads every store from them, so nothing needs a restart. */
    internal fun restoreFrom(text: String): RestoreResult {
        val bundle = try {
            NoriJson.decodeFromString(BackupBundle.serializer(), text)
        } catch (e: Exception) {
            return RestoreResult.Invalid("That is not a Nori backup.")
        }
        if (bundle.app != "nori") return RestoreResult.Invalid("That is not a Nori backup.")
        if (bundle.version > SUPPORTED_VERSION) return RestoreResult.Invalid("That backup comes from a newer version of Nori. Update the app first.")
        // Only known files, and each must really be JSON: a bad one must not replace a good one.
        val known = bundle.files.filterKeys { it in FILES }
        if (known.isEmpty()) return RestoreResult.Invalid("That backup has nothing to restore.")
        for ((name, content) in known) {
            if (runCatching { NoriJson.parseToJsonElement(content) }.isFailure) return RestoreResult.Invalid("$name in that backup is damaged.")
        }
        fs.createDirectories(dirs.data)
        for ((name, content) in known) {
            val target = dirs.data / name
            val tmp = dirs.data / "$name.tmp"
            fs.write(tmp) { writeUtf8(content) }
            fs.atomicMove(tmp, target)
        }
        settings.reload()
        stats.reload()
        progress.reload()
        bookmarks.reload()
        library.reload()
        titlePrefs.reload()
        shelves.reload()
        // The launcher icon is not part of the app's own data: make it match the restored Noir setting.
        noir.syncIcon()
        return RestoreResult.Restored(titles = library.items.value.size, read = progress.progress.value.values.sumOf { it.readChapterIds.size })
    }

    companion object {
        const val SUPPORTED_VERSION = 1

        /** The files kept in the app's data folder, as the stores name them (see `di/Koin.kt`). */
        val FILES = listOf("settings.json", "stats.json", "progress.json", "bookmarks.json", "library.json", "title-prefs.json", "shelves.json")
    }
}
