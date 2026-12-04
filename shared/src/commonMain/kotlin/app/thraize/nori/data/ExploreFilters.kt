package app.thraize.nori.data

import kotlinx.serialization.Serializable

/**
 * Explore's remembered filters. Bookmarks-like: everything is optional and empty means "no
 * restriction". Tag ids may be included or excluded; tapping a chip cycles between the two.
 */
@Serializable
data class ExploreFilters(
    val includedTagIds: Set<String> = emptySet(),
    val excludedTagIds: Set<String> = emptySet(),
    val statuses: Set<String> = emptySet(),
    val demographics: Set<String> = emptySet(),
    val year: Int? = null,
    val contentRatings: Set<String> = emptySet(),
) {
    /** How many restrictions are active, shown on the Filters chip. */
    val count: Int
        get() = includedTagIds.size + excludedTagIds.size + statuses.size +
            demographics.size + contentRatings.size + if (year != null) 1 else 0

    val isEmpty: Boolean get() = count == 0
}
