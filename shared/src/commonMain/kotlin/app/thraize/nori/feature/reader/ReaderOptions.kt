package app.thraize.nori.feature.reader

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.components.ChoiceRow
import app.thraize.nori.core.ui.components.Hairline
import app.thraize.nori.core.ui.components.NoriSlider
import app.thraize.nori.core.ui.components.NoriSheet
import app.thraize.nori.core.ui.components.SettingBlock
import app.thraize.nori.core.ui.components.ToggleRow
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.util.ReaderKeys
import app.thraize.nori.data.PairStart
import app.thraize.nori.data.ReaderMode
import app.thraize.nori.data.ReaderTheme
import app.thraize.nori.data.ReadingDirection
import app.thraize.nori.data.SettingsData
import app.thraize.nori.data.SpreadAxis
import app.thraize.nori.data.SpreadMode
import app.thraize.nori.data.TapZones
import kotlin.math.roundToInt

private enum class OptionTab(val label: String) { Layout("Layout"), Look("Look"), Behavior("Behavior") }

/**
 * The reader's popup, kept to about half the screen so the page stays in view while you tune it. Three short tabs
 * (how pages move, how they look, how reading flows) stay pinned on top and only the options scroll.
 *
 * What you change here belongs to this title: the defaults in You → Reading are untouched.
 */
@Composable
fun ReaderOptionsSheet(
    data: SettingsData,
    onChange: ((SettingsData) -> SettingsData) -> Unit,
    onDismiss: () -> Unit,
    /** False for tall webtoon strips: Flip isn't offered because pages don't fit a screen. */
    flipAllowed: Boolean = true,
) {
    var tab by remember { mutableStateOf(OptionTab.Layout) }
    NoriSheet(
        onDismiss = onDismiss,
        maxHeightFraction = 0.5f,
        header = {
            OptionTabs(tab) { tab = it }
            Spacer(Modifier.height(34.dp)) // room between the tabs and the first option
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            when (tab) {
                OptionTab.Layout -> LayoutOptions(data, onChange, flipAllowed)
                OptionTab.Look -> LookOptions(data, onChange)
                OptionTab.Behavior -> BehaviorOptions(data, onChange, inReader = true)
            }
        }
    }
}

/** How pages move and how they're arranged. */
@Composable
fun LayoutOptions(
    data: SettingsData,
    onChange: ((SettingsData) -> SettingsData) -> Unit,
    flipAllowed: Boolean = true,
) {
    val paged = data.readerMode != ReaderMode.Scroll
    // Panels reads one page at a time, whatever "pages per view" says.
    val panels = data.readerMode == ReaderMode.Panels
    val double = data.spreadMode == SpreadMode.Double && !panels
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (!data.webtoonMode) {
            val modes = buildList {
                add(ReaderMode.Scroll to (NoriIcons.ReaderVertical to "Scroll"))
                add(ReaderMode.Swipe to (NoriIcons.ReaderSwipe to "Swipe"))
                if (flipAllowed) add(ReaderMode.Flip to (NoriIcons.ReaderFlip to "Flip"))
                add(ReaderMode.Panels to (NoriIcons.ReaderPanels to "Panels"))
            }
            SettingBlock("Mode") {
                ChoiceRow(
                    options = modes.map { it.second },
                    selected = modes.indexOfFirst { it.first == data.readerMode }.coerceAtLeast(0),
                    onSelect = { i -> onChange { it.copy(readerMode = modes[i].first) } },
                )
            }
            if (panels) {
                // Manga reads right to left, and so does this mode unless told otherwise.
                SettingBlock("Panel order") {
                    ChoiceRow(
                        options = listOf(NoriIcons.ArrowLeft to "Right to left", NoriIcons.ArrowRight to "Left to right"),
                        selected = if (data.panelDirection == ReadingDirection.RightToLeft) 0 else 1,
                        onSelect = { i ->
                            onChange { it.copy(panelDirection = if (i == 0) ReadingDirection.RightToLeft else ReadingDirection.LeftToRight) }
                        },
                    )
                }
            } else {
                SettingBlock("Direction") {
                    ChoiceRow(
                        options = listOf(NoriIcons.ArrowRight to "Left to right", NoriIcons.ArrowLeft to "Right to left"),
                        selected = data.readingDirection.ordinal,
                        onSelect = { i -> onChange { it.copy(readingDirection = ReadingDirection.entries[i]) } },
                    )
                }
            }
            if (!panels) {
                SettingBlock("Pages per view") {
                    ChoiceRow(
                        options = listOf(NoriIcons.PageOne to "One", NoriIcons.PageTwo to "Two"),
                        selected = data.spreadMode.ordinal,
                        onSelect = { i -> onChange { it.copy(spreadMode = SpreadMode.entries[i]) } },
                    )
                }
            }
            if (double && paged) {
                SettingBlock("Arrangement") {
                    ChoiceRow(
                        options = listOf(NoriIcons.PageTwo to "Side by side", NoriIcons.PageStacked to "Stacked"),
                        selected = data.spreadAxis.ordinal,
                        onSelect = { i -> onChange { it.copy(spreadAxis = SpreadAxis.entries[i]) } },
                    )
                }
            }
            if (double) {
                SettingBlock("First page") {
                    ChoiceRow(
                        options = listOf(NoriIcons.CoverAlone to "Cover alone", NoriIcons.PageTwo to "Paired"),
                        selected = data.pairStart.ordinal,
                        onSelect = { i -> onChange { it.copy(pairStart = PairStart.entries[i]) } },
                    )
                }
            }
            if (data.readerMode == ReaderMode.Flip) {
                SettingBlock("Tap to turn") {
                    ChoiceRow(
                        options = TapZones.entries.map { null to it.label },
                        selected = data.tapZones.ordinal,
                        onSelect = { i -> onChange { it.copy(tapZones = TapZones.entries[i]) } },
                    )
                }
            }
        }
        Toggles(
            buildList {
                // Scroll mode only: pages flow together, or sit apart and settle in the middle one swipe at a time.
                if (data.readerMode == ReaderMode.Scroll && !data.webtoonMode) {
                    add(Toggle("Seamless", data.seamless) { on -> onChange { it.copy(seamless = on) } })
                }
                // Only a two-page view has anything to do with a wide scan: in a one-page view every page already stands alone.
                if (double && !data.webtoonMode) {
                    add(Toggle("Wide pages alone", data.autoWidePages) { on -> onChange { it.copy(autoWidePages = on) } })
                }
                add(Toggle("Webtoon mode", data.webtoonMode) { on -> onChange { it.copy(webtoonMode = on) } })
            },
        )
    }
}

/** The page itself: theme, dimming, margins. */
@Composable
fun LookOptions(
    data: SettingsData,
    onChange: ((SettingsData) -> SettingsData) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingBlock("Theme") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                ReaderTheme.entries.forEach { theme ->
                    ThemeSwatch(theme, selected = theme == data.readerTheme) { onChange { it.copy(readerTheme = theme) } }
                }
            }
        }
        SettingBlock("Brightness", value = if (data.readerBrightness < 0.01f) "Off" else "${(data.readerBrightness / 0.6f * 100).roundToInt()}%") {
            NoriSlider(
                value = data.readerBrightness,
                onChange = { v -> onChange { it.copy(readerBrightness = v.coerceIn(0f, 0.6f)) } },
                range = 0f..0.6f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SettingBlock("Trim margins", value = if (data.pageTrim < 0.002f) "Off" else "${(data.pageTrim / 0.08f * 100).roundToInt()}%") {
            NoriSlider(
                value = data.pageTrim,
                onChange = { v -> onChange { it.copy(pageTrim = v.coerceIn(0f, 0.08f)) } },
                range = 0f..0.08f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * How reading flows: hands-free pace, what happens at a chapter's end, motion. [inReader] leaves out the
 * library-level choice (merging chapters), which has no place in a popup over a page.
 */
@Composable
fun BehaviorOptions(
    data: SettingsData,
    onChange: ((SettingsData) -> SettingsData) -> Unit,
    inReader: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingBlock(
            "Auto-read speed",
            value = when {
                data.autoReadSpeed < 0.34f -> "Slow"
                data.autoReadSpeed < 0.67f -> "Medium"
                else -> "Fast"
            },
        ) {
            NoriSlider(
                value = data.autoReadSpeed,
                onChange = { v -> onChange { it.copy(autoReadSpeed = v.coerceIn(0f, 1f)) } },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Toggles(
            buildList {
                add(Toggle("Continuous reading", data.continuous) { on -> onChange { it.copy(continuous = on) } })
                add(Toggle("Auto-next chapter", data.chainChapters) { on -> onChange { it.copy(chainChapters = on) } })
                if (!inReader) {
                    add(Toggle("Merge chapters", data.mergeChapters) { on -> onChange { it.copy(mergeChapters = on) } })
                }
                add(Toggle("Reduce motion", data.reduceMotion) { on -> onChange { it.copy(reduceMotion = on) } })
                if (ReaderKeys.supported) {
                    add(Toggle("Volume keys", data.volumeKeys) { on -> onChange { it.copy(volumeKeys = on) } })
                }
            },
        )
    }
}

private class Toggle(val title: String, val checked: Boolean, val onChange: (Boolean) -> Unit)

@Composable
private fun Toggles(vararg items: Toggle) = Toggles(items.toList())

/** Switches in one quiet list, a hairline between each. */
@Composable
private fun Toggles(items: List<Toggle>) {
    Column {
        items.forEachIndexed { i, t ->
            if (i > 0) Hairline()
            ToggleRow(t.title, t.checked, onChange = t.onChange)
        }
    }
}

/** Three equal tabs spanning the sheet. */
@Composable
private fun OptionTabs(selected: OptionTab, onSelect: (OptionTab) -> Unit) {
    val c = Nori.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(c.inkSoft.copy(alpha = 0.08f))
            .border(1.dp, c.hairline, CircleShape)
            .padding(3.dp),
    ) {
        OptionTab.entries.forEach { tab ->
            val on = tab == selected
            val bg by animateColorAsState(if (on) c.surface else c.surface.copy(alpha = 0f))
            Box(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable(role = Role.Tab) { onSelect(tab) },
                contentAlignment = Alignment.Center,
            ) {
                Text(tab.label, style = NoriType.chip, color = if (on) c.ink else c.inkSoft, maxLines = 1)
            }
        }
    }
}

/** The page colour itself, as a dot with its name beneath. */
@Composable
private fun ThemeSwatch(theme: ReaderTheme, selected: Boolean, onClick: () -> Unit) {
    val c = Nori.colors
    val fill = when (theme) {
        ReaderTheme.Paper -> c.paper
        ReaderTheme.Sepia -> Color(0xFFE9D3A6)
        ReaderTheme.Gray -> Color(0xFFB9B9BE)
        ReaderTheme.Dim -> Color(0xFF26262C)
        ReaderTheme.System -> c.paper
    }
    val name = if (theme == ReaderTheme.System) "Auto" else theme.name
    Column(
        Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).clickable(role = Role.RadioButton, onClickLabel = name, onClick = onClick).padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.hairline, CircleShape)
                .padding(4.dp)
                .clip(CircleShape)
                .background(fill)
                .border(1.dp, c.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // Auto: the right half is the night colour, so the swatch reads as "both, depending on the time".
            if (theme == ReaderTheme.System) {
                Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f).background(Color(0xFF26262C)))
            }
            if (selected) {
                Icon(
                    NoriIcons.Check,
                    null,
                    tint = if (theme == ReaderTheme.Dim || theme == ReaderTheme.System) Color.White else c.ink,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(name, style = NoriType.small, color = if (selected) c.ink else c.inkSoft, maxLines = 1)
    }
}
