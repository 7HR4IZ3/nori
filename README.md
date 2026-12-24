<p align="center">
  <img src="assets/nori-icon.svg" width="112" height="112" alt="Nori app icon">
</p>

<h1 align="center">Nori</h1>

<p align="center">
  A quiet, icon-first manga reader for Android, iOS, Windows and Linux.<br>
  Many sources, one shelf. No accounts, no ads.
</p>

<p align="center">
  <img alt="Kotlin 2.2" src="https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Compose Multiplatform" src="https://img.shields.io/badge/Compose-Multiplatform-4285F4?logo=jetpackcompose&logoColor=white">
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="iOS 16+" src="https://img.shields.io/badge/iOS-16%2B-000000?logo=apple&logoColor=white">
  <img alt="Windows and Linux" src="https://img.shields.io/badge/Desktop-Windows%20%7C%20Linux-5E5C64">
  <img alt="Status: early" src="https://img.shields.io/badge/status-early%20(0.1.0)-orange">
</p>

---

Nori is a manga reader built with **Kotlin Multiplatform** and **Compose Multiplatform**. Android, iOS and the desktop app share one codebase, including the UI. It pulls from several sources at once and shows them as a single catalogue. Your library, reading progress, history, settings and saved chapters stay on your device.

## Contents

- [Features](#features)
- [Sources](#sources)
- [Getting started](#getting-started)
- [Project layout](#project-layout)
- [Documentation](#documentation)
- [Status and known gaps](#status-and-known-gaps)
- [Responsible use](#responsible-use)
- [Contributing](#contributing)

## Features

**Browse and discover**
- **Home**: a carousel plus rails (Trending, Recently updated, Top rated, Complete, genre rows) that mix every source, plus a rail per source and a "Recently viewed" row.
- **Explore**: search with sort, filters and infinite scroll. A source button next to the search bar scopes the search to all sources, one source or a set. You can also type a source name first (`webtoon tower`, `@weeb berserk`) to scope it inline.
- **Aggregation**: when a title has nothing readable on one source, Detail offers "Read from" another source that has the same title.
- **Community scores** from AniList for titles on non-MangaDex sources.
- **Surprise me**: a random source, then a random title.
- **Paste a link** to a title in the search box to open it directly.
- **People also read**: recommendations on a title's page, from AniList.

**Library**
- Shelves (Reading, Plan to read, Completed) and your own lists, set by long-pressing a title.
- Filter chips, unread-count badges, and one merged card for titles that several sources carry.
- Sort by last read, date added, title or unread count.
- New-chapter **Updates**, with per-source mute switches, and an "Expected today" row worked out from each series' release rhythm.
- **Import** a CBZ, ZIP or PDF from your device. Volumes imported one by one gather under one title.
- **Backup and restore** of your library, progress, bookmarks, lists and settings to a single file.
- **Reading stats** with a yearly recap.

**Reader**
- Three modes: **Scroll**, **Swipe** and **Flip**. Flip has paper-curl page-turn physics.
- 1 or 2 pages at a time, side by side or stacked, cover alone or paired, left-to-right or right-to-left.
- Zoom, brightness and trim-margin sliders, tap-to-turn zones (Thirds, Edges, Off), and Android volume-key paging.
- **Continuous** reading flows into the next chapter, and **merged chapters** read 21, 21.1 and 21.5 as one.
- **Auto-read** with a speed slider: it scrolls in Scroll mode, turns pages in Swipe, and uses the paper turn in Flip.
- A reader tint that follows the system theme, or a fixed paper, sepia, gray or dim one.
- Reader choices are remembered per title.
- Very tall webtoon pages are tiled, not shrunk.
- If a chapter won't load, the reader offers the same chapter number on another source.

**Offline**
- Save chapters with multi-select and drag-select, then read them with no network.
- Optionally **download ahead** while you read (Wi-Fi only if you like) and delete a chapter once it is read.
- Android: downloads run as a foreground service with a progress notification.
- iOS: downloads get a background task, and iOS decides when it runs.

**Platform touches**
- Android: a Continue-reading home-screen widget, bundled new-chapter notifications (one per series) and app shortcuts.
- iOS: Siri and Shortcuts actions (Continue reading, New chapters, Surprise me) and long-press quick actions.
- Windows and Linux: a layout made for a window (sidebar, two-pane story and settings pages, right-click menus), keyboard and mouse control ([keys](docs/reader.md#keyboard-and-mouse)), full screen, files dropped on the window to import them, and one folder you can unpack and run.
- Light, dark or system theme. The design uses a warm paper canvas, serif display type and hairline borders.
- Mature content is hidden by default. Explicit 18+ titles are an opt-in in **You**.

## Sources

| Source | Status | Notes |
|---|---|---|
| **MangaDex** | On | Primary source. Public API, no login. See [MangaDex rules we honor](docs/sources.md#mangadex). |
| **WEBTOON** | On | Originals with free episodes. Reads the site's HTML and mobile JSON endpoint. |
| **MangaPill**, **WeebCentral** | In code, **review before shipping** | Mirror sites that serve unlicensed copies of licensed series. See [Responsible use](#responsible-use). |
| **MANGA Plus** | Off (`NoriConfig.MANGAPLUS_ENABLED = false`) | Only a few free chapters per title. Code and tests are kept. |
| **AniList** | Scores only | Exact-title matches, no account. |

Details, rate limits and how to add a source are in [docs/sources.md](docs/sources.md).

## Getting started

You need **JDK 21**, the **Android SDK** (compile SDK 36) and, for iOS, a Mac with **Xcode** and [XcodeGen](https://github.com/yonaskolb/XcodeGen).

```bash
git clone <your-fork-or-remote> nori && cd nori

# Android: build and install a debug build on a connected device or emulator
./gradlew :androidApp:installDebug

# Unit tests (shared module)
./gradlew :shared:testDebugUnitTest
```

For iOS, generate the Xcode project, then run it from Xcode:

```bash
cd iosApp && xcodegen generate && open iosApp.xcodeproj
```

Set your own signing team first (`DEVELOPMENT_TEAM` in `iosApp/project.yml`). The full walkthrough, including JDK pinning and troubleshooting, is in [docs/getting-started.md](docs/getting-started.md).

For Windows and Linux (built from any system, Mac included):

```bash
./gradlew :desktopApp:run                          # run it on this computer
tools/desktop/package-portable.sh windows-x64      # a .zip with Nori.exe, nothing to install
tools/desktop/package-portable.sh linux-x64        # a .tar.gz with bin/Nori
```

Both end up in `desktopApp/build/dist/`. Installers (.msi, .deb, .rpm) are covered in [docs/getting-started.md](docs/getting-started.md#windows-and-linux).

## Project layout

```
shared/       Kotlin Multiplatform module: data, domain and all Compose UI
  commonMain    ~everything: sources, repository, stores, reader, screens
  androidMain   platform bits (file roots, back handler, tile decoding, media saver)
  iosMain       platform bits (same, plus background-download and quick-action bridges)
  desktopMain   platform bits (folders, file dialogs, PDF pages)
  skikoMain     image decoding shared by iOS and desktop
  commonTest    unit tests (parsers, API client, aggregator, request saving, reader layout, fold geometry, import, backup)
androidApp/   Android host: Activity, WorkManager workers, widget, manifest
desktopApp/   Windows and Linux host: window, keys, installers
iosApp/       iOS host: SwiftUI shell, Shortcuts, Info.plist, XcodeGen spec (project.yml)
assets/       App icon sources
tools/        Desktop packaging and the panel-detector scripts
docs/         Documentation
```

## Documentation

| Doc | What's in it |
|---|---|
| [Getting started](docs/getting-started.md) | Toolchain, building, running, testing, signing, troubleshooting |
| [Architecture](docs/architecture.md) | Modules, layers, the reader pipeline, dependency injection, navigation |
| [Sources](docs/sources.md) | Each source, the aggregator, ids, rate limits, adding a source |
| [Reader](docs/reader.md) | Modes, spreads, the paper fold, tall-page tiling, per-title options |
| [Data and privacy](docs/data-and-privacy.md) | What's stored where, what leaves the device, network behaviour |
| [Roadmap](docs/roadmap.md) | What's done, what's missing, what's next |

## Status and known gaps

Nori is at **0.1.0** and under active development.

- iOS builds and runs on a physical iPhone 11 with a free Personal Team. It has not been visually verified in a simulator.
- Tall-page **band decoding is untested on a device**.
- iOS new-chapter checks cover MangaDex only. iOS home-screen widgets are not possible with a free Personal Team (no App Groups).
- iOS volume-key page turning does not work yet.
- PDF import and the tall-page band decoder have not been verified on every device.
- The desktop app runs on Linux and macOS, but nobody has started the Windows build on Windows yet. It isn't signed, so Windows warns before the first start. Panels mode uses the simpler gutter-based finder there, and there are no background new-chapter alerts.
- Tests do not yet cover `DownloadManager` or drag-select.

See the [roadmap](docs/roadmap.md) for the full list.

## Responsible use

Nori is a reader client. It hosts no content. It does not bypass paywalls, DRM or login walls. It only reads what each source serves to anonymous visitors.

- Respect each source's terms and rate limits. The built-in limiters and the on-disk cache exist for that reason.
- MangaDex groups can be hidden from a chapter's long-press menu, and shown again in **You**.
- **Credit and support creators.** Nori shows "Powered by MangaDex", the scanlation group on every chapter, and AniList attribution.
- MangaPill and WeebCentral serve unlicensed copies of licensed series. If you distribute a build, remove or disable them. Check MANGA Plus's terms before enabling it in a public release.
- The panel detectors behind **Panels** mode (ShadowB on Android, [leoxs22/manga-panel-detector-yolo26n](https://huggingface.co/leoxs22/manga-panel-detector-yolo26n) on iOS) derive from AGPL-3.0 YOLO26 weights, and the iOS one was trained on Manga109-s (non-commercial terms). Check them before distributing a build. See [docs/reader.md](docs/reader.md#finding-panels).

## Contributing

Contributions are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first.

## License

No license has been chosen yet. Until one is added, all rights are reserved by the author.
