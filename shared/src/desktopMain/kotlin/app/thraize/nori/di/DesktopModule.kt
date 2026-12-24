package app.thraize.nori.di

import app.thraize.nori.core.files.DesktopPdfPages
import app.thraize.nori.core.files.DesktopPlatformFiles
import app.thraize.nori.core.files.PdfPages
import app.thraize.nori.core.files.PlatformFiles
import app.thraize.nori.core.media.DesktopMediaSaver
import app.thraize.nori.core.media.MediaSaver
import app.thraize.nori.core.storage.AppDirs
import app.thraize.nori.core.ui.AppIconSwitcher
import app.thraize.nori.core.ui.Biometrics
import app.thraize.nori.core.ui.DesktopAppIconSwitcher
import app.thraize.nori.core.ui.DesktopBiometrics
import app.thraize.nori.core.ui.DesktopPrivacyScreen
import app.thraize.nori.core.ui.PrivacyScreen
import app.thraize.nori.core.util.DesktopNetworkMonitor
import app.thraize.nori.core.util.NetworkMonitor
import okio.FileSystem
import org.koin.dsl.module

fun desktopModule(dirs: AppDirs, icon: DesktopAppIconSwitcher) = module {
    single<FileSystem> { FileSystem.SYSTEM }
    single { dirs }
    single<MediaSaver> { DesktopMediaSaver() }
    single<AppIconSwitcher> { icon }
    single<NetworkMonitor> { DesktopNetworkMonitor() }
    single<PrivacyScreen> { DesktopPrivacyScreen() }
    single<Biometrics> { DesktopBiometrics() }
    single<PdfPages> { DesktopPdfPages() }
    single<PlatformFiles> { DesktopPlatformFiles(get<AppDirs>().cache / "picked") }
}
