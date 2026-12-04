package app.thraize.nori.core.storage

import app.thraize.nori.core.network.NoriJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import okio.FileSystem
import okio.Path

/** Platform-provided roots. `data` survives; `cache` may be wiped by the OS. */
class AppDirs(val data: Path, val cache: Path) {
    val downloads: Path = data / "downloads"
    val readerCache: Path = cache / "reader"
}

/** Process-wide scope for background work (downloads, persistence). */
class AppScope(val scope: CoroutineScope)

/**
 * A single JSON document on disk. Reads once at startup (small files), writes atomically
 * (temp file + move) so a crash mid-write can never leave a corrupt file behind.
 */
class JsonStore<T>(
    private val fs: FileSystem,
    private val path: Path,
    private val serializer: KSerializer<T>,
    private val default: T,
) {
    private val mutex = Mutex()

    fun readOrDefault(): T = try {
        if (fs.exists(path)) NoriJson.decodeFromString(serializer, fs.read(path) { readUtf8() }) else default
    } catch (e: Exception) {
        default // unreadable / schema drift: start fresh rather than crash on launch
    }

    suspend fun write(value: T) {
        val text = NoriJson.encodeToString(serializer, value)
        mutex.withLock {
            withContext(Dispatchers.IO) {
                path.parent?.let { fs.createDirectories(it) }
                val tmp = path.parent!! / "${path.name}.tmp"
                fs.write(tmp) { writeUtf8(text) }
                fs.atomicMove(tmp, path)
            }
        }
    }
}
