package app.thraize.nori.data

import app.thraize.nori.data.remote.AniListApi
import app.thraize.nori.data.remote.bestAniListMatch
import app.thraize.nori.data.remote.normalizeTitle
import kotlin.time.Duration.Companion.hours

/** One suggestion: a title other readers of the one you are looking at also liked. It is AniList's, not any source's. */
data class Recommendation(
    val id: Int,
    val title: String,
    val cover: String?,
    /** AniList's average score out of 100. */
    val score: Int?,
)

/**
 * "People also read": AniList's own recommendations for a title, found by its exact name (so a wrong series is never
 * suggested for). It is asked for when you tap for it, costs two requests, and is remembered for half a day.
 * A suggestion is not on any source yet: tapping one searches the sources for it.
 */
class Recommender(private val api: AniListApi) {
    private val cache = TtlCache<String, List<Recommendation>>(12.hours)

    suspend fun forTitle(title: String, allowAdult: Boolean): List<Recommendation> {
        val key = "${normalizeTitle(title)}|$allowAdult"
        if (key.startsWith("|")) return emptyList()
        return cache.getOrLoad(key) {
            val match = bestAniListMatch(title, api.search(listOf(title)).firstOrNull().orEmpty())
                ?: return@getOrLoad emptyList()
            api.recommendations(match.id)
                .filter { (allowAdult || !it.isAdult) && it.format != "NOVEL" }
                .mapNotNull { media ->
                    val name = media.title.english ?: media.title.romaji ?: media.title.native ?: return@mapNotNull null
                    Recommendation(media.id, name, media.coverImage?.large, media.averageScore)
                }
                .distinctBy { it.id }
        }
    }
}
