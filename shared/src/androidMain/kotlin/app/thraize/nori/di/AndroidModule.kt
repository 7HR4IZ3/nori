package app.thraize.nori.di

import android.content.Context
import app.thraize.nori.core.media.AndroidMediaSaver
import app.thraize.nori.core.media.MediaSaver
import app.thraize.nori.core.ui.AndroidAppIconSwitcher
import app.thraize.nori.core.files.AndroidPlatformFiles
import app.thraize.nori.core.files.AndroidPdfPages
import app.thraize.nori.core.files.PdfPages
import app.thraize.nori.core.files.PlatformFiles
import app.thraize.nori.core.ui.AndroidBiometrics
import app.thraize.nori.core.ui.AndroidPrivacyScreen
import app.thraize.nori.core.ui.AppIconSwitcher
import app.thraize.nori.core.ui.Biometrics
import app.thraize.nori.core.ui.PrivacyScreen
import app.thraize.nori.core.util.AndroidNetworkMonitor
import app.thraize.nori.core.util.NetworkMonitor
import app.thraize.nori.core.storage.AppDirs
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.dsl.module

fun androidModule(context: Context) = module {
    single<FileSystem> { FileSystem.SYSTEM }
    single<MediaSaver> { AndroidMediaSaver(context) }
    single<AppIconSwitcher> { AndroidAppIconSwitcher(context) }
    single<NetworkMonitor> { AndroidNetworkMonitor(context) }
    single<PrivacyScreen> { AndroidPrivacyScreen() }
    single<Biometrics> { AndroidBiometrics(context) }
    single<PdfPages> { AndroidPdfPages() }
    single<PlatformFiles> { AndroidPlatformFiles(context, get<AppDirs>().cache / "picked") }
    single {
        AppDirs(
            data = context.filesDir.absolutePath.toPath(),
            cache = context.cacheDir.absolutePath.toPath(),
        )
    }
}
