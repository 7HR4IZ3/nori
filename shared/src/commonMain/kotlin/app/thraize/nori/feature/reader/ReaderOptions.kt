package app.thraize.nori.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.components.IconSegmented
import androidx.compose.foundation.layout.width
import app.thraize.nori.data.TapZones
import app.thraize.nori.core.util.ReaderKeys
import app.thraize.nori.core.ui.components.Segmented
import app.thraize.nori.core.ui.components.NoriSlider
import app.thraize.nori.core.ui.components.NoriSwitch
import app.thraize.nori.core.ui.components.SettingDivider
import app.thraize.nori.core.ui.components.SettingRow
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.data.PairStart
import app.thraize.nori.data.ReaderMode
import app.thraize.nori.data.ReaderTheme
import app.thraize.nori.data.ReadingDirection
import app.thraize.nori.data.SettingsData
import app.thraize.nori.data.SpreadAxis
import app.thraize.nori.data.SpreadMode

/**
 * How pages move and how they're laid out. Every choice is one [SettingRow]: icon, name, and the control
 * on the right, the same as the You page. [compact] is the tighter version used in the reader's popup.
 * Rows that don't apply to the current choices are hidden, so there are never dead controls.
 */
@Composable
fun ReaderOptionsPanel(
    data: SettingsData,
    onChange: ((SettingsData) -> SettingsData) -> Unit,
    modifier: Modifier = Modifier,
    /** False for tall webtoon strips: Flip isn't offered because pages don't fit a screen. */
    flipAllowed: Boolean = true,
    compact: Boolean = false,
) {
    val c = Nori.colors
    val paged = data.readerMode != ReaderMode.Scroll
    val double = data.spreadMode == SpreadMode.Double
    val tints = c.pastels

    val rows = buildList<@Composable () -> Unit> {
        if (!data.webtoonMode) {
            add {
                SettingRow("Mode", icon = NoriIcons.ReaderPaged, tint = tints[0], compact = compact) {
                    val modes = buildList {
                        add(ReaderMode.Scroll to (NoriIcons.ReaderVertical to "Scroll"))
                        add(ReaderMode.Swipe to (NoriIcons.ReaderSwipe to "Swipe"))
                        if (flipAllowed) add(ReaderMode.Flip to (NoriIcons.ReaderFlip to "Flip"))
                    }
                    IconSegmented(
                        options = modes.map { it.second },
                        selected = modes.indexOfFirst { it.first == data.readerMode }.coerceAtLeast(0),
                        onSelect = { i -> onChange { it.copy(readerMode = modes[i].first) } },
                        compact = compact,
                    )
                }
            }
            add {
                SettingRow("Direction", icon = NoriIcons.ChevronsRight, tint = tints[1], compact = compact) {
                    IconSegmented(
                        options = listOf(NoriIcons.ArrowRight to "Left to right", NoriIcons.ArrowLeft to "Right to left"),
                        selected = data.readingDirection.ordinal,
                        onSelect = { i -> onChange { it.copy(readingDirection = ReadingDirection.entries[i]) } },
                        compact = compact,
                    )
                }
            }
            add {
                SettingRow("Pages", icon = NoriIcons.PageTwo, tint = tints[2], compact = compact) {
                    IconSegmented(
                        options = listOf(NoriIcons.PageOne to "One page", NoriIcons.PageTwo to "Two pages"),
                        selected = data.spreadMode.ordinal,
                        onSelect = { i -> onChange { it.copy(spreadMode = SpreadMode.entries[i]) } },
                        compact = compact,
                    )
                }
            }
            if (double && paged) {
                add {
                    SettingRow("Layout", icon = NoriIcons.PageStacked, tint = tints[3], compact = compact) {
                        IconSegmented(
                            options = listOf(NoriIcons.PageTwo to "Side by side", NoriIcons.PageStacked to "Stacked"),
                            selected = data.spreadAxis.ordinal,
                            onSelect = { i -> onChange { it.copy(spreadAxis = SpreadAxis.entries[i]) } },
                            compact = compact,
                        )
                    }
                }
            }
            if (double) {
                add {
                    SettingRow("First page", icon = NoriIcons.CoverAlone, tint = tints[4], compact = compact) {
                        IconSegmented(
                            options = listOf(NoriIcons.CoverAlone to "Cover alone", NoriIcons.PageTwo to "Pair from page 1"),
                            selected = data.pairStart.ordinal,
                            onSelect = { i -> onChange { it.copy(pairStart = PairStart.entries[i]) } },
                            compact = compact,
                        )
                    }
                }
            }
        }
        add {
            SettingRow("Theme", icon = NoriIcons.Picture, tint = tints[5], compact = compact) {
                Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ReaderTheme.entries.forEach { theme ->
                        ThemeSwatch(theme, selected = theme == data.readerTheme, compact = compact) {
                            onChange { it.copy(readerTheme = theme) }
                        }
                    }
                }
            }
        }
        add {
            SettingRow("Brightness", hint = "Dim the page", icon = NoriIcons.Moon, tint = tints[4], compact = compact) {
                NoriSlider(
                    value = data.readerBrightness,
                    onChange = { v -> onChange { it.copy(readerBrightness = v.coerceIn(0f, 0.6f)) } },
                    range = 0f..0.6f,
                    modifier = Modifier.width(if (compact) 120.dp else 150.dp),
                )
            }
        }
        add {
            SettingRow("Trim margins", hint = "Crop the white edges of scans", icon = NoriIcons.Picture, tint = tints[5], compact = compact) {
                NoriSlider(
                    value = data.pageTrim,
                    onChange = { v -> onChange { it.copy(pageTrim = v.coerceIn(0f, 0.08f)) } },
                    range = 0f..0.08f,
                    modifier = Modifier.width(if (compact) 120.dp else 150.dp),
                )
            }
        }
        if (data.readerMode == ReaderMode.Flip) add {
            SettingRow("Tap to turn", hint = "Where a tap turns the page", icon = NoriIcons.ChevronsRight, tint = tints[1], compact = compact) {
                Segmented(
                    options = TapZones.entries.map { it.label },
                    selected = data.tapZones.ordinal,
                    onSelect = { i -> onChange { it.copy(tapZones = TapZones.entries[i]) } },
                )
            }
        }
        if (ReaderKeys.supported) add {
            SettingRow(
                "Volume keys", hint = "Turn pages with the volume buttons", icon = NoriIcons.Play, tint = tints[2], compact = compact,
            ) { NoriSwitch(data.volumeKeys, { on -> onChange { it.copy(volumeKeys = on) } }) }
        }
        add {
            SettingRow(
                "Reduce motion", hint = "Instant page turns", icon = NoriIcons.Pause, tint = tints[0], compact = compact,
            ) { NoriSwitch(data.reduceMotion, { on -> onChange { it.copy(reduceMotion = on) } }) }
        }
        add {
            SettingRow(
                "Wide pages", hint = "Show two-page scans as one spread", icon = NoriIcons.PageTwo, tint = tints[1], compact = compact,
            ) { NoriSwitch(data.autoWidePages, { on -> onChange { it.copy(autoWidePages = on) } }) }
        }
        add {
            SettingRow(
                "Webtoon mode", hint = "One continuous vertical strip", icon = NoriIcons.ReaderVertical, tint = tints[2], compact = compact,
            ) { NoriSwitch(data.webtoonMode, { on -> onChange { it.copy(webtoonMode = on) } }) }
        }
        add {
            SettingRow(
                "Auto-read speed", hint = "Pace of the play button in the reader", icon = NoriIcons.Play, tint = tints[0], compact = compact,
            ) {
                NoriSlider(
                    value = data.autoReadSpeed,
                    onChange = { v -> onChange { it.copy(autoReadSpeed = v.coerceIn(0f, 1f)) } },
                    modifier = Modifier.width(if (compact) 120.dp else 150.dp),
                )
            }
        }
        add {
            SettingRow(
                "Continuous", hint = "Next chapter flows on without a break", icon = NoriIcons.ChevronsDown, tint = tints[4 % tints.size], compact = compact,
            ) { NoriSwitch(data.continuous, { on -> onChange { it.copy(continuous = on) } }) }
        }
        add {
            SettingRow(
                "Merge chapters", hint = "21, 21.1, 21.5 become one chapter", icon = NoriIcons.Library, tint = tints[2 % tints.size], compact = compact,
            ) { NoriSwitch(data.mergeChapters, { on -> onChange { it.copy(mergeChapters = on) } }) }
        }
        add {
            SettingRow(
                "Auto-next chapter", hint = "Open the next chapter at the end", icon = NoriIcons.ChevronsRight, tint = tints[3], compact = compact,
            ) { NoriSwitch(data.chainChapters, { on -> onChange { it.copy(chainChapters = on) } }) }
        }
    }

    Column(modifier.fillMaxWidth()) {
        rows.forEachIndexed { i, row ->
            if (i > 0) SettingDivider(compact)
            row()
        }
    }
}

/** The page colour itself, as a dot: no word needed. */
@Composable
private fun ThemeSwatch(theme: ReaderTheme, selected: Boolean, compact: Boolean, onClick: () -> Unit) {
    val c = Nori.colors
    val fill = when (theme) {
        ReaderTheme.Paper -> c.paper
        ReaderTheme.Sepia -> Color(0xFFE9D3A6)
        ReaderTheme.Gray -> Color(0xFFB9B9BE)
        ReaderTheme.Dim -> Color(0xFF26262C)
        ReaderTheme.System -> c.paper
    }
    val name = theme.name
    Box(
        Modifier
            .size(if (compact) 30.dp else 34.dp)
            .clip(CircleShape)
            .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.hairline, CircleShape)
            .padding(3.5.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, c.hairline, CircleShape)
            .clickable(role = Role.RadioButton, onClickLabel = name, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // System: the right half is the night colour, so the swatch reads as "both, depending on the time".
        if (theme == ReaderTheme.System) {
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f).background(Color(0xFF26262C)))
        }
        if (selected) {
            Icon(
                NoriIcons.Check,
                name,
                tint = if (theme == ReaderTheme.Dim || theme == ReaderTheme.System) Color.White else c.ink,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}
