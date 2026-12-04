package app.thraize.nori.feature.updates

import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaStatus
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class GroupUpdatesTest {
    private val today = LocalDate(2026, 12, 3)

    private fun manga(id: String) = Manga(
        id = id, title = "Title $id", description = "", coverFile = null, authors = emptyList(),
        status = MangaStatus.Ongoing, year = null, contentRating = ContentRating.Safe, tags = emptyList(),
        originalLanguage = "ja",
    )

    private fun item(mangaId: String, number: String, at: String, new: Boolean = false) = UpdateItem(
        manga = manga(mangaId),
        chapter = Chapter(
            id = "$mangaId-$number", mangaId = mangaId, volume = null, number = number, title = null,
            pages = 10, publishedAt = at, group = null, language = "en",
        ),
        isNew = new,
    )

    @Test
    fun oneCardPerStoryWithItsChaptersNewestFirst() {
        val sections = groupUpdates(
            listOf(
                item("a", "1", "2026-12-03T08:00:00+00:00"),
                item("a", "2", "2026-12-03T10:00:00+00:00", new = true),
                item("b", "9", "2026-12-03T09:00:00+00:00"),
            ),
            today,
        )
        assertEquals(1, sections.size)
        assertEquals(listOf("a", "b"), sections.single().groups.map { it.manga.id }) // a's newest is later
        val a = sections.single().groups.first()
        assertEquals(listOf("2", "1"), a.chapters.map { it.chapter.number })
        assertEquals(1, a.newCount)
    }

    @Test
    fun storiesAreFiledUnderTheDayOfTheirNewestChapter() {
        val sections = groupUpdates(
            listOf(
                item("a", "5", "2026-12-03T01:00:00+00:00"), // today
                item("b", "3", "2026-12-02T23:00:00+00:00"), // yesterday
                item("c", "7", "2026-11-30T12:00:00+00:00"), // this week
                item("d", "1", "2026-11-10T12:00:00+00:00"), // this month
                item("e", "1", "2026-05-10T12:00:00+00:00"), // earlier
            ),
            today,
        )
        assertEquals(listOf("Today", "Yesterday", "This week", "This month", "Earlier"), sections.map { it.label })
    }

    @Test
    fun aMissingDateFallsIntoEarlier() {
        val undated = UpdateItem(
            manga("z"),
            item("z", "1", "x").chapter.copy(publishedAt = null),
            isNew = false,
        )
        assertEquals("Earlier", groupUpdates(listOf(undated), today).single().label)
    }
}
