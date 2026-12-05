package app.thraize.nori.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import app.thraize.nori.core.ui.HideDockWhile
import app.thraize.nori.core.ui.components.NoriSheet
import app.thraize.nori.core.ui.components.OptionLabel
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.data.Shelf
import app.thraize.nori.data.ShelfData
import app.thraize.nori.data.ShelfStore
import app.thraize.nori.data.UnreadTracker
import app.thraize.nori.data.unreadCount
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.thraize.nori.core.config.NoriConfig
import app.thraize.nori.core.ui.components.CoverImage
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.MangaCard
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.Bookmark
import app.thraize.nori.data.BookmarkStore
import app.thraize.nori.data.LibraryStore
import app.thraize.nori.data.Settings
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.coverUrlOf
import org.koin.compose.koinInject

/** The user's shelf: bookmarked pages first, then stories they keep, most recently read first. */
/** Which part of the library is showing. */
private sealed interface LibraryFilter {
    data object All : LibraryFilter
    data class OnShelf(val shelf: Shelf) : LibraryFilter
    data class InList(val name: String) : LibraryFilter
}

@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    library: LibraryStore = koinInject(),
    progressStore: ProgressStore = koinInject(),
    bookmarkStore: BookmarkStore = koinInject(),
    shelves: ShelfStore = koinInject(),
    unread: UnreadTracker = koinInject(),
    settings: Settings = koinInject(),
    onOpenManga: (Manga) -> Unit = {},
    onOpenBookmark: (Bookmark) -> Unit = {},
) {
    val settingsData by settings.data.collectAsState()
    val savedItems by library.items.collectAsState()
    val savedBookmarks by bookmarkStore.items.collectAsState()
    // Titles of adult-only sources stay out of sight unless Noir mode is on.
    val items = remember(savedItems, settingsData.noir) { savedItems.filter { settings.isVisible(it.id) } }
    val bookmarks = remember(savedBookmarks, settingsData.noir) { savedBookmarks.filter { settings.isVisible(it.mangaId) } }
    val progress by progressStore.progress.collectAsState()
    val shelfData by shelves.data.collectAsState()
    val chapterIds by unread.chapterIds.collectAsState()
    val c = Nori.colors

    var filter by remember { mutableStateOf<LibraryFilter>(LibraryFilter.All) }
    var organizing by remember { mutableStateOf<Manga?>(null) }
    // The dock sits where the organise sheet's buttons are: tuck it away while the sheet is open.
    HideDockWhile(organizing != null)

    // Chapter lists for the badges load in the background, two at a time; the shelf shows at once.
    LaunchedEffect(items.map { it.id }) { unread.refresh(items) }

    val visible = items.filter { m ->
        when (val f = filter) {
            LibraryFilter.All -> true
            is LibraryFilter.OnShelf -> shelfData.shelves[m.id] == f.shelf
            is LibraryFilter.InList -> f.name in shelfData.lists[m.id].orEmpty()
        }
    }
    val sorted = visible.sortedByDescending { progress[it.id]?.sequence ?: -1L }
    // A filter whose last title was removed would leave an empty screen: fall back to everything.
    LaunchedEffect(items.size, shelfData) {
        val f = filter
        if (f != LibraryFilter.All && items.none { m ->
                when (f) {
                    LibraryFilter.All -> true
                    is LibraryFilter.OnShelf -> shelfData.shelves[m.id] == f.shelf
                    is LibraryFilter.InList -> f.name in shelfData.lists[m.id].orEmpty()
                }
            }
        ) filter = LibraryFilter.All
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text("Library", style = NoriType.screenTitle, color = c.ink, modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp))
            if (items.isEmpty() && bookmarks.isEmpty()) {
                EmptyState(
                    icon = NoriIcons.Bookmark,
                    title = "Your shelf is empty",
                    hint = "Tap the bookmark on any story to keep it here, or on a page while reading.",
                    tint = c.pastels[4],
                    modifier = Modifier.padding(top = 60.dp),
                )
                return@Column
            }
            if (items.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "f-all") { FilterChip("All", filter == LibraryFilter.All) { filter = LibraryFilter.All } }
                    items(Shelf.entries, key = { "f-${it.name}" }) { shelf ->
                        val count = items.count { shelfData.shelves[it.id] == shelf }
                        if (count > 0) FilterChip("${shelf.label} · $count", filter == LibraryFilter.OnShelf(shelf)) { filter = LibraryFilter.OnShelf(shelf) }
                    }
                    items(shelfData.listNames, key = { "l-$it" }) { name ->
                        val count = items.count { name in shelfData.lists[it.id].orEmpty() }
                        FilterChip("$name · $count", filter == LibraryFilter.InList(name)) { filter = LibraryFilter.InList(name) }
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(104.dp),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 140.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (bookmarks.isNotEmpty() && filter == LibraryFilter.All) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "bookmarks") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Bookmarks", style = NoriType.sectionTitle, color = c.ink)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(bookmarks, key = { "${it.chapterId}:${it.page}" }) { b ->
                                    BookmarkCard(b) { onOpenBookmark(b) }
                                }
                            }
                        }
                    }
                }
                if (sorted.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "shelf-title") {
                        Text(
                            when (val f = filter) {
                                LibraryFilter.All -> "Shelf"
                                is LibraryFilter.OnShelf -> f.shelf.label
                                is LibraryFilter.InList -> f.name
                            },
                            style = NoriType.sectionTitle,
                            color = c.ink,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(sorted, key = { it.id }) { manga ->
                        MangaCard(
                            manga = manga,
                            stats = null,
                            onClick = { onOpenManga(manga) },
                            subtitle = progress[manga.id]?.lastChapterLabel,
                            unread = unreadCount(chapterIds[manga.id], progress[manga.id]?.readChapterIds.orEmpty()) ?: 0,
                            onLongClick = { organizing = manga },
                        )
                    }
                }
            }
        }

        AnimatedVisibility(organizing != null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { organizing = null },
            )
        }
        AnimatedVisibility(
            organizing != null,
            Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            val target = organizing
            if (target != null) {
                NoriSheet(
                    onDismiss = { organizing = null },
                    footer = {
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(
                                onClick = { library.toggle(target); organizing = null },
                                text = "Remove from library",
                                icon = NoriIcons.Trash,
                                filled = false,
                                modifier = Modifier.weight(1f),
                            )
                            PillButton(onClick = { organizing = null }, text = "Done", modifier = Modifier.weight(1f))
                        }
                    },
                ) {
                    OrganizePanel(target, shelfData, shelves)
                }
            }
        }
    }
}

@Composable
private fun FilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val c = Nori.colors
    Text(
        text,
        style = NoriType.chip,
        color = if (selected) c.onAccent else c.ink,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) c.accent else c.accentSoft)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}

/** Shelf choice (one of three, or none) and the reader's own lists (any number) for one title, plus making a new list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrganizePanel(manga: Manga, data: ShelfData, shelves: ShelfStore) {
    val c = Nori.colors
    var newList by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(manga.title, style = NoriType.sectionTitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Column {
            OptionLabel("Shelf")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                val current = data.shelves[manga.id]
                Shelf.entries.forEach { shelf ->
                    FilterChip(shelf.label, current == shelf) { shelves.setShelf(manga.id, if (current == shelf) null else shelf) }
                }
            }
        }
        Column {
            OptionLabel("Lists")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                data.listNames.forEach { name ->
                    FilterChip(name, name in data.lists[manga.id].orEmpty()) { shelves.toggleInList(manga.id, name) }
                }
                if (data.listNames.isEmpty()) Text("No lists yet", style = NoriType.small, color = c.inkSoft)
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(44.dp).clip(CircleShape).background(c.canvas).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (newList.isEmpty()) Text("New list", style = NoriType.caption, color = c.inkSoft)
                    BasicTextField(
                        value = newList,
                        onValueChange = { newList = it.take(24) },
                        singleLine = true,
                        textStyle = NoriType.caption.copy(color = c.ink),
                        cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                PillButton(
                    onClick = {
                        shelves.createList(newList)
                        if (newList.isNotBlank()) shelves.toggleInList(manga.id, newList.trim())
                        newList = ""
                    },
                    text = "Add",
                    enabled = newList.isNotBlank(),
                )
            }
        }
    }
}

@Composable
private fun BookmarkCard(bookmark: Bookmark, onClick: () -> Unit) {
    val c = Nori.colors
    Column(Modifier.width(96.dp).clickable(role = Role.Button, onClick = onClick)) {
        CoverImage(
            url = coverUrlOf(bookmark.mangaId, bookmark.coverFile, CoverSize.Thumb256),
            seed = bookmark.mangaId,
            contentDescription = bookmark.mangaTitle,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, c.hairline, RoundedCornerShape(14.dp)),
        )
        Text(
            "${bookmark.chapterLabel} · p. ${bookmark.page + 1}",
            style = NoriType.chip,
            color = c.ink,
            maxLines = 1,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(bookmark.mangaTitle, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
