package app.thraize.nori.di

import app.thraize.nori.core.config.NoriConfig
import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.core.network.createApiClient
import app.thraize.nori.core.network.createImageClient
import app.thraize.nori.core.storage.AppDirs
import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.core.storage.JsonStore
import app.thraize.nori.data.BookmarkData
import app.thraize.nori.data.BookmarkStore
import app.thraize.nori.data.LibraryData
import app.thraize.nori.data.LibraryStore
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.ProgressData
import app.thraize.nori.data.UnreadTracker
import app.thraize.nori.data.RecentData
import app.thraize.nori.data.RecentStore
import app.thraize.nori.data.SearchHistoryData
import app.thraize.nori.data.SearchHistoryStore
import app.thraize.nori.data.ShelfData
import app.thraize.nori.data.ShelfStore
import app.thraize.nori.data.TitlePrefsData
import app.thraize.nori.data.TitlePrefsStore
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.Settings
import app.thraize.nori.data.SettingsData
import app.thraize.nori.data.StatsData
import app.thraize.nori.data.StatsStore
import app.thraize.nori.data.downloads.DownloadManager
import app.thraize.nori.data.pages.PageFetcher
import app.thraize.nori.data.pages.ReaderCache
import app.thraize.nori.data.remote.AniListApi
import app.thraize.nori.data.remote.MangaDexApi
import app.thraize.nori.data.remote.mangaplus.MangaPlusApi
import app.thraize.nori.core.network.createAniListClient
import app.thraize.nori.core.network.createMangaPlusClient
import app.thraize.nori.data.CommunityScores
import app.thraize.nori.data.MangaPlusSource
import app.thraize.nori.data.MangaPillSource
import app.thraize.nori.data.WeebCentralSource
import app.thraize.nori.data.NHentaiSource
import app.thraize.nori.data.AppLock
import app.thraize.nori.data.BackupManager
import app.thraize.nori.data.LocalImporter
import app.thraize.nori.data.LocalSource
import app.thraize.nori.data.NoirMode
import app.thraize.nori.data.Recommender
import app.thraize.nori.data.OmegaScansSource
import app.thraize.nori.data.WebtoonSource
import app.thraize.nori.data.remote.HtmlFetcher
import app.thraize.nori.core.network.createHtmlClient
import app.thraize.nori.data.remote.webtoon.WebtoonApi
import app.thraize.nori.core.network.createWebtoonClient
import app.thraize.nori.data.source.ExtraSource
import app.thraize.nori.data.source.SourceHealth
import app.thraize.nori.feature.detail.DetailViewModel
import app.thraize.nori.feature.downloads.DownloadsViewModel
import app.thraize.nori.feature.explore.ExploreViewModel
import app.thraize.nori.feature.genre.GenreBrowserViewModel
import app.thraize.nori.feature.browse.BrowseViewModel
import app.thraize.nori.feature.home.HomeViewModel
import app.thraize.nori.feature.reader.ReaderViewModel
import app.thraize.nori.feature.updates.UpdatesViewModel
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import okio.FileSystem
import app.thraize.nori.data.remote.ResponseCache
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

val ImageClientQualifier = named("images")

/**
 * One folder of kept answers per source, in the OS-clearable cache directory (so the OS can reclaim it, and a refresh of
 * one source never touches another's). Trimmed once when first used so it cannot grow without bound.
 */
private fun Scope.responseCache(name: String): ResponseCache =
    ResponseCache(get<FileSystem>(), get<AppDirs>().cache / "http" / name).also { it.trim() }

/**
 * Platform modules must provide an [okio.FileSystem] and [AppDirs].
 */
val appModule = module {
    single { AppScope(CoroutineScope(SupervisorJob() + Dispatchers.Default)) }

    single {
        Settings(JsonStore(get(), get<AppDirs>().data / "settings.json", SettingsData.serializer(), SettingsData()), get())
    }
    single {
        StatsStore(JsonStore(get(), get<AppDirs>().data / "stats.json", StatsData.serializer(), StatsData()), get())
    }
    single {
        ProgressStore(JsonStore(get(), get<AppDirs>().data / "progress.json", ProgressData.serializer(), ProgressData()), get(), get())
    }
    single {
        BookmarkStore(JsonStore(get(), get<AppDirs>().data / "bookmarks.json", BookmarkData.serializer(), BookmarkData()), get())
    }
    single {
        LibraryStore(JsonStore(get(), get<AppDirs>().data / "library.json", LibraryData.serializer(), LibraryData()), get())
    }

    single {
        TitlePrefsStore(JsonStore(get(), get<AppDirs>().data / "title-prefs.json", TitlePrefsData.serializer(), TitlePrefsData()), get())
    }
    single {
        SearchHistoryStore(JsonStore(get(), get<AppDirs>().data / "search-history.json", SearchHistoryData.serializer(), SearchHistoryData()), get())
    }
    single {
        RecentStore(JsonStore(get(), get<AppDirs>().data / "recent.json", RecentData.serializer(), RecentData()), get())
    }
    single {
        ShelfStore(JsonStore(get(), get<AppDirs>().data / "shelves.json", ShelfData.serializer(), ShelfData()), get())
    }

    single { RateLimiter(NoriConfig.MIN_REQUEST_INTERVAL_MS) }
    single { MangaDexApi(createApiClient(), get(), cache = responseCache("mangadex")) }
    single<HttpClient>(ImageClientQualifier) { createImageClient() }
    single { PageFetcher(get(ImageClientQualifier), get(), get()) }
    single { ReaderCache(get(), get()) }
    single { MangaPlusApi(createMangaPlusClient(), RateLimiter(NoriConfig.MANGAPLUS_INTERVAL_MS)) }
    single { AniListApi(createAniListClient(), RateLimiter(NoriConfig.ANILIST_INTERVAL_MS)) }
    single { MangaPlusSource(get(), get()) }
    single { CommunityScores(get()) }
    single { Recommender(get()) }
    // Every non-MangaDex source. Adding one here is all the aggregator needs.
    single { WebtoonApi(createWebtoonClient(), RateLimiter(NoriConfig.WEBTOON_INTERVAL_MS), responseCache("webtoon")) }
    single { WebtoonSource(get(), get()) }
    single(named("mangapill")) { HtmlFetcher(createHtmlClient(), RateLimiter(NoriConfig.MANGAPILL_INTERVAL_MS), responseCache("mangapill")) }
    single(named("weebcentral")) { HtmlFetcher(createHtmlClient(), RateLimiter(NoriConfig.WEEBCENTRAL_INTERVAL_MS), responseCache("weebcentral")) }
    single { MangaPillSource(get(named("mangapill"))) }
    single { WeebCentralSource(get(named("weebcentral"))) }
    // Noir-only sources: they are in this list always, and the repository only shows them while Noir mode is on.
    single(named("nhentai")) { HtmlFetcher(createHtmlClient(), RateLimiter(NoriConfig.NHENTAI_INTERVAL_MS), responseCache("nhentai")) }
    single(named("omegascans")) { HtmlFetcher(createHtmlClient(), RateLimiter(NoriConfig.OMEGASCANS_INTERVAL_MS), responseCache("omegascans")) }
    single { NHentaiSource(get(named("nhentai"))) }
    single { OmegaScansSource(get(named("omegascans"))) }
    single { NoirMode(get(), get(), get()) }
    single { AppLock(get(), get()) }
    single { BackupManager(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single<List<ExtraSource>> {
        listOfNotNull(
            if (NoriConfig.MANGAPLUS_ENABLED) get<MangaPlusSource>() else null,
            get<WebtoonSource>(),
            get<MangaPillSource>(),
            get<WeebCentralSource>(),
            get<NHentaiSource>(),
            get<OmegaScansSource>(),
        )
    }
    single { SourceHealth() }
    single { UnreadTracker(get()) }
    // Imported files: read through the saved-chapters store, which needs the repository, so the store is looked up on first use.
    single { LocalSource(lazy { get<DownloadManager>() }) }
    single { MangaRepository(get(), get(), get<List<ExtraSource>>(), get(), get(), local = get<LocalSource>()) }
    single { DownloadManager(get(), get(), get(), get(), get(), get()) }
    single { LocalImporter(get(), get(), get<DownloadManager>(), get(), get(), get()) }

    viewModelOf(::HomeViewModel)
    viewModelOf(::UpdatesViewModel)
    viewModelOf(::ExploreViewModel)
    viewModelOf(::GenreBrowserViewModel)
    viewModel { params -> BrowseViewModel(params[0], get()) }
    viewModelOf(::DownloadsViewModel)
    viewModel { params -> DetailViewModel(params.get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModel { params ->
        ReaderViewModel(params[0], params[1], params[2], get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get())
    }
}

/** Safe to call more than once (Android Application + iOS entry point). */
fun initNoriKoin(platform: Module) {
    if (KoinPlatform.getKoinOrNull() == null) {
        startKoin { modules(appModule, platform) }
        KoinPlatform.getKoin().get<ReaderCache>().trimAtLaunch()
    }
}
