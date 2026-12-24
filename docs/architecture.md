# Architecture

Nori is three thin native hosts around one Kotlin Multiplatform module that contains the data layer and the whole Compose UI.

```
┌──────────────────────┐   ┌──────────────────────┐
│ androidApp           │   │ iosApp               │
│ Activity, workers,   │   │ SwiftUI shell,       │
│ widget, manifest     │   │ Shortcuts, Info.plist│
└──────────┬───────────┘   └──────────┬───────────┘
           └────────────┬─────────────┘
                 ┌──────▼───────┐
                 │   :shared    │  commonMain: UI + domain + data
                 │ androidMain  │  iosMain:   platform modules
                 └──────────────┘
```

`desktopApp` is the third host: a window, its keys and the installers for Windows and Linux. Its platform module is `desktopMain`. iOS and desktop both draw with Skia, so their image decoding is shared in `skikoMain`.

The desktop app draws the same screens, arranged for a window. `core/ui/Desk.kt` holds its sizes, and `Desk.roomy` (a computer, in a window of 720dp or more) is what a screen asks before it uses the wide layout; phones and tablets never see it, and a narrower window falls back to the phone's. The sidebar is `components/Sidebar.kt`. `SheetLayer` turns a bottom sheet into a dialog, a menu at the mouse or a side panel. What only a window can do (scrollbars, full screen) comes in through CompositionLocals from `desktopApp`, so `commonMain` needs no extra `expect`. Shortcuts that concern the whole app go through `AppCommands`, those of an open chapter through `ReaderKeys`.

## Module: `shared`

```
app/thraize/nori/
  App.kt              root composable, theme, navigation host
  di/                 Koin modules (Koin.kt = common; AndroidModule / IosModule / DesktopModule = platform)
  domain/             Model.kt (Manga, Chapter, SourceKind…), Language.kt
  data/
    MangaRepository   the single entry point for the UI; fans out to all sources
    remote/           MangaDex, AniList, and one folder per scraped/unofficial source
    source/           ExtraSource interface, SourceHealth, SourceQuery (scoping)
    pages/            ChapterSession, PageFetcher, ReaderCache, ImageSizes
    downloads/        DownloadManager (saved chapters)
    LocalSource, LocalImporter   imported CBZ / ZIP / PDF files, kept as saved chapters under an `lc-` id
    BackupManager     one-file export and restore of the local documents
    *Store.kt         local persistence (library, progress, settings, …)
  feature/            home, explore, genre, detail, library, updates, downloads, reader, you
  core/               config, network, storage, nav, image, media, util, ui (theme, components, icons)
```

### Layers

1. **Remote**: Ktor clients and parsers. Each source turns its own wire format (JSON, protobuf, HTML) into the shared domain model. Parsers are pure functions and unit-tested.
2. **Repository**: `MangaRepository` is the only thing screens talk to. It runs every request across all sources **in parallel**, each with its own timeout, and merges results. A failing or slow source drops only its own rows.
3. **Stores**: small JSON documents written atomically (see [Data and privacy](data-and-privacy.md)).
4. **ViewModels**: one per screen under `feature/`, exposing `StateFlow`s.
5. **UI**: Compose Multiplatform screens and a small component library in `core/ui`.

### Expect/actual boundaries

Anything platform specific sits behind an `expect`/`actual` or a Koin-provided interface:

| Concern | Common | Android | iOS |
|---|---|---|---|
| HTTP engine | Ktor core | OkHttp | Darwin |
| App directories | `AppDirs` | `AndroidModule` | `IosModule` |
| Back handling | `PlatformBackHandler` | Activity back | swipe/edge |
| System bars | `SystemBars` | edge-to-edge | status bar style |
| Tall-page tiling | `TileDecoding` | `BitmapRegionDecoder` | Skia |
| Save to photos | `MediaSaver` | `AndroidMediaSaver` | `IosMediaSaver` |
| Quick actions | `QuickActions` | app shortcuts | `QuickActionBridge`, Shortcuts |
| Background downloads | `DownloadManager` | `DownloadWorker` foreground service | `DownloadsBridge` + BGTasks |
| Files in and out | `PlatformFiles` | document picker, share | `UIDocumentPicker`, share sheet |
| PDF to pages | `PdfPages` | `PdfRenderer` | PDFKit |
| Wi-Fi vs mobile data | `NetworkMonitor` | `ConnectivityManager` | `NWPathMonitor` (Swift) |
| Keep screen on | `KeepScreenOn` | window flag | idle timer |
| App-switcher cover, app lock | `PrivacyScreen`, `Biometrics` | `FLAG_SECURE`, device credential | cover view, Face ID |

## Dependency injection

Koin, configured in [`di/Koin.kt`](../shared/src/commonMain/kotlin/app/thraize/nori/di/Koin.kt). Stores, sources, the repository, the HTTP clients and ViewModels are registered there. Sources are collected into a `List<ExtraSource>`, so adding one needs no other wiring.

## Networking

[`core/network/HttpClients.kt`](../shared/src/commonMain/kotlin/app/thraize/nori/core/network/HttpClients.kt) builds separate clients:

- an **API client** (JSON, real `User-Agent`, retry with backoff on 429/5xx),
- a **bare image client** (no auth or extra headers; adds a `Referer` only where a CDN needs one),
- per-source clients where a site needs its own headers or cookies.

`RateLimiter` spaces requests per source. Intervals live in [`NoriConfig`](../shared/src/commonMain/kotlin/app/thraize/nori/core/config/NoriConfig.kt).

## Navigation

A small in-house stack (`core/nav/Navigator.kt`, `StackHost.kt`) drives five root tabs (Home, Explore, Library, Offline, You) and pushed screens (Detail, Reader, Genre, Updates). The floating dock hides while a sheet or dialog is open (`HideDockWhile`).

## The reader pipeline

```
at-home / site API ──► ChapterSession ──► PageFetcher ──► reader cache  ─┐
                                          (writes files,                 ├─► every reader mode
                                           reports to MD@Home)  saved folder ─┘   renders local files
```

Pages are always written to disk first, either the temporary reader cache or a saved chapter's folder, and the reader renders only local files. That keeps online and offline reading on one code path. More in [Reader](reader.md).

## Testing approach

Pure logic is tested in `commonTest`: parsers, query scoping, the aggregator, reader spread layout (`ReaderLayout.kt`), fold geometry (`PaperFold.kt`), tile math and unread grouping. HTTP is mocked with Ktor `MockEngine`. UI is not unit-tested.
