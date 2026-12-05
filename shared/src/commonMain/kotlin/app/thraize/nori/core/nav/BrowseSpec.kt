package app.thraize.nori.core.nav

import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.SourceKind

/** What a browse page lists. Every one of them loads more as you scroll to the bottom. */
sealed interface BrowseSpec {
    val title: String

    /** One tag or genre, across every source that has it (a source is picked at the top right; all by default). */
    data class Tag(val name: String, val tagId: String? = null) : BrowseSpec {
        override val title: String get() = name
    }

    /** A text search across every source (what tapping a "People also read" suggestion does). */
    data class Search(val query: String) : BrowseSpec {
        override val title: String get() = query
    }

    /** Everything one MangaDex author wrote or drew. */
    data class Author(val name: String, val id: String) : BrowseSpec {
        override val title: String get() = "By $name"
    }

    /** Everything one source has: popular or newest first. */
    data class Source(val kind: SourceKind) : BrowseSpec {
        override val title: String get() = kind.title
    }

    /**
     * A row from Home or a title page opened as a page. It starts with the titles the row had; where the row has a
     * feed behind it (Trending, Updated, a genre...) more are loaded below them.
     */
    data class Section(
        val id: String,
        override val title: String,
        val items: List<Manga>,
        /** The tag this row is "more like": loading more continues with that tag across sources. */
        val like: Tag? = null,
        /** A title to leave out (the one a "More like this" row belongs to). */
        val exclude: String? = null,
    ) : BrowseSpec
}
