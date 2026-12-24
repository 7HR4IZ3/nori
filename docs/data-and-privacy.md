# Data and privacy

Nori has **no accounts and no backend of its own**. Nothing about you is sent to a server we run, because there isn't one. There are no ads, analytics or trackers.

## What's stored on the device

All in the app's data directory (private to the app on Android and iOS), as small JSON documents written atomically (temp file, then move), so a crash mid-write can't corrupt them. An unreadable file resets to defaults rather than crashing on launch.

| File | Contents |
|---|---|
| `settings.json` | Theme, image quality, mature-content opt-in, reader defaults, per-source switches |
| `library.json`, `shelves.json`, `bookmarks.json` | Your library, shelves and lists |
| `progress.json` | Read chapters and resume points |
| `title-prefs.json` | Per-title reader choices (not written for incognito titles) |
| `recent.json`, `search-history.json` | Recently viewed titles and recent searches |
| `stats.json` | Local reading stats: time read, chapters, per-title and per-day tallies |
| `downloads/<mangaId>/manifest.json` + page files | Saved chapters, and the pages of imported CBZ / ZIP / PDF files (a cover copy sits beside them) |

The temporary reader cache lives in the OS cache directory (`reader/`) and may be cleared by the OS at any time.

On a computer the files are in your user folder, where other programs you run can read them too:

| | Data | Cache |
|---|---|---|
| Windows | `%APPDATA%\Nori` | `%LOCALAPPDATA%\Nori Cache` |
| Linux | `$XDG_DATA_HOME/nori` (`~/.local/share/nori`) | `$XDG_CACHE_HOME/nori` (`~/.cache/nori`) |

The desktop app also keeps the size and place of its window in the data folder (`window.properties`). Saved pages go to a `Nori` folder in Pictures. Uninstalling the desktop app leaves the data folder in place; delete it by hand to remove everything.

**You → Files & backup** exports all of the documents above except saved chapters into one file (`{"app":"nori","version":1,...}`) and restores from one. Saved chapters and imported files are not part of a backup. On a phone, removing the app removes everything else.

Imported files never leave the device: their names are not sent to AniList or searched for on any site.

## What leaves the device

Only requests made to sources and services to fetch content:

| Destination | Why |
|---|---|
| `api.mangadex.org`, `uploads.mangadex.org`, MD@Home image nodes | Browsing, covers, chapters |
| `api.mangadex.network/report` | Required image success/failure reports for MD@Home (URL and result only) |
| `www.webtoons.com` and its image hosts | WEBTOON content |
| `graphql.anilist.co` | Community scores and "People also read", queried by the title of a non-adult MangaDex or WEBTOON title |
| MangaPill / WeebCentral hosts | Only if those sources remain enabled |

Each request carries a `User-Agent` of the form `Nori/<version> (app.thraize.nori)`. No account identifiers or device identifiers are attached.

## Permissions

- **Android:** network (and network state, so "Wi-Fi only" download-ahead can tell), a foreground service for downloads, and notifications for download progress and new chapters.
- **iOS:** Photos "add only" (to save a page you like), background fetch/processing for chapter checks and downloads, and Face ID (only when the optional app lock is on).
- **Windows and Linux:** none. The app lock and the app-switcher cover don't exist there.

## Mature content

Hidden by default. The opt-in is local, and it controls the content ratings requested from sources.
