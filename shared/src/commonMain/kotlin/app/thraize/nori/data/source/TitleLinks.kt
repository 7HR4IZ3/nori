package app.thraize.nori.data.source

/**
 * The id of a title (the app's own id, with its source prefix) from a link to it on one of the supported sites, or null
 * when the text holds no such link. Lets a pasted address in the search field open the title directly.
 */
fun titleIdFromLink(text: String): String? {
    val t = text.trim()
    if (t.isEmpty()) return null
    for ((pattern, build) in LINKS) {
        val match = pattern.find(t) ?: continue
        return build(match.groupValues[1])
    }
    return null
}

private val LINKS: List<Pair<Regex, (String) -> String>> = listOf(
    Regex("""mangadex\.org/title/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})""") to { id -> id.lowercase() },
    Regex("""nhentai\.net/g/(\d{1,9})""") to { id -> "nh-$id" },
    Regex("""omegascans\.org/series/([A-Za-z0-9][A-Za-z0-9_.-]*)""") to { slug -> "om-$slug" },
    Regex("""weebcentral\.com/series/([0-9A-Z]{26})""") to { id -> "wc-$id" },
    Regex("""mangapill\.com/manga/(\d+)""") to { no -> "pl-$no" },
    Regex("""webtoons\.com/.*[?&]title_no=(\d+)""") to { no -> "wt-$no" },
)
