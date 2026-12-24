package app.thraize.nori.core.media

import app.thraize.nori.core.storage.DesktopOs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/** Copies the page into a Nori folder in the user's Pictures. */
class DesktopMediaSaver(private val pictures: () -> File = ::picturesFolder) : MediaSaver {
    override suspend fun saveImage(path: String, displayName: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val source = File(path)
            val folder = File(pictures(), "Nori").apply { mkdirs() }
            source.copyTo(File(folder, fileNameFor(displayName, source.extension)), overwrite = true)
        }.isSuccess
    }
}

private val NOT_IN_FILE_NAMES = Regex("""[\\/:*?"<>|\p{Cntrl}]""")

/** [displayName] with the characters Windows refuses taken out, and [extension] added when it isn't there already. */
internal fun fileNameFor(displayName: String, extension: String): String {
    val clean = displayName.replace(NOT_IN_FILE_NAMES, " ").replace(Regex(" +"), " ").trim(' ', '.').ifEmpty { "page" }
    return if (extension.isEmpty() || clean.endsWith(".$extension", ignoreCase = true)) clean else "$clean.$extension"
}

/** On Linux the folder has a translated name ("Bilder"), which `xdg-user-dir` knows. */
private fun picturesFolder(): File {
    val usual = File(System.getProperty("user.home"), "Pictures")
    if (DesktopOs.current != DesktopOs.Linux) return usual
    return runCatching {
        val process = ProcessBuilder("xdg-user-dir", "PICTURES").start()
        if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroy()
        File(process.inputStream.bufferedReader().readText().trim()).takeIf { it.isAbsolute }
    }.getOrNull() ?: usual
}
