# Roadmap

Current version: **0.1.0**.

## Done

**Reading**
- Home, Explore, Library (shelves, lists, sort), Updates, Offline, You
- Detail: stats, tags and source labels you can tap to browse more, chapters with group credit, resume, source switching, offline fallback, "People also read" from AniList
- Reader: Scroll, Swipe, Flip with paper physics; spreads; zoom; per-title options; tall-page tiling
- **Continuous** reading (the next chapter flows straight on) and **merged chapters** (21, 21.1 and 21.5 read as one, with a small note of the parts)
- **Auto-read** with a speed slider: a steady scroll in Scroll mode, timed page turns in Swipe, and the paper turn in Flip
- Reader tint that follows the system theme (paper by day, dim by night)
- Long-press menus on chapters (with a first-page preview) and on titles
- Browse pages for every Home rail, tag and source, with load-more, a source filter and pull to refresh
- Home sections: trending hero, new chapters, source and genre chips, and an "Expected today" row from each title's release rhythm
- Paste a link to a title in search to open it

**Offline and files**
- Saves with multi-select and drag-select; resume after restart
- Download ahead as you read (Wi-Fi only if you like) and delete a chapter after it is read
- **Import CBZ, ZIP and PDF**: volumes imported one by one gather under one title; they read and list like saved chapters
- Backup and restore of library, progress, bookmarks, lists and settings to one file

**Sources and requests**
- MangaDex, WEBTOON, optional MANGA Plus, with isolation and health tracking; AniList scores for the others
- Per-source disk cache, shared in-flight requests and load-saving rules (see [Sources](sources.md#keeping-requests-down))
- MangaDex **scanlation-group blocklist**: hide a group from a chapter's menu, bring it back in You
- An opt-in mode with extra adult-only sources and its own privacy options (app-switcher cover, Face ID or passcode lock, incognito), kept out of the library, history and stats of the normal app

**Platform**
- Android background downloads, bundled new-chapter alerts and a home-screen widget
- iOS background downloads, Siri/Shortcuts actions and quick actions
- **Windows and Linux app**: portable builds from any system, installers from their own, a layout of its own with a sidebar and right-click menus, keyboard and mouse control
- Light and dark themes, app icon, reading stats with a yearly recap

## Not yet

| Item | Notes |
|---|---|
| Store assets and a release pipeline | Screenshots, listing text, signing |
| iOS new-chapter checks for non-MangaDex sources | Currently MangaDex only |
| iOS home-screen widget | Needs App Groups, so a paid developer account |
| iOS volume-key page turning | Code and diagnostics are in; the key events did not reach the reader on the test iPhone |
| Desktop: a check on a real Windows machine | Runs on macOS and Linux; the Windows build has not been started on Windows yet |
| Desktop: trained panel detector | LiteRT has no desktop build for the JVM; needs the model in another format (ONNX) |
| Desktop: signing, background new-chapter alerts | An unsigned `Nori.exe` triggers SmartScreen |
| Web build | Compose for Web is possible; sources need a proxy because they do not allow browser requests |
| MANGA Plus genre browse, page counts | Only relevant if the source is re-enabled |
| Tests for `DownloadManager` and drag-select | |
| Device verification | Tall-page band decoding, PDF import on iOS (PDFKit) and Android (PdfRenderer) |
| Decision on MangaPill / WeebCentral | Legal risk, see [Sources](sources.md#mangapill-and-weebcentral) |
| Licence | None chosen yet |

## Ideas considered

Tapas, MangaUp! Global and Taddy were evaluated and left out. See [Sources](sources.md#evaluated-not-built).
