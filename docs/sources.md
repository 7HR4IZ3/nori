# Sources

Nori treats every source as feeding the same lists. There is no "pick a source" screen. The repository queries all enabled sources in parallel and merges the answers.

## How aggregation works

- **Ids carry their source.** A bare UUID is MangaDex. Other sources use a prefix (`SourceKind` in `domain/Model.kt`), so the library, progress and saved chapters are source-agnostic.

  | Source | Id prefix |
  |---|---|
  | MangaDex | *(none)* |
  | MANGA Plus | `mp-` |
  | WEBTOON | `wt-` (`wt-<title>`, `wt-<title>-<episode>`) |
  | MangaPill | `pl-` |
  | WeebCentral | `wc-` |
  | Imported files | `lc-` (read from the device, never browsed, searched or sent to a site) |
  | Adult-only sources | `nh-`, `om-` (only exist while a hidden setting is on; kept out of the library, history, stats and AniList lookups of the normal app) |

- **Parallel, isolated.** Each request has its own timeout: 8 s browse, 15 s detail, 25 s chapter and page lists. Home paints as each source answers. A failing or hung source only loses its own rows.
- **Duplicates.** Titles several sources carry merge into one Library card with stacked source icons (`MergeDuplicates.kt`). Detail shows a "Read from" menu when another source has the exact same title. That lookup runs in the background and is cached for 30 minutes.
- **Scoping.** Explore has a source button (All, one, or any set). Typing a source name first becomes a chip: `webtoon tower`, `@weeb berserk`, `pill: berserk` (`SourceQuery.kt`). MangaDex filters and sort only show while MangaDex is in scope.
- **Scores.** AniList scores are attached to non-MangaDex titles by exact-title match only, batched at 30 requests per minute. A spin-off never borrows its parent's score.

## Source health and fallback

`SourceHealth` learns whether each source is answering from calls the app already makes, so it costs no extra requests.

- A source that just failed is skipped by browsing for **45 s**. Retry clears it.
- **You → Sources** shows state, the reason, and "last worked … ago". A per-source switch mutes that source's Updates and alerts. **Check now** probes on demand.
- If a chapter won't load, the reader offers the same chapter number on other sources ("Try on …"). Detail's source menu shows each source's chapter count and newest date.

## Keeping requests down

Every source is a site we do not own, so the app asks as rarely as it can. In the order a request meets them:

1. **Shared in flight.** Callers that ask for the same thing at the same moment share one request (`SingleFlight`, used by `TtlCache`, `HtmlFetcher` and `MangaDexApi`). Home used to send the same genre request twice from two rows.
2. **In memory** (`TtlCache`): a few minutes, per source and in the repository.
3. **On disk** (`ResponseCache`, one folder per source under the OS cache directory, trimmed to 60 MB): answers survive a relaunch. Lifetimes are in `CacheTtl`:

   | Kind | Kept for |
   |---|---|
   | Popular / newest / genre lists | 15 min |
   | Search results | 10 min |
   | A title's details | 2 h |
   | A title's chapter list (where new chapters appear) | 20 min |
   | Tag dictionaries, CDN settings | 24 h |

   A stale answer is re-checked with the server's `ETag` / `Last-Modified` when it sent one (a 304 is nearly free). **As of December 2026 none of MangaDex, nhentai, Omega Scans or WeebCentral send either header**, so in practice the saving is the lifetimes above: nothing is asked inside them, and a stale answer is simply fetched again.
4. **Never stored:** a chapter's page list and image URLs (they are short-lived or can change, e.g. an Omega Scans paywall), MangaDex `/at-home/server`, and images.
5. **At-home is shared:** the chapter preview, the reader and the downloader share one `/at-home/server` answer for 10 minutes (it is limited to 40 a minute). A failed page asks again (`fresh = true`).
6. **Images:** covers and thumbnails are kept on disk (256 MB, least recently used first), so scrolling back or relaunching does not download them again. Pages being read are in the reader cache.
7. **Only when wanted:** the "Read from" other-sources search (one search on every other source) runs when the source menu opens, or when a title has nothing to read, not for every title that is opened. Titles from adult-only sources are never sent to AniList.
8. **Search as you type** waits for a second letter and 600 ms of quiet before asking every source.

**Pull to refresh** clears all of the above for every source (`MangaRepository.forgetCaches()`), then reloads.

Source calls, and parsing what comes back, run off the main thread (`MangaRepository.workContext`), so a 2 MB chapter list cannot stall scrolling.

## MangaDex

Primary source, via the public API (`api.mangadex.org`). No login, because public OAuth clients don't exist yet.

Rules the app follows:

- Credit MangaDex ("Powered by MangaDex" in **You**) and the scanlation group on every chapter row and the reader header.
- No ads or paid features. A real `User-Agent` on every request, and never a `Via` header.
- About 4 requests per second, with 429/5xx backoff. `/at-home/server` is limited to 40 per minute, at 1.6 s spacing.
- `offset + limit <= 10,000`. Use `includes[]` expansion and batched statistics instead of per-title calls.
- Images use a bare client. Every image load is reported to `api.mangadex.network/report`. A failed page refreshes the at-home URL and retries.
- **To do:** honor the group-removal-request blocklist.

Mature content defaults to `safe` and `suggestive`. Explicit is an opt-in.

## WEBTOON

Originals with free episodes. Browse, search, title and viewer pages are read from the site's HTML (pure parsers, tested). Episode lists come from the mobile JSON endpoint. The image hosts (`pstatic.net`) require a `Referer`, which the shared image client adds. Canvas is skipped.

## MANGA Plus (off)

Switched off with `NoriConfig.MANGAPLUS_ENABLED = false`. Only a handful of free chapters per title are readable. Code, parsers and tests stay, and flipping the flag brings it back.

If you enable it:

- It uses the web reader's own **unofficial** protobuf API, so it can break at any time. It is read-only, at 1 request per second, with a real `User-Agent` and a per-session `SESSION-TOKEN`.
- Only free chapters are requested. Subscription-only chapters answer "Invalid user" and are never fetched.
- Pages are XOR-scrambled with a per-page hex key and need the `Plus-Vw-Token` header. Its page loads are never reported to MD@Home.
- Credit "MANGA Plus by SHUEISHA". **Check SHUEISHA's terms before a public release.**

## MangaPill and WeebCentral

Both are implemented and registered in `di/Koin.kt`. They serve **unlicensed copies of licensed series**, so they carry the highest legal risk. The roadmap notes say they were meant to stay out of the app. Decide before any public build whether to remove their lines from the `List<ExtraSource>` in `Koin.kt` (and ideally the code).

## Evaluated, not built

| Source | Why not |
|---|---|
| Tapas | Works, but most series are wait-or-pay, and image URLs are signed and need `Referer: https://m.tapas.io/`. |
| MangaUp! Global | Browse works unauthenticated, but page images are AES-encrypted per page and many chapters are paid. |
| Taddy | Legitimate documented GraphQL API, but needs a developer key. |

## Adding a source

1. Create the wire layer under `data/remote/<name>/` (API client and/or HTML parser). Keep parsers pure so they can be tested with captured fixtures.
2. Add an entry to `SourceKind` (`domain/Model.kt`) with a unique id prefix and display title.
3. Implement [`ExtraSource`](../shared/src/commonMain/kotlin/app/thraize/nori/data/source/ExtraSource.kt). At minimum you need `popular`, `latest`, `search`, `manga`, `chapters` and `pages`. `byGenre`, `recent` and `similar` have defaults.
4. Give it a `RateLimiter` interval in `NoriConfig`, and add any CDN `Referer` the image client needs.
   Read through an `HtmlFetcher` with its own `responseCache(...)` in `Koin.kt`, pass a `CacheTtl` on list, search, detail and chapter-list calls (never on page lists), and clear its cache in `forget()`.
5. Register it in `di/Koin.kt` and add it to the `List<ExtraSource>`.
6. Write parser and source tests in `commonTest` using `MockEngine` and saved responses.
7. Credit the source in **You** if its terms ask for it.

Be polite: a real `User-Agent`, conservative rate limits, no paywall or DRM circumvention, and no login-only content.
