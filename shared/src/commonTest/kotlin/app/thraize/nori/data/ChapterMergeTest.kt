package app.thraize.nori.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChapterMergeTest {
    @Test
    fun decimalChaptersShareTheirWholeNumber() {
        assertEquals("21", chapterBase("21"))
        assertEquals("21", chapterBase("21.0"))
        assertEquals("21", chapterBase("21.1"))
        assertEquals("21", chapterBase("21.5"))
        assertEquals("21", chapterBase("021"))
        assertEquals("0", chapterBase("0.5"))
        assertEquals("100", chapterBase("100.25"))
    }

    @Test
    fun unnumberedAndOddChaptersNeverMerge() {
        assertNull(chapterBase(null))
        assertNull(chapterBase(""))
        assertNull(chapterBase("Special"))
        assertNull(chapterBase("12-13"))
        assertNull(chapterBase("12a"))
    }
}
