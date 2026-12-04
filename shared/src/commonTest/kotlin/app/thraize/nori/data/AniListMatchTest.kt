package app.thraize.nori.data

import app.thraize.nori.data.remote.AniListMediaDto
import app.thraize.nori.data.remote.AniListTitleDto
import app.thraize.nori.data.remote.bestAniListMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AniListMatchTest {
    private fun media(
        id: Int,
        english: String? = null,
        romaji: String? = null,
        synonyms: List<String> = emptyList(),
        popularity: Int = 0,
        adult: Boolean = false,
        format: String? = "MANGA",
    ) = AniListMediaDto(
        id = id,
        title = AniListTitleDto(romaji = romaji, english = english),
        synonyms = synonyms,
        format = format,
        popularity = popularity,
        isAdult = adult,
    )

    @Test
    fun anExactTitleMatchesRegardlessOfCaseAndPunctuation() {
        val hit = media(1, english = "Kaiju No. 8", popularity = 100)

        assertEquals(1, bestAniListMatch("KAIJU NO 8", listOf(hit))?.id)
    }

    @Test
    fun aSpinOffIsNotTheSeries() {
        val spinOff = media(2, english = "Kaiju No. 8: Relax", popularity = 1_000)

        assertNull(bestAniListMatch("Kaiju No. 8", listOf(spinOff)))
    }

    @Test
    fun theMostPopularEntrySharingTheNameWins() {
        val obscure = media(3, romaji = "Berserk", popularity = 10)
        val real = media(4, romaji = "Berserk", popularity = 9_000)

        assertEquals(4, bestAniListMatch("Berserk", listOf(obscure, real))?.id)
    }

    @Test
    fun synonymsCountAndNovelsAndAdultEntriesDoNot() {
        assertEquals(5, bestAniListMatch("Wan Pisu", listOf(media(5, romaji = "ONE PIECE", synonyms = listOf("Wan Pisu"))))?.id)
        assertNull(bestAniListMatch("Some Title", listOf(media(6, english = "Some Title", format = "NOVEL"))))
        assertNull(bestAniListMatch("Some Title", listOf(media(7, english = "Some Title", adult = true))))
    }

    @Test
    fun aBlankOrPunctuationOnlyTitleMatchesNothing() {
        assertNull(bestAniListMatch("!!!", listOf(media(8, english = "!!!"))))
    }
}
