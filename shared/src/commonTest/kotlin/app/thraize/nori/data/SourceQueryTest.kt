package app.thraize.nori.data

import app.thraize.nori.data.source.extractSourceToken
import app.thraize.nori.domain.SourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SourceQueryTest {
    @Test
    fun aFullNameFollowedByASpaceBecomesTheScope() {
        val q = extractSourceToken("webtoon tower of god")!!

        assertEquals(SourceKind.Webtoon, q.kind)
        assertEquals("tower of god", q.text)
        assertEquals(SourceKind.MangaPlus, extractSourceToken("Manga Plus one piece")!!.kind)
        assertEquals("one piece", extractSourceToken("Manga Plus one piece")!!.text)
    }

    @Test
    fun aColonOrAtSignWorksWithShortNamesToo() {
        assertEquals(SourceKind.MangaPill to "berserk", extractSourceToken("pill: berserk")!!.let { it.kind to it.text })
        assertEquals(SourceKind.WeebCentral to "berserk", extractSourceToken("@weeb berserk")!!.let { it.kind to it.text })
        assertEquals(SourceKind.Webtoon to "tower", extractSourceToken("@wt:tower")!!.let { it.kind to it.text })
        assertEquals(SourceKind.MangaDex to "", extractSourceToken("md:")!!.let { it.kind to it.text })
    }

    @Test
    fun nothingHappensUntilTheNameIsFullyTypedAndOrdinaryWordsAreLeftAlone() {
        assertNull(extractSourceToken("webtoon"))        // still typing
        assertNull(extractSourceToken("webt"))
        assertNull(extractSourceToken("weeb berserk"))   // short names need @ or a colon
        assertNull(extractSourceToken("pill bug"))
        assertNull(extractSourceToken("@unknown thing"))
        assertNull(extractSourceToken("berserk webtoon")) // only the front of the query counts
    }

    @Test
    fun theLongestNameWinsSoMangaplusIsNotMistakenForMangadexOrAShortName() {
        assertEquals(SourceKind.MangaPlus, extractSourceToken("mangaplus: x")!!.kind)
        assertEquals(SourceKind.MangaPill, extractSourceToken("mangapill: x")!!.kind)
        assertEquals(SourceKind.WeebCentral, extractSourceToken("weeb central: x")!!.kind)
    }
}
