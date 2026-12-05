package app.thraize.nori.feature.you

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.nori.core.ui.HideDockWhile
import app.thraize.nori.core.ui.components.IconSegmented
import app.thraize.nori.core.ui.components.NoriDialog
import app.thraize.nori.core.ui.components.NoriSwitch
import app.thraize.nori.core.ui.components.SettingDivider
import app.thraize.nori.core.ui.components.SettingRow
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.data.ImageQuality
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.NoirMode
import app.thraize.nori.data.source.SourceState
import app.thraize.nori.data.source.lastWorkedText
import app.thraize.nori.data.source.SourceStatus
import app.thraize.nori.domain.SourceKind
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import app.thraize.nori.data.ReadingSummary
import app.thraize.nori.data.Settings
import app.thraize.nori.data.StatsStore
import app.thraize.nori.data.ThemeMode
import app.thraize.nori.data.summary
import app.thraize.nori.feature.reader.ReaderOptionsPanel
import org.koin.compose.koinInject

@Composable
fun YouScreen(
    settings: Settings = koinInject(),
    stats: StatsStore = koinInject(),
    repository: MangaRepository = koinInject(),
    noir: NoirMode = koinInject(),
) {
    val c = Nori.colors
    val data by settings.data.collectAsState()
    val statsData by stats.data.collectAsState()
    val sourceStatus by repository.sourceStatus.collectAsState()
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    HideDockWhile(confirming)

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
    ) {
        Text("You", style = NoriType.screenTitle, color = c.ink, modifier = Modifier.padding(top = 18.dp, bottom = 16.dp))

        ReadingCard(statsData.summary())

        Spacer(Modifier.height(22.dp))
        GroupTitle("Preferences")
        Card {
            SettingRow(icon = NoriIcons.Auto, tint = c.pastels[1], title = "Appearance") {
                IconSegmented(
                    options = listOf(NoriIcons.Auto to "System", NoriIcons.Sun to "Light", NoriIcons.Moon to "Dark"),
                    selected = data.theme.ordinal,
                    onSelect = { i -> settings.update { it.copy(theme = ThemeMode.entries[i]) } },
                )
            }
            SettingDivider()
            SettingRow(icon = NoriIcons.Download, tint = c.pastels[3], title = "Downloads") {
                // Order matches ImageQuality: full-size originals, or the lighter data-saver copies.
                IconSegmented(
                    options = listOf(NoriIcons.Picture to "Original quality", NoriIcons.Leaf to "Data saver"),
                    selected = data.downloadQuality.ordinal,
                    onSelect = { i -> settings.update { it.copy(downloadQuality = ImageQuality.entries[i]) } },
                )
            }
            SettingDivider()
            // 18+ opt-in: mature titles stay hidden until explicitly enabled.
            SettingRow(
                title = "Mature content",
                hint = "Show 18+ titles",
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

        Spacer(Modifier.height(22.dp))
        GroupTitle("Sources")
        Text(
            "The switch turns new-chapter alerts and Updates on or off for a source.",
            style = NoriType.small,
            color = c.inkSoft,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        )
        Card {
            repository.sourceKinds.forEachIndexed { i, kind ->
                if (i > 0) SettingDivider()
                val status = sourceStatus[kind] ?: SourceStatus()
                SettingRow(
                    title = kind.title,
                    hint = when (status.state) {
                        SourceState.Online -> "Online"
                        SourceState.Offline -> listOfNotNull(status.detail ?: "Not responding", status.lastWorkedText()).joinToString(" · ")
                        SourceState.Unknown -> "Not checked yet"
                    },
                    lead = {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(c.pastels[(kind.ordinal * 2 + 1) % c.pastels.size]), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(10.dp).clip(CircleShape).background(
                                    when (status.state) {
                                        SourceState.Online -> c.statusOngoing
                                        SourceState.Offline -> c.statusCancelled
                                        SourceState.Unknown -> c.inkSoft.copy(alpha = 0.4f)
                                    },
                                ),
                            )
                        }
                    },
                ) {
                    NoriSwitch(
                        checked = kind.name !in data.mutedSources,
                        onCheckedChange = { on ->
                            settings.update { it.copy(mutedSources = if (on) it.mutedSources - kind.name else it.mutedSources + kind.name) }
                        },
                    )
                }
            }
            SettingDivider()
            SettingRow(title = "Check now", hint = "Asks every source if it's answering") {
                PillButton(
                    onClick = {
                        if (!checking) {
                            checking = true
                            scope.launch { try { repository.checkSources() } finally { checking = false } }
                        }
                    },
                    text = if (checking) "Checking…" else "Check",
                    filled = false,
                    enabled = !checking,
                )
            }
        }

        Spacer(Modifier.height(22.dp))
        GroupTitle("Reading")
        Card {
            ReaderOptionsPanel(data, settings::update)
        }

        Spacer(Modifier.height(26.dp))
        Text(
            "Powered by MangaDex",
            style = NoriType.caption,
            color = c.inkSoft,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Chapters credit their scanlation groups",
            style = NoriType.small,
            color = c.inkSoft.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        )
        Text(
            "Also reads ${repository.extraKinds.joinToString(", ") { it.title }} · scores from AniList",
            style = NoriType.small,
            color = c.inkSoft.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 140.dp),
        )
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
private fun ReadingCard(summary: ReadingSummary) {
    val c = Nori.colors
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.pastels[0])
            .border(1.dp, c.hairline.copy(alpha = 0.6f), shape)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(NoriIcons.Flame, null, tint = c.ink, modifier = Modifier.size(16.dp)) }
                Text("Streak", style = NoriType.chip, color = c.ink)
            }
            Text(
                summary.streak.toString(),
                style = NoriType.wordmark.copy(fontSize = 56.sp, letterSpacing = (-1.5).sp),
                color = c.ink,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                when (summary.streak) {
                    0 -> "Read a page to begin"
                    1 -> "day"
                    else -> "days in a row"
                },
                style = NoriType.small,
                color = c.ink.copy(alpha = 0.7f),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.width(118.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

@Composable
private fun GroupTitle(text: String) {
    Text(text, style = NoriType.sectionTitle, color = Nori.colors.ink, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
}

@Composable
private fun Card(padded: Boolean = false, content: @Composable () -> Unit) {
    val c = Nori.colors
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.hairline, shape)
            .padding(horizontal = 16.dp, vertical = if (padded) 16.dp else 6.dp),
    ) { content() }
}

