# Data and privacy

Nori has **no accounts and no backend of its own**. Nothing about you is sent to a server we run, because there isn't one. There are no ads, analytics or trackers.

## What's stored on the device

All in the app's private data directory, as small JSON documents written atomically (temp file, then move), so a crash mid-write can't corrupt them. An unreadable file resets to defaults rather than crashing on launch.

| File | Contents |
|---|---|
| `settings.json` | Theme, image quality, mature-content opt-in, reader defaults, per-source switches |
| `library.json`, `shelves.json`, `bookmarks.json` | Your library, shelves and lists |
| `progress.json` | Read chapters and resume points |
| `title-prefs.json` | Per-title reader choices |
| `recent.json`, `search-history.json` | Recently viewed titles and recent searches |
| `stats.json` | Local reading stats |
| `downloads/<mangaId>/manifest.json` + page files | Saved chapters |

The temporary reader cache lives in the OS cache directory (`reader/`) and may be cleared by the OS at any time.

There is no backup or export yet, so removing the app removes this data.

## What leaves the device

Only requests made to sources and services to fetch content:

| Destination | Why |
|---|---|
| `api.mangadex.org`, `uploads.mangadex.org`, MD@Home image nodes | Browsing, covers, chapters |
| `api.mangadex.network/report` | Required image success/failure reports for MD@Home (URL and result only) |
| `www.webtoons.com` and its image hosts | WEBTOON content |
| `graphql.anilist.co` | Community scores, queried by title |
| MangaPill / WeebCentral hosts | Only if those sources remain enabled |

Each request carries a `User-Agent` of the form `Nori/<version> (app.thraize.nori)`. No account identifiers or device identifiers are attached.

## Permissions

- **Android:** network, a foreground service for downloads, and notifications for download progress and new chapters.
- **iOS:** Photos "add only" (to save a page you like), and background fetch/processing for chapter checks and downloads.

## Mature content

Hidden by default. The opt-in is local, and it controls the content ratings requested from sources.
