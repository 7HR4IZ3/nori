package app.thraize.nori.di

import app.thraize.nori.core.media.IosMediaSaver
import app.thraize.nori.core.media.MediaSaver
import app.thraize.nori.core.ui.AppIconSwitcher
import app.thraize.nori.core.ui.IosAppIconSwitcher
import app.thraize.nori.core.storage.AppDirs
import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.dsl.module
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

@OptIn(ExperimentalForeignApi::class)
private fun directory(kind: NSSearchPathDirectory): String {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = kind,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    return requireNotNull(url?.path) { "Could not resolve directory $kind" }
}

fun iosModule() = module {
    single<FileSystem> { FileSystem.SYSTEM }
    single<MediaSaver> { IosMediaSaver() }
    single<AppIconSwitcher> { IosAppIconSwitcher() }
    single { AppDirs(data = directory(NSApplicationSupportDirectory).toPath(), cache = directory(NSCachesDirectory).toPath()) }
}
