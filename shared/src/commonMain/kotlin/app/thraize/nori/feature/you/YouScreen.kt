package app.thraize.nori.feature.you

import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.nori.core.ui.components.SettingsTitle
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.nav.SettingsPage
import app.thraize.nori.core.ui.HideDockWhile
import app.thraize.nori.core.ui.components.Hairline
import app.thraize.nori.core.ui.components.IconSegmented
import app.thraize.nori.core.ui.components.NavRow
import app.thraize.nori.core.ui.components.NoriDialog
import app.thraize.nori.core.ui.components.NoriSwitch
import app.thraize.nori.core.ui.components.SettingDivider
import app.thraize.nori.core.ui.components.SettingRow
import app.thraize.nori.core.ui.components.SettingsCard
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.NoirMode
import app.thraize.nori.data.ReadingSummary
import app.thraize.nori.data.Settings
import app.thraize.nori.data.StatsStore
import app.thraize.nori.data.ThemeMode
import app.thraize.nori.data.summary
import org.koin.compose.koinInject

/**
 * The You tab: your streak, the two things you change most (appearance and 18+), and a short list of pages.
 * Everything else lives one tap away in [SettingsScreen], so this page never turns into a wall of switches.
 */
@Composable
fun YouScreen(
    onOpenStats: () -> Unit = {},
    onOpenSettings: (SettingsPage) -> Unit = {},
    settings: Settings = koinInject(),
    stats: StatsStore = koinInject(),
    noir: NoirMode = koinInject(),
) {
    val c = Nori.colors
    val data by settings.data.collectAsState()
    val statsData by stats.data.collectAsState()
    if (Desk.roomy) return DeskYou(statsData.summary(), onOpenStats, settings, noir)

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        Text("You", style = NoriType.screenTitle, color = c.ink, modifier = Modifier.padding(top = 18.dp, bottom = 16.dp))

        ReadingCard(statsData.summary(), onClick = onOpenStats)

        Spacer(Modifier.height(20.dp))
        GeneralCard(settings, noir)

        Spacer(Modifier.height(16.dp))
        SettingsCard {
            NavRow("Reading", NoriIcons.ReaderPaged, c.pastels[0], { onOpenSettings(SettingsPage.Reading) })
            Hairline(Modifier.padding(start = 58.dp))
            NavRow("Downloads", NoriIcons.Download, c.pastels[3], { onOpenSettings(SettingsPage.Downloads) })
            Hairline(Modifier.padding(start = 58.dp))
            NavRow("Sources", NoriIcons.Globe, c.pastels[2], { onOpenSettings(SettingsPage.Sources) })
            Hairline(Modifier.padding(start = 58.dp))
            NavRow("Files & backup", NoriIcons.SaveImage, c.pastels[4], { onOpenSettings(SettingsPage.Files) })
            // Only shown while Noir mode is on: the settings of a hidden mode must not give it away.
            if (data.noir) {
                Hairline(Modifier.padding(start = 58.dp))
                NavRow("Noir", NoriIcons.Moon, c.pastels[5], { onOpenSettings(SettingsPage.Noir) })
            }
        }

        Spacer(Modifier.height(26.dp))
        Text(
            "Powered by MangaDex",
            style = NoriType.small,
            color = c.inkSoft.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 140.dp),
        )
    }
}

/** What the right side of [DeskYou] shows. */
private enum class DeskPage(val title: String, val icon: ImageVector, val page: SettingsPage? = null) {
    General("General", NoriIcons.Auto),
    Reading("Reading", NoriIcons.ReaderPaged, SettingsPage.Reading),
    Downloads("Downloads", NoriIcons.Download, SettingsPage.Downloads),
    Sources("Sources", NoriIcons.Globe, SettingsPage.Sources),
    Files("Files & backup", NoriIcons.SaveImage, SettingsPage.Files),
    Noir("Noir", NoriIcons.Moon, SettingsPage.Noir),
    Keys("Keyboard & mouse", NoriIcons.Keyboard),
}

/** The same page on a computer: what can be set on the left, the settings themselves beside it. */
@Composable
private fun DeskYou(summary: ReadingSummary, onOpenStats: () -> Unit, settings: Settings, noir: NoirMode) {
    val c = Nori.colors
    val data by settings.data.collectAsState()
    var picked by rememberSaveable { mutableStateOf(DeskPage.General) }
    // Turning Noir mode off takes its page away with it.
    val open = if (picked == DeskPage.Noir && !data.noir) DeskPage.General else picked
    Row(Modifier.fillMaxSize().padding(start = Desk.gutter)) {
        Column(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("You", style = NoriType.screenTitle, color = c.ink, modifier = Modifier.padding(top = 18.dp, bottom = 16.dp))
            ReadingCard(summary, onClick = onOpenStats)
            Spacer(Modifier.height(18.dp))
            DeskPage.entries.forEach { page ->
                // Only shown while Noir mode is on: the settings of a hidden mode must not give it away.
                if (page != DeskPage.Noir || data.noir) {
                    val on = page == open
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) c.accentSoft else Color.Transparent)
                            .clickable(role = Role.Tab) { picked = page }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(page.icon, null, tint = if (on) c.accent else c.inkSoft, modifier = Modifier.size(20.dp))
                        Text(page.title, style = NoriType.button, color = if (on) c.accent else c.ink, maxLines = 1)
                    }
                }
            }
            Text("Powered by MangaDex", style = NoriType.small, color = c.inkSoft.copy(alpha = 0.7f), modifier = Modifier.padding(start = 14.dp, top = 20.dp))
        }
        val scroll = remember(open) { ScrollState(0) }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = Desk.gutter)) {
                Column(Modifier.widthIn(max = 720.dp).padding(bottom = 48.dp)) {
                    Text(open.title, style = NoriType.sectionTitle.copy(fontSize = 22.sp), color = c.ink, modifier = Modifier.padding(top = 27.dp, bottom = 16.dp))
                    when {
                        open.page != null -> SettingsPageContent(open.page)
                        open == DeskPage.Keys -> KeysPage()
                        else -> GeneralCard(settings, noir)
                    }
                }
            }
            PageScrollbar(scroll)
        }
    }
}

private val AppKeys = listOf(
    "Search" to "Ctrl K",
    "Go to a page of the sidebar" to "Ctrl 1 – 6",
    "Settings" to "Ctrl ,",
    "Import a file" to "Ctrl O",
    "Reload" to "F5",
    "Back" to "Esc",
    "Full screen" to "F11",
)

private val ReadingKeys = listOf(
    "Turn the page" to "← →",
    "Scroll, or turn the page" to "↑ ↓  Space",
    "First and last page" to "Home  End",
    "Zoom" to "+  −  0",
    "Full screen" to "F",
)

private val MouseKeys = listOf(
    "Menu for a story or a chapter" to "Right click",
    "Back" to "Back button",
    "Zoom while reading" to "Ctrl + wheel",
    "Turn the page" to "Wheel",
    "Import a CBZ, ZIP or PDF" to "Drop it on the window",
)

@Composable
private fun KeysPage() {
    val c = Nori.colors
    listOf("Anywhere" to AppKeys, "While reading" to ReadingKeys, "Mouse" to MouseKeys).forEach { (title, keys) ->
        SettingsTitle(title)
        SettingsCard {
            keys.forEachIndexed { i, (what, key) ->
                if (i > 0) Hairline()
                Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(what, style = NoriType.button, color = c.ink, maxLines = 1, modifier = Modifier.weight(1f))
                    Text(
                        key,
                        style = NoriType.chip,
                        color = c.ink,
                        maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(c.canvas).border(1.dp, c.hairline, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(22.dp))
    }
}

/** The two things changed most: appearance and 18+. */
@Composable
private fun GeneralCard(settings: Settings, noir: NoirMode) {
    val c = Nori.colors
    val data by settings.data.collectAsState()
    var confirming by remember { mutableStateOf(false) }
    HideDockWhile(confirming)
    SettingsCard {
        SettingRow(icon = NoriIcons.Auto, tint = c.pastels[1], title = "Appearance") {
            IconSegmented(
                options = listOf(NoriIcons.Auto to "System", NoriIcons.Sun to "Light", NoriIcons.Moon to "Dark"),
                selected = data.theme.ordinal,
                onSelect = { i -> settings.update { it.copy(theme = ThemeMode.entries[i]) } },
            )
        }
        SettingDivider()
        // 18+ opt-in: mature titles stay hidden until explicitly enabled.
        SettingRow(
            title = "Mature content",
            lead = {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(c.pastels[5]),
                    contentAlignment = Alignment.Center,
                ) { Text("18+", style = NoriType.chip.copy(fontSize = 11.sp), color = c.ink) }
            },
        ) {
            NoriSwitch(
                checked = data.matureEnabled,
                onCheckedChange = { wantOn ->
                    if (wantOn) {
                        confirming = true
                    } else {
                        // The hidden Noir mode is 18+ too: it can't stay on without this setting.
                        if (data.noir) noir.deactivate()
                        settings.update { it.copy(matureEnabled = false) }
                    }
                },
            )
        }
    }

    if (confirming) {
        NoriDialog(
            title = "18+",
            body = "Mature titles will appear in lists and search. Confirm you are 18 or older.",
            confirm = "I am 18+",
            onConfirm = {
                settings.update { it.copy(matureEnabled = true) }
                confirming = false
            },
            onDismiss = { confirming = false },
        )
    }
}

/** The streak as the headline, with the week's pages and the all-time chapters beside it. */
@Composable
private fun ReadingCard(summary: ReadingSummary, onClick: () -> Unit) {
    val c = Nori.colors
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.pastels[0])
            .border(1.dp, c.hairline.copy(alpha = 0.6f), shape)
            .clickable(role = Role.Button, onClickLabel = "Reading stats", onClick = onClick)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(NoriIcons.Flame, null, tint = c.ink, modifier = Modifier.size(16.dp)) }
                Spacer(Modifier.weight(1f))
                // The whole card opens the stats page.
                Icon(NoriIcons.ChevronRight, "Reading stats", tint = c.ink.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
            }
            Text(
                summary.streak.toString(),
                style = NoriType.wordmark.copy(fontSize = 56.sp, letterSpacing = (-1.5).sp),
                color = c.ink,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                if (summary.streak == 1) "day" else "days",
                style = NoriType.small,
                color = c.ink.copy(alpha = 0.7f),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.width(134.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat(summary.pagesThisWeek.toString(), "pages this week", NoriIcons.ReaderPaged)
            MiniStat(summary.totalChapters.toString(), "chapters read", NoriIcons.Check)
        }
    }
}

@Composable
private fun MiniStat(value: String, label: String, icon: ImageVector) {
    val c = Nori.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.surface.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = c.ink, modifier = Modifier.size(16.dp))
        Column {
            Text(value, style = NoriType.sectionTitle, color = c.ink, maxLines = 1)
            Text(label, style = NoriType.small.copy(fontSize = 10.5.sp, lineHeight = 13.sp), color = c.ink.copy(alpha = 0.7f), maxLines = 1)
        }
    }
}
