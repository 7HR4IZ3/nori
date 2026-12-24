package app.thraize.nori.feature.downloads

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.components.CoverImage
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.ProgressRing
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.util.formatBytes
import app.thraize.nori.data.downloads.DownloadState
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.coverUrl
import app.thraize.nori.feature.detail.ConfirmDialog
import org.koin.compose.viewmodel.koinViewModel

/** Everything saved on this device, plus what's downloading right now. */
@Composable
fun DownloadsScreen(
    modifier: Modifier = Modifier,
    viewModel: DownloadsViewModel = koinViewModel(),
    onOpenManga: (Manga) -> Unit = {},
    onOpenQueue: () -> Unit = {},
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors
    val gridState = rememberLazyGridState()
    var removing by remember { mutableStateOf<SavedItem?>(null) }

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Desk.gutter, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Offline", style = NoriType.screenTitle, color = c.ink)
                if (ui.saved.isNotEmpty()) {
                    Text("${formatBytes(ui.totalBytes)} on this device", style = NoriType.caption, color = c.inkSoft)
                }
            }
            if (ui.active.isNotEmpty() || ui.canResume) {
                RoundIconButton(NoriIcons.Download, "Download queue", onOpenQueue)
                Spacer(Modifier.width(8.dp))
            }
            if (ui.canResume) PillButton(onClick = viewModel::resumeAll, text = "Resume", icon = NoriIcons.Play)
        }

        if (ui.active.isEmpty() && ui.saved.isEmpty()) {
            EmptyState(
                icon = NoriIcons.Download,
                title = "Nothing saved yet",
                hint = "Open a story and tap the download icon on a chapter. Saved chapters read without internet.",
                tint = c.pastels[3],
                modifier = Modifier.padding(top = 50.dp),
            )
        } else {
            Box(Modifier.fillMaxSize()) { LazyVerticalGrid(
                state = gridState,
                columns = Desk.wideCards(),
                contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, bottom = Desk.bottomRoom),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (ui.active.isNotEmpty()) {
                    item(key = "active-title", span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Downloading", ui.active.size) }
                    items(ui.active, key = { "a-" + it.chapter.id }) { ActiveRow(it) { viewModel.cancel(it) } }
                }
                if (ui.saved.isNotEmpty()) {
                    item(key = "saved-title", span = { GridItemSpan(maxLineSpan) }) { SectionTitle("Saved", ui.saved.size) }
                    items(ui.saved, key = { "s-" + it.saved.manga.id }) { item ->
                        Box(Modifier.animateItem()) { SavedRow(item, onOpen = { onOpenManga(item.saved.manga) }, onRemove = { removing = item }) }
                    }
                }
            }
            PageScrollbar(gridState) }
        }
    }

    removing?.let { item ->
        ConfirmDialog(
            title = "Remove ${item.saved.manga.title}?",
            body = "${item.saved.doneChapters.size} saved chapters (${formatBytes(item.saved.bytes)}) will be deleted from this device.",
            confirm = "Remove",
            onConfirm = { viewModel.removeManga(item.saved.manga.id); removing = null },
            onDismiss = { removing = null },
        )
    }
}

@Composable
private fun SectionTitle(text: String, count: Int) {
    val c = Nori.colors
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = NoriType.sectionTitle, color = c.ink)
        Text("  $count", style = NoriType.sectionTitle, color = c.inkSoft)
    }
}

@Composable
private fun ActiveRow(item: ActiveDownload, onCancel: () -> Unit) {
    val c = Nori.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.surface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fraction = if (item.total == 0) 0f else item.done.toFloat() / item.total
        ProgressRing(progress = fraction, modifier = Modifier.size(46.dp)) {
            Icon(
                when (item.state) {
                    DownloadState.Downloading -> NoriIcons.Download
                    DownloadState.Failed -> NoriIcons.Refresh
                    DownloadState.Paused -> NoriIcons.Pause
                    else -> NoriIcons.Hourglass
                },
                null, tint = c.accent, modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.manga.title, style = NoriType.button, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val status = when (item.state) {
                DownloadState.Downloading -> "${item.chapter.label} · ${item.done}/${item.total} pages"
                DownloadState.Queued -> "${item.chapter.label} · Waiting"
                DownloadState.Paused -> "${item.chapter.label} · Paused"
                DownloadState.Failed -> "${item.chapter.label} · Failed"
                DownloadState.Done -> item.chapter.label
            }
            Text(status, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Cancel", onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) { Icon(NoriIcons.Close, "Cancel", tint = c.inkSoft, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
private fun SavedRow(item: SavedItem, onOpen: () -> Unit, onRemove: () -> Unit) {
    val c = Nori.colors
    val manga = item.saved.manga
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.surface)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(
            // Prefer the copy saved on the device so this works with no connection.
            url = item.coverPath?.let { "file://$it" } ?: manga.coverUrl(CoverSize.Thumb256),
            seed = manga.id,
            contentDescription = manga.title,
            modifier = Modifier.width(64.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(manga.title, style = NoriType.button, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val n = item.saved.doneChapters.size
            Text(
                "$n ${if (n == 1) "chapter" else "chapters"} · ${formatBytes(item.saved.bytes)}",
                style = NoriType.small,
                color = c.inkSoft,
            )
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Remove", onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) { Icon(NoriIcons.Trash, "Remove", tint = c.inkSoft, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.height(0.dp))
    }
}
