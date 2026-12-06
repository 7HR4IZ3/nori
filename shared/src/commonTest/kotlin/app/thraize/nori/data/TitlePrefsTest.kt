package app.thraize.nori.data

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TitlePrefsTest {
    private val defaults = SettingsData()

    @Test
    fun noChangeLeavesTheTitleOnTheDefaults() {
        val prefs = TitlePrefs().changedBy(defaults, defaults)
        assertTrue(prefs.isEmpty)
        assertEquals(defaults, defaults.withTitlePrefs(prefs))
    }

    @Test
    fun onlyWhatMovedIsRemembered() {
        val after = defaults.copy(readerMode = ReaderMode.Flip, readerTheme = ReaderTheme.Sepia, readerBrightness = 0.3f)
        val prefs = TitlePrefs().changedBy(defaults, after)
        assertEquals(ReaderMode.Flip, prefs.mode)
        assertEquals(ReaderTheme.Sepia, prefs.theme)
        assertEquals(0.3f, prefs.brightness)
        assertNull(prefs.direction)
        assertNull(prefs.trim)
    }

    @Test
    fun aTitleKeepsItsChoicesWhenTheDefaultsChange() {
        val prefs = TitlePrefs().changedBy(defaults, defaults.copy(readerMode = ReaderMode.Swipe))
        val newDefaults = defaults.copy(readerMode = ReaderMode.Scroll, readerTheme = ReaderTheme.Dim)
        val shown = newDefaults.withTitlePrefs(prefs)
        assertEquals(ReaderMode.Swipe, shown.readerMode) // this title's own choice
        assertEquals(ReaderTheme.Dim, shown.readerTheme) // never overridden: follows the new default
    }

    @Test
    fun anotherChangeAddsToWhatWasAlreadyRemembered() {
        val first = TitlePrefs().changedBy(defaults, defaults.copy(readerMode = ReaderMode.Flip))
        val seen = defaults.withTitlePrefs(first)
        val second = first.changedBy(seen, seen.copy(continuous = true, autoReadSpeed = 0.9f))
        assertEquals(ReaderMode.Flip, second.mode)
        assertEquals(true, second.continuous)
        assertEquals(0.9f, second.autoSpeed)
    }

    @Test
    fun seamlessScrollIsPerTitle() {
        val prefs = TitlePrefs().changedBy(defaults, defaults.copy(seamless = true))
        assertEquals(true, prefs.seamless)
        assertEquals(true, defaults.withTitlePrefs(prefs).seamless)
        assertEquals(false, defaults.seamless) // every other title keeps its gaps
    }

    @Test
    fun panelOrderIsRightToLeftByDefaultAndPerTitle() {
        assertEquals(ReadingDirection.RightToLeft, defaults.panelDirection)
        val prefs = TitlePrefs().changedBy(defaults, defaults.copy(panelDirection = ReadingDirection.LeftToRight))
        assertEquals(ReadingDirection.LeftToRight, defaults.withTitlePrefs(prefs).panelDirection)
        assertNull(prefs.direction) // the other modes' direction is untouched
    }

    @Test
    fun panelsModeIsPerTitle() {
        val prefs = TitlePrefs().changedBy(defaults, defaults.copy(readerMode = ReaderMode.Panels))
        assertEquals(ReaderMode.Panels, prefs.mode)
        assertEquals(ReaderMode.Panels, defaults.withTitlePrefs(prefs).readerMode)
    }

    @Test
    fun deviceOptionsAreNotPerTitle() {
        val prefs = TitlePrefs().changedBy(defaults, defaults.copy(reduceMotion = true, volumeKeys = true, mergeChapters = false))
        assertTrue(prefs.isEmpty)
    }

    @Test
    fun savedFilesFromBeforeStillLoad() {
        val old = """{"byManga":{"md-1":{"mode":"Flip","direction":"RightToLeft"}}}"""
        val data = Json.decodeFromString(TitlePrefsData.serializer(), old)
        val prefs = data.byManga.getValue("md-1")
        assertEquals(ReaderMode.Flip, prefs.mode)
        assertEquals(ReadingDirection.RightToLeft, prefs.direction)
        assertNull(prefs.theme)
    }
}
