# Nori — manga reader (Android + iOS)

A refined, icon-first manga reader that aggregates several sources at once (MangaDex, MANGA Plus, WEBTOON; AniList for scores), built with Kotlin Multiplatform +
Compose Multiplatform. **No accounts.** Library, progress, history, settings and saved chapters live on the device.
App id: `app.thraize.nori`.

## Decisions
| Topic | Decision |
|---|---|
| Platforms | Android + iOS from one codebase (KMP + Compose Multiplatform) |
| Accounts | None. No MangaDex login (public OAuth clients don't exist yet anyway) |
| Mature content | Hidden by default (`safe` + `suggestive`). Explicit 18+ opt-in in You |
| Look | Editorial and quiet: warm paper canvas, serif display type, hairline borders, muted pastels. Light and dark (System / Light / Dark) |
| Navigation | Floating icon-only dock: Home, Explore, Library, Offline, You |
| Text | Minimal but useful: names on headings, chapter rows, buttons that need a verb; icons everywhere else |

## Status
| Area | State |
|---|---|
| Home (carousel + rails), Explore (search, sort, infinite scroll), Library (local bookmarks), You (settings) | done |
| Detail: stats, tags, chapters with group credit, resume, offline fallback | done |
| Offline: save chapters, multi-select + drag-select, Offline tab, resume after restart, read with no network | done |
| Reader: Scroll / Swipe / Flip with paper physics (top/bottom corner curls, straight crease from the middle, hold midway), Flip only offered when pages fit the screen, 1 or 2 pages, side-by-side or stacked, cover-alone or paired, LTR/RTL, zoom, auto-hiding controls | done |
| Theme: dark mode toggle, new app icon (Android adaptive + iOS asset) | done |
| iOS | Builds and runs on a physical iPhone 11 (Personal Team signing, `iosApp/project.yml` via XcodeGen). Not visually verified from here; no simulator runtime installed |
| Downloads keep running in the background / when the app is closed | **not yet** (runs while the app process is alive; interrupted chapters resume from the Offline tab) |
| Aggregator | Every source feeds the same lists at once, no source selector. Home "Trending" interleaves all sources plus a rail per source; Explore search merges name matches from all; Detail offers "Read on X" when a title has nothing readable here. Each cover/hero shows a tiny round source icon (a colour + glyph drawn in-app, no logos); Detail shows icon + name, and a small round source icon with a chevron badge sits top-right and opens a "Read from" dropdown, only when another source has the exact same title (looked up in the background, cached 30 min). Ids carry their source (`mp-`, `wt-`; bare UUID = MangaDex), so library, progress and saves are source-agnostic. Every request runs in parallel, each with its own timeout (8 s browse, 15 s detail, 25 s chapter/page lists), Home paints as each source answers, and a failing or hung source only drops its own rows. "Surprise me" picks a random source, then a random title, skipping sources that are down. Adding a source = implement `ExtraSource` and add it to the list in `Koin.kt` |
| MANGA Plus | **Switched off** (`NoriConfig.MANGAPLUS_ENABLED = false`): only a handful of free chapters per title, not worth a source yet. Code, parsers and tests stay; flip the flag to bring it back. Saved `mp-` titles show "MANGA Plus is turned off". Ids `mp-<id>` |
| WEBTOON | Originals, free episodes. Browse/search/title/viewer read from the site's HTML (pure parsers, tested), episodes from the mobile JSON endpoint. Image hosts need a `Referer`, added for `pstatic.net` in the shared image client. Ids `wt-<title>` / `wt-<title>-<episode>`. Canvas is skipped |
| AniList | Community scores for every non-MangaDex title (exact-title match only, batched, 30 req/min) |
| Search scope | Explore has a source button beside the search bar (All, one source, or any set) and a chip inside the field; typing a source name first (`webtoon tower`, `@weeb berserk`, `pill: berserk`) becomes the chip. MangaDex filters/sort only show while MangaDex is in scope. Home's generic rows (Trending, Recently updated, Top rated, Complete, genre rows, Manhwa) mix every source; "New" stays MangaDex's. The dock tucks away while a sheet or dialog is open (`HideDockWhile`). The chapter-language button shows only for MangaDex. |
| Library | Shelves (Reading / Plan to read / Completed) and your own lists, set by long-pressing a title; filter chips; unread-count badges (chapter lists fetched in the background, two at a time). Titles that several sources carry merge into one card with stacked source icons |
| Reading | Per-title reader choices (mode, direction, spreads) are remembered for that title; brightness and trim-margins sliders; tap-to-turn zones (Thirds / Edges / Off); Android volume keys; mark read / unread / "read up to here" from chapter selection; very tall pages (>8000 px) are shown in 4096-px bands decoded from the file (Android `BitmapRegionDecoder`, iOS Skia) instead of shrunk. **Band decoding is untested on a device** |
| Source fallback | If a chapter won't load, the reader offers the same chapter number on other sources ("Try on WeebCentral"). The Detail source menu shows each source's chapter count and newest date. A source that just failed is skipped by browsing for 45 s (Retry clears it); You > Sources shows "last worked ... ago" and a per-source switch that mutes its Updates and alerts |
| Discovery | Recent searches under the search bar; a "Recently viewed" row on Home |
| Background | Android: downloads run as a foreground service with a progress notification; new-chapter alerts are one per series, bundled; a Continue-reading home-screen widget. iOS: downloads get a background task plus a BackgroundTasks processing request (iOS decides when it runs); Siri/Shortcuts actions (Continue reading, New chapters, Surprise me). **iOS home-screen widgets are not possible on a free Personal Team (no App Groups).** iOS new-chapter checks still cover MangaDex only |
| Tests | API client, spread layout, image-size headers, fold geometry, MANGA Plus, WEBTOON parsers and source, aggregator fan-out and failure isolation, AniList matching (68 tests); **not yet** covered: DownloadManager, drag-select |

## MangaDex rules we honor
- Credit MangaDex ("Powered by MangaDex" in You) and the scanlation group on every chapter row and the reader header.
- No ads, no paid features. A real `User-Agent` on every request; never a `Via` header.
- ~5 req/s limiter (4/s), 429/5xx backoff; `/at-home/server` limited to 40/min (1.6 s spacing).
- `offset + limit <= 10,000`. `includes[]` expansion and batched statistics instead of per-title calls.
- Images use a bare client (no auth/extra headers); every image load is reported to `api.mangadex.network/report`;
  a failed page refreshes the at-home URL and retries.
- Group-removal-request blocklist: **still to do**.

## MANGA Plus (unofficial) and AniList rules we honor
- MANGA Plus has no public API: this is the web reader's own protobuf API (`jumpg-webapi.tokyo-cdn.com`), so it can change
  or break at any time. Read-only, 1 request/s, a real `User-Agent`, per-session `SESSION-TOKEN`.
- Only chapters MANGA Plus serves free (first + latest window). Subscription-only chapters answer "Invalid user" and are never requested.
- Pages are XOR-scrambled with a per-page hex key and need the `Plus-Vw-Token` header; MANGA Plus page loads are never reported to MD@Home.
- Credit "MANGA Plus by SHUEISHA" and AniList in You; the chapter group reads "MANGA Plus". **Check SHUEISHA's terms before a public release.**
- AniList: no account, 30 req/min, exact-title matches only (a spin-off must not lend its score to the series).

## Other sources evaluated (not built)
Probed live with plain requests, no login:
- **MangaPill, WeebCentral:** work end to end (1,217 / 1,200 One Piece chapters, images load) but they serve unlicensed copies of licensed series, so they are the highest legal risk and are deliberately **not** in the app.
- **Tapas:** works (ranking JSON, episode JSON, HTML pages), but most series are wait-or-pay (3 of the first 20 episodes free on a top title), image URLs are signed and need `Referer: https://m.tapas.io/`.
- **MangaUp! Global:** browse works unauthenticated (protobuf), but page images are AES-encrypted per page (key + iv in the viewer response), so it needs a crypto implementation on both platforms and many chapters are paid.
- **Taddy** (documented GraphQL, legit) needs a developer key; not built.

## Known limitations / next
- Many mainstream titles are licensed and have no readable chapters on MangaDex; Detail offers "Read on MANGA Plus" when the same title is there.
- MANGA Plus: Explore filters/sort apply to MangaDex only; no genre browse for MANGA Plus yet; chapter page counts are unknown until opened.
- Webtoon pages taller than ~8000px are downscaled to fit the GPU texture limit (otherwise they'd draw blank).
  Proper fix: tile very tall pages.
- No genre/tag filters in Explore yet; Updates (new chapters for library titles) not built.
- Background downloads (Android foreground service / iOS background session).
- Group blocklist, backup/export of local data, store assets.

## Architecture notes
- `shared/` (commonMain: data, domain, UI; androidMain/iosMain: platform modules), `androidApp/`, `iosApp/`.
- Ktor client + kotlinx.serialization; Coil 3 on a bare Ktor client; Koin; okio for files; JSON documents with atomic writes
  (settings, library, progress, one manifest per saved manga).
- Reader pipeline: at-home → `ChapterSession` → `PageFetcher` (writes files, reports to MD@Home) → reader cache or saved folder →
  every mode renders local files. Spreads/pairs are a pure model (`ReaderLayout.kt`, unit-tested); the fold is `PaperFold.kt`.
- Build with JDK 21 (system default may be newer).
