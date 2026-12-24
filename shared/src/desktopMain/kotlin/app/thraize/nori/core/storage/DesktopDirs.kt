package app.thraize.nori.core.storage

import okio.Path
import okio.Path.Companion.toPath

/**
 * Where the desktop app keeps its files, following each system's own convention:
 * - Windows: `%APPDATA%\Nori` and `%LOCALAPPDATA%\Nori Cache` (`%LOCALAPPDATA%\Nori` is where the installer puts the app)
 * - Linux: `$XDG_DATA_HOME/nori` and `$XDG_CACHE_HOME/nori` (`~/.local/share` and `~/.cache` by default)
 * - macOS (development only): the usual folders in `~/Library`
 *
 * `NORI_HOME` puts everything in one folder instead, for a portable copy or a throwaway profile.
 */
fun desktopDirs(
    os: DesktopOs = DesktopOs.current,
    home: String = System.getProperty("user.home"),
    env: (String) -> String? = System::getenv,
): AppDirs {
    fun folder(name: String): Path? = env(name)?.takeIf { it.isNotBlank() }?.toPath()?.takeIf { it.isAbsolute }
    folder("NORI_HOME")?.let { return AppDirs(data = it / "data", cache = it / "cache") }
    val user = home.toPath()
    return when (os) {
        DesktopOs.Windows -> AppDirs(
            data = (folder("APPDATA") ?: (user / "AppData" / "Roaming")) / "Nori",
            cache = (folder("LOCALAPPDATA") ?: (user / "AppData" / "Local")) / "Nori Cache",
        )
        DesktopOs.MacOs -> AppDirs(
            data = user / "Library" / "Application Support" / "Nori",
            cache = user / "Library" / "Caches" / "Nori",
        )
        DesktopOs.Linux -> AppDirs(
            data = (folder("XDG_DATA_HOME") ?: (user / ".local" / "share")) / "nori",
            cache = (folder("XDG_CACHE_HOME") ?: (user / ".cache")) / "nori",
        )
    }
}

enum class DesktopOs {
    Windows, MacOs, Linux;

    companion object {
        val current: DesktopOs = System.getProperty("os.name").lowercase().let {
            when {
                it.startsWith("windows") -> Windows
                it.startsWith("mac") -> MacOs
                else -> Linux
            }
        }
    }
}
