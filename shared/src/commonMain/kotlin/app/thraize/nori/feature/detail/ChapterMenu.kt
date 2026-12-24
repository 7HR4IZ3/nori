package app.thraize.nori.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import app.thraize.nori.core.ui.components.sheetIsMenu
import app.thraize.nori.core.ui.components.breathing
import app.thraize.nori.core.ui.theme.pastelFor
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Dimension
import coil3.size.Size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.components.NoriSheet
import app.thraize.nori.core.ui.components.SourceIcon
import app.thraize.nori.core.ui.components.SourceMenuDivider
import app.thraize.nori.core.ui.components.SourceMenuRow
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.ChapterElsewhere
import app.thraize.nori.domain.Chapter
import app.thraize.nori.domain.source

/**
 * What holding down a chapter offers. Only the actions that make sense for that row show: Save becomes Remove once it
 * is saved, "Start over" only appears once you have started or finished it, and "Show parts" only on a merged chapter.
 */
@Composable
internal fun ChapterMenuSheet(
    row: ChapterRow,
    /** You are partway through this chapter (so "Continue" and "Start over" are meaningful). */
    continuingHere: Boolean,
    partsShown: Boolean,
    elsewhere: List<ChapterElsewhere>,
    /** The chapter's first page as a local file, once it has loaded. */
    preview: String?,
    previewPending: Boolean,
    onDismiss: () -> Unit,
    onRead: () -> Unit,
    onStartOver: () -> Unit,
    onToggleRead: () -> Unit,
    onReadUpTo: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onSaveNext: () -> Unit,
    onSelect: () -> Unit,
    onToggleParts: () -> Unit,
    onReadElsewhere: (ChapterElsewhere) -> Unit,
    onDetails: () -> Unit,
    /** Hide every upload by the chapter's scanlation group; null where the source has no groups to hide. */
    onBlockGroup: (() -> Unit)? = null,
) {
    val c = Nori.colors
    // Every choice closes the menu first, then does its thing.
    fun act(block: () -> Unit): () -> Unit = { onDismiss(); block() }
    NoriSheet(onDismiss = onDismiss) {
        // Everything scrolls together, so on a short screen the items stay reachable under the big preview.
        Column(if (sheetIsMenu) Modifier else Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState())) {
            // The preview stands on its own at the top: the chapter's first page, cropped from its top edge.
            if (!sheetIsMenu && (preview != null || previewPending)) ChapterPreview(preview, row.chapter.id)
            Text(
                row.chapter.label + if (row.parts.isEmpty()) "" else "  +${row.parts.size}",
                style = NoriType.sectionTitle,
                color = c.ink,
                modifier = if (sheetIsMenu) Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp) else Modifier.padding(top = 14.dp),
            )
            val sub = listOfNotNull(row.chapter.title, row.chapter.group).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(sub, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp).padding(horizontal = if (sheetIsMenu) 12.dp else 0.dp))
            }
            Spacer(Modifier.height(10.dp))
            MenuRow(NoriIcons.Play, if (continuingHere) "Continue" else "Read", act(onRead))
            if (row.read || continuingHere) MenuRow(NoriIcons.Refresh, "Start over", act(onStartOver))
            MenuRow(NoriIcons.Check, if (row.read) "Mark as unread" else "Mark as read", act(onToggleRead))
            MenuRow(NoriIcons.ChevronsDown, "Mark everything up to here as read", act(onReadUpTo))
            SourceMenuDivider()
            when (val s = row.status) {
                DlStatus.None -> MenuRow(NoriIcons.Download, "Save", act(onSave))
                DlStatus.Done -> MenuRow(NoriIcons.Trash, "Remove saved copy", act(onRemove))
                DlStatus.Queued, is DlStatus.Active -> MenuRow(NoriIcons.Close, "Cancel saving", act(onCancel))
                DlStatus.Failed -> MenuRow(NoriIcons.Refresh, "Retry saving", act(onRetry))
                DlStatus.Paused -> MenuRow(NoriIcons.Play, "Resume saving", act(onRetry))
            }
            MenuRow(NoriIcons.Download, "Save this and the next 5", act(onSaveNext))
            SourceMenuDivider()
            MenuRow(NoriIcons.SelectAll, "Select", act(onSelect))
            if (row.parts.isNotEmpty()) {
                MenuRow(NoriIcons.Library, if (partsShown) "Hide parts" else "Show parts (${row.parts.joinToString(", ") { it.number ?: it.label }})", act(onToggleParts))
            }
            // The same chapter on another source that carries this title: found in the background, so it appears when ready.
            elsewhere.forEach { e ->
                SourceMenuRow(
                    label = "Read on ${e.manga.source.title}",
                    selected = false,
                    onClick = act { onReadElsewhere(e) },
                    detail = e.chapter.label,
                ) { SourceIcon(e.manga.source, size = 24.dp, ring = false) }
            }
            MenuRow(NoriIcons.Info, "Chapter details", act(onDetails))
            val group = row.chapter.group
            if (onBlockGroup != null && group != null) MenuRow(NoriIcons.Close, "Hide chapters by $group", act(onBlockGroup))
        }
    }
}

/** A big-ish picture of the chapter's first page; a quiet tinted block with a soft pulse while it loads. */
@Composable
private fun ChapterPreview(path: String?, seed: String) {
    val c = Nori.colors
    val context = LocalPlatformContext.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(240.dp)
            .clip(shape)
            .border(1.dp, c.hairline, shape)
            .background(c.pastelFor(seed)),
    ) {
        if (path == null) {
            Box(Modifier.fillMaxSize().breathing().background(c.pastelFor(seed)))
        } else {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data("file://$path")
                    // Decoded near the size it is shown at: a tall webtoon strip is not loaded at full height for a thumbnail.
                    .size(Size(Dimension.Pixels(900), Dimension.Pixels(900)))
                    .crossfade(true)
                    .build(),
                contentDescription = "First page",
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    SourceMenuRow(label = label, selected = false, onClick = onClick) {
        Icon(icon, null, tint = Nori.colors.ink, modifier = Modifier.size(22.dp))
    }
}

/** The text of the "Chapter details" dialog. */
internal fun chapterDetails(chapter: Chapter, parts: List<Chapter>): String = buildList {
    add("Chapter: ${chapter.number ?: "-"}" + if (parts.isEmpty()) "" else " (+ ${parts.joinToString(", ") { it.number ?: it.label }})")
    chapter.volume?.let { add("Volume: $it") }
    chapter.title?.takeIf { it.isNotBlank() }?.let { add("Title: $it") }
    chapter.group?.let { add("Group: $it") }
    if (chapter.pages > 0) add("Pages: ${chapter.pages}")
    chapter.publishedAt?.take(10)?.let { add("Published: $it") }
    add("Language: ${chapter.language}")
    add("Source: ${chapter.source.title}")
}.joinToString("\n")
