package app.thraize.nori.di

import android.content.Context
import app.thraize.nori.core.media.AndroidMediaSaver
import app.thraize.nori.core.media.MediaSaver
import app.thraize.nori.core.ui.AndroidAppIconSwitcher
import app.thraize.nori.core.ui.AppIconSwitcher
import app.thraize.nori.core.storage.AppDirs
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.dsl.module

fun androidModule(context: Context) = module {
    single<FileSystem> { FileSystem.SYSTEM }
    single<MediaSaver> { AndroidMediaSaver(context) }
    single<AppIconSwitcher> { AndroidAppIconSwitcher(context) }
    single {
        AppDirs(
            data = context.filesDir.absolutePath.toPath(),
            cache = context.cacheDir.absolutePath.toPath(),
        )
    }
}
