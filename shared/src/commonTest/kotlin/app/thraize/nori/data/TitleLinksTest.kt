package app.thraize.nori.data

import app.thraize.nori.data.source.titleIdFromLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TitleLinksTest {
    @Test
    fun linksToEachSupportedSiteBecomeOurTitleIds() {
        assertEquals(
            "32d76d19-8a05-4db0-9fc2-e0b0648fe9d0",
            titleIdFromLink("https://mangadex.org/title/32D76D19-8A05-4DB0-9FC2-E0B0648FE9D0/berserk"),
        )
        assertEquals("nh-703019", titleIdFromLink("https://nhentai.net/g/703019/"))
        assertEquals("om-milf-hunting-in-another-world", titleIdFromLink("https://omegascans.org/series/milf-hunting-in-another-world"))
        assertEquals("wc-01J76XY7E9FNDZ1DBBM6PBJPFK", titleIdFromLink("https://weebcentral.com/series/01J76XY7E9FNDZ1DBBM6PBJPFK/One-Piece"))
        assertEquals("pl-2", titleIdFromLink("https://mangapill.com/manga/2/one-piece"))
        assertEquals("wt-95", titleIdFromLink("https://www.webtoons.com/en/fantasy/tower-of-god/list?title_no=95"))
    }

    @Test
    fun aLinkInsideOtherPastedTextStillCounts() {
        assertEquals("nh-1", titleIdFromLink("check this out https://nhentai.net/g/1/ lol"))
    }

    @Test
    fun anythingElseIsJustSearchText() {
        assertNull(titleIdFromLink("berserk"))
        assertNull(titleIdFromLink("https://example.com/title/123"))
        assertNull(titleIdFromLink("https://mangadex.org/titles/latest"))
        assertNull(titleIdFromLink("   "))
    }
}
