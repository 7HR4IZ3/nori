package app.thraize.nori.core.config

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * How long a stored answer from a source is reused before the site is asked again (see `ResponseCache`). A stale one is
 * re-checked with the server's ETag where it has one, so these are "how often to even ask", not "how old is too old".
 * Pull to refresh ignores them all. Chapter page lists (the images of a chapter) are never stored.
 */
object CacheTtl {
    /** Popular / newest / genre lists. */
    val LIST = 15.minutes

    /** Search results. */
    val SEARCH = 10.minutes

    /** A title's description, tags and cover: rarely changes. */
    val DETAIL = 2.hours

    /** A title's chapter list: where new chapters show up, so it is asked about more often. */
    val CHAPTERS = 20.minutes

    /** Genre dictionaries, CDN settings. */
    val DICTIONARY = 24.hours
}

object NoriConfig {
    /** MangaDex requires a real, non-spoofed User-Agent on every request. */
    const val USER_AGENT = "Nori/0.1.0 (app.thraize.nori)"
    const val API_BASE = "https://api.mangadex.org"
    const val COVERS_BASE = "https://uploads.mangadex.org/covers"

    /** MangaDex allows ~5 req/s per IP. Stay safely under it. */
    const val MIN_REQUEST_INTERVAL_MS = 250L
    const val MAX_RETRIES = 3

    /** /at-home/server allows 40 requests/min; 1.6s spacing is ~37/min. */
    const val AT_HOME_INTERVAL_MS = 1_600L

    /** MangaDex@Home nodes must be told about every image success/failure. */
    const val MDH_REPORT_URL = "https://api.mangadex.network/report"

    /**
     * MANGA Plus is switched off: only a handful of free chapters per title are readable, which isn't worth a
     * source yet. The code, parsers and tests stay; set this to true to bring it back everywhere.
     */
    const val MANGAPLUS_ENABLED = false

    /** MANGA Plus (SHUEISHA): unofficial web API, same host the public reader uses. */
    const val MANGAPLUS_API = "https://jumpg-webapi.tokyo-cdn.com/api/"
    const val MANGAPLUS_WEB = "https://mangaplus.shueisha.co.jp"

    /** MANGA Plus is polite at one request a second. */
    const val MANGAPLUS_INTERVAL_MS = 1_000L

    const val ANILIST_API = "https://graphql.anilist.co"

    /** AniList allows 30 requests a minute. */
    const val ANILIST_INTERVAL_MS = 2_200L

    /** WEBTOON (Naver): public site, read like a browser. Its image hosts refuse requests without this Referer. */
    const val WEBTOON_WEB = "https://www.webtoons.com/"
    const val WEBTOON_INTERVAL_MS = 700L

    /** MangaPill's image CDN refuses requests without this Referer. */
    const val MANGAPILL_WEB = "https://mangapill.com/"
    const val MANGAPILL_INTERVAL_MS = 800L
    const val WEEBCENTRAL_INTERVAL_MS = 1_200L

    /** nhentai's public v2 API. Read-only and keyless; it asks for a descriptive User-Agent, which every request carries. */
    const val NHENTAI_API = "https://nhentai.net/api/v2"
    const val NHENTAI_INTERVAL_MS = 900L

    /** Omega Scans' public JSON API (the one its own website calls). */
    const val OMEGASCANS_API = "https://api.omegascans.org"
    const val OMEGASCANS_INTERVAL_MS = 700L
}
