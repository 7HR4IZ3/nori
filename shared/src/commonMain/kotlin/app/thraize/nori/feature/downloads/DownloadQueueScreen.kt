package app.thraize.nori.feature.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.components.CoverImage
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.ProgressRing
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.coverUrl
import org.koin.compose.viewmodel.koinViewModel

/**
 * The download queue: everything waiting, downloading, paused or failed, with per-item controls.
 * Saved chapters stay on the Offline tab; this screen is only about work in flight.
 */
@Composable
fun DownloadQueueScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DownloadsViewModel = koinViewModel(key = "download-queue"),
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors

    val donePages = ui.active.sumOf { it.done }
    val totalPages = ui.active.sumOf { it.total }
    val fraction = if (totalPages == 0) 0f else donePages.toFloat() / totalPages

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = if (Desk.roomy) Desk.gutter else 16.dp, end = Desk.gutter, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack)
            Column(Modifier.weight(1f)) {
                Text("Download queue", style = NoriType.screenTitle, color = c.ink)
                Text(
                    when {
                        ui.active.isEmpty() -> "Nothing waiting"
                        totalPages == 0 -> "${ui.active.size} chapters"
                        else -> "$donePages of $totalPages pages · ${ui.active.size} chapters"
                    },
                    style = NoriType.small,
                    color = c.inkSoft,
                )
            }
        }

        if (ui.active.isNotEmpty()) {
            // Overall progress for the whole queue.
            Box(Modifier.padding(horizontal = Desk.gutter).fillMaxWidth().height(6.dp).clip(CircleShape).background(c.accentSoft)) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(c.accent),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Desk.gutter, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ui.canPause) {
                    PillButton(
                        onClick = viewModel::pauseAll,
                        text = "Pause all",
                        icon = NoriIcons.Pause,
                        filled = false,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (ui.canResume) {
                    PillButton(
                        onClick = viewModel::resumeAll,
                        text = "Resume all",
                        icon = NoriIcons.Play,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (ui.active.isEmpty()) {
            EmptyState(
                icon = NoriIcons.DownloadDone,
                title = "Queue is clear",
                hint = "Chapters you save from a story line up here while they download.",
                tint = c.pastels[3],
                modifier = Modifier.padding(top = 60.dp),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, top = 2.dp, bottom = Desk.bottomRoom),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(ui.active, key = { it.chapter.id }) { item ->
                    QueueRow(
                        item = item,
                        onPause = { viewModel.pause(item) },
                        onResume = { viewModel.resume(item) },
                        onCancel = { viewModel.cancel(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: ActiveDownload,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    val c = Nori.colors
    val fraction = if (item.total == 0) 0f else item.done.toFloat() / item.total
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.surface)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(
            url = item.manga.coverUrl(CoverSize.Thumb256),
            seed = item.manga.id,
            contentDescription = item.manga.title,
            modifier = Modifier.width(48.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                item.manga.title,
                style = NoriType.button,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(item.chapter.label)
                    item.chapter.title?.let { append(" · ").append(it) }
                },
                style = NoriType.small,
                color = c.inkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when (item.state) {
                    DownloadState.Downloading -> "Downloading · ${item.done}/${item.total} pages"
                    DownloadState.Queued -> "Waiting in line"
                    DownloadState.Paused -> "Paused · ${item.done}/${item.total} pages"
                    DownloadState.Failed -> "Failed · tap resume to retry"
                    DownloadState.Done -> "Saved"
                },
                style = NoriType.small,
                color = when (item.state) {
                    DownloadState.Failed -> c.statusCancelled
                    DownloadState.Downloading -> c.accent
                    else -> c.inkSoft
                },
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (item.state == DownloadState.Downloading || item.state == DownloadState.Queued) {
            ProgressRing(progress = fraction, modifier = Modifier.size(38.dp)) {
                Text(
                    "${(fraction * 100).toInt()}",
                    style = NoriType.small,
                    color = c.inkSoft,
                )
            }
            IconAction(NoriIcons.Pause, "Pause", onPause)
        } else {
            IconAction(
                if (item.state == DownloadState.Failed) NoriIcons.Refresh else NoriIcons.Play,
                if (item.state == DownloadState.Failed) "Retry" else "Resume",
                onResume,
                tint = c.accent,
            )
        }
        IconAction(NoriIcons.Close, "Remove", onCancel)
    }
}

@Composable
private fun IconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: androidx.compose.ui.graphics.Color? = null,
) {
    val c = Nori.colors
    Box(
        Modifier.size(38.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint ?: c.inkSoft, modifier = Modifier.size(19.dp))
    }
}
