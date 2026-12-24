package app.thraize.nori.feature.stats

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.files.PlatformFiles
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.Bar
import app.thraize.nori.data.StatsRange
import app.thraize.nori.data.StatsStore
import app.thraize.nori.data.bars
import app.thraize.nori.data.formatReadingTime
import app.thraize.nori.data.longestStreak
import app.thraize.nori.data.recap
import app.thraize.nori.data.summary
import app.thraize.nori.data.thousands
import app.thraize.nori.data.today
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import org.koin.compose.koinInject

/** Reading stats, all kept on this device: streaks, a chart, favourites, and a shareable year in review. */
@Composable
fun StatsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    stats: StatsStore = koinInject(),
    files: PlatformFiles = koinInject(),
) {
    val c = Nori.colors
    val data by stats.data.collectAsState()
    val today = remember { today() }
    val summary = remember(data) { data.summary(today) }
    val recap = remember(data) { data.recap(today.year) }
    var range by remember { mutableStateOf(StatsRange.Week) }
    val bars = remember(data, range) { data.bars(range, today) }
    val weekSeconds = remember(data) {
        (0..6).sumOf { data.days[today.minus(it, DateTimeUnit.DAY).toString()]?.seconds ?: 0 }.toLong()
    }
    val tally = data.years[today.year.toString()]

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = if (Desk.roomy) Desk.gutter else 16.dp, end = Desk.gutter, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack)
            Text("Reading", style = NoriType.screenTitle, color = c.ink, maxLines = 1)
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Desk.gutter).widthIn(max = 860.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard(summary.streak.toString(), if (summary.streak == 1) "day streak" else "day streak", NoriIcons.Flame, c.pastels[0], Modifier.weight(1f))
                StatCard(data.longestStreak().toString(), "longest streak", NoriIcons.Star, c.pastels[4], Modifier.weight(1f))
                StatCard(formatReadingTime(weekSeconds).removePrefix("under a "), "this week", NoriIcons.Clock, c.pastels[3], Modifier.weight(1f))
            }

            Panel {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pages", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.weight(1f))
                    StatsRange.entries.forEach { r ->
                        val on = r == range
                        Text(
                            r.label,
                            style = NoriType.chip,
                            color = if (on) c.onAccent else c.ink,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (on) c.accent else c.accentSoft)
                                .clickable(role = Role.RadioButton) { range = r }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                Text(
                    "${thousands(bars.sumOf { it.pages }.toLong())} pages " + when (range) {
                        StatsRange.Week -> "this week"
                        StatsRange.Month -> "in 30 days"
                        StatsRange.Year -> "in 12 months"
                    },
                    style = NoriType.small,
                    color = c.inkSoft,
                    modifier = Modifier.padding(top = 2.dp, bottom = 14.dp),
                )
                BarChart(bars)
            }

            Panel {
                Text("All time", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.padding(bottom = 12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Total(thousands(data.totalPages.toLong()), "pages")
                    Total(thousands(data.totalChapters.toLong()), "chapters")
                    Total(formatReadingTime(data.totalSeconds).removePrefix("under a "), "reading")
                }
            }

            if (tally != null && (tally.titles.isNotEmpty() || tally.genres.isNotEmpty())) {
                Panel {
                    Text("This year", style = NoriType.sectionTitle, color = c.ink, modifier = Modifier.padding(bottom = 12.dp))
                    val titles = tally.titles.values.sortedByDescending { it.chapters }.take(5)
                    if (titles.isNotEmpty()) {
                        Label("Most read")
                        val top = titles.first().chapters.coerceAtLeast(1)
                        titles.forEach { RankRow(it.title, it.chapters, it.chapters / top.toFloat(), "ch.") }
                    }
                    val genres = tally.genres.entries.sortedByDescending { it.value }.take(5)
                    if (genres.isNotEmpty()) {
                        Label("Genres", Modifier.padding(top = 14.dp))
                        val top = genres.first().value.coerceAtLeast(1)
                        genres.forEach { RankRow(it.key, it.value, it.value / top.toFloat(), "") }
                    }
                    if (tally.sources.size > 1) {
                        Label("Sources", Modifier.padding(top = 14.dp))
                        Text(
                            tally.sources.entries.sortedByDescending { it.value }.joinToString("  ·  ") { "${it.key} ${it.value}" },
                            style = NoriType.small, color = c.inkSoft,
                        )
                    }
                }
            }

            if (!recap.isEmpty) {
                YearInReview(
                    year = recap.year,
                    lines = listOfNotNull(
                        "${thousands(recap.pages.toLong())} pages · ${recap.chapters} chapters",
                        "${formatReadingTime(recap.seconds)} of reading",
                        "${recap.activeDays} days, longest streak ${recap.longestStreak}",
                        recap.topTitle?.let { "Most read: ${it.title}" },
                        recap.topGenre?.let { "Favourite genre: $it" },
                    ),
                    onShare = { files.shareText(recap.asText()) },
                )
            }
            Spacer(Modifier.height(120.dp))
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    val c = Nori.colors
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hairline, shape).padding(18.dp),
    ) { content() }
}

@Composable
private fun StatCard(value: String, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val c = Nori.colors
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier.clip(shape).background(tint).border(1.dp, c.hairline.copy(alpha = 0.6f), shape).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, tint = c.ink, modifier = Modifier.size(18.dp))
        Text(value, style = NoriType.sectionTitle.copy(fontSize = 22.sp), color = c.ink, maxLines = 1)
        Text(label, style = NoriType.small, color = c.ink.copy(alpha = 0.7f), maxLines = 1)
    }
}

@Composable
private fun Total(value: String, label: String) {
    val c = Nori.colors
    Column {
        Text(value, style = NoriType.sectionTitle.copy(fontSize = 20.sp), color = c.ink, maxLines = 1)
        Text(label, style = NoriType.small, color = c.inkSoft)
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = NoriType.small.copy(letterSpacing = 1.sp), color = Nori.colors.inkSoft, modifier = modifier.padding(bottom = 6.dp))
}

/** A name, a bar as long as its share of the leader, and the count. */
@Composable
private fun RankRow(name: String, count: Int, fraction: Float, unit: String) {
    val c = Nori.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(name, style = NoriType.caption, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(110.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(c.accentSoft)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0.04f, 1f)).clip(CircleShape).background(c.accent))
        }
        Text("$count${if (unit.isEmpty()) "" else " $unit"}", style = NoriType.small, color = c.inkSoft, modifier = Modifier.width(48.dp))
    }
}

/** Pages per day (or per month), the last bar strongest. */
@Composable
private fun BarChart(bars: List<Bar>) {
    val c = Nori.colors
    val top = (bars.maxOfOrNull { it.pages } ?: 0).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(if (bars.size > 12) 2.dp else 8.dp)) {
        bars.forEachIndexed { i, bar ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    // Empty days still get a hairline so the axis reads as a row of days, not a gap.
                    val share = if (bar.pages == 0) 0.02f else (bar.pages / top.toFloat()).coerceAtLeast(0.06f)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(share)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(if (i == bars.lastIndex) c.accent else c.accent.copy(alpha = if (bar.pages == 0) 0.18f else 0.55f)),
                    )
                }
                Text(bar.label, style = NoriType.small.copy(fontSize = 10.sp), color = c.inkSoft, maxLines = 1, modifier = Modifier.padding(top = 6.dp).height(14.dp))
            }
        }
    }
}

/** The year as a card made to be shown off: the big numbers, and a share button. */
@Composable
private fun YearInReview(year: Int, lines: List<String>, onShare: () -> Unit) {
    val c = Nori.colors
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(c.ink).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Your $year", style = NoriType.wordmark.copy(fontSize = 34.sp), color = c.canvas)
        Text("in Nori", style = NoriType.small, color = c.canvas.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 10.dp))
        lines.forEach { Text(it, style = NoriType.caption.copy(fontSize = 15.sp), color = c.canvas) }
        Spacer(Modifier.height(10.dp))
        PillButton(onClick = onShare, text = "Share", icon = NoriIcons.ArrowRight)
    }
}
