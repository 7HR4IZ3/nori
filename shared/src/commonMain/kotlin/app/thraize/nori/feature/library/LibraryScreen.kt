package app.thraize.nori.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import app.thraize.nori.data.LibrarySort
import app.thraize.nori.core.ui.components.SourceMenuRow
import app.thraize.nori.core.ui.components.SourceMenu
import app.thraize.nori.core.ui.components.RoundIconButton
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.scaleIn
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
import app.thraize.nori.feature.files.rememberImportPicker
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
    val importFile = rememberImportPicker()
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

    // Chapter lists for the badges load in the background, two at a time; the shelf shows at once.
    LaunchedEffect(items.map { it.id }) { unread.refresh(items) }

    val visible = items.filter { m ->
        when (val f = filter) {
            LibraryFilter.All -> true
            is LibraryFilter.OnShelf -> shelfData.shelves[m.id] == f.shelf
            is LibraryFilter.InList -> f.name in shelfData.lists[m.id].orEmpty()
        }
    }
    val sorted = when (settingsData.librarySort) {
        LibrarySort.LastRead -> visible.sortedByDescending { progress[it.id]?.sequence ?: -1L }
        // The store keeps newest additions first.
        LibrarySort.Added -> visible
        LibrarySort.Title -> visible.sortedBy { it.title.lowercase() }
        // Most unread first; titles whose chapter list has not loaded yet go last.
        LibrarySort.Unread -> visible.sortedByDescending { unreadCount(chapterIds[it.id], progress[it.id]?.readChapterIds.orEmpty()) ?: -1 }
    }
    var showSort by remember { mutableStateOf(false) }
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
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Library", style = NoriType.screenTitle, color = c.ink, modifier = Modifier.weight(1f))
                if (items.size > 1) {
                    RoundIconButton(NoriIcons.Sort, "Sort: ${settingsData.librarySort.label}", onClick = { showSort = !showSort })
                }
            }
            if (items.isEmpty() && bookmarks.isEmpty()) {
                EmptyState(
                    icon = NoriIcons.Bookmark,
                    title = "Your shelf is empty",
                    hint = "Tap the bookmark on any story to keep it here, or on a page while reading.",
                    tint = c.pastels[4],
                    modifier = Modifier.padding(top = 60.dp),
                    action = { PillButton(onClick = importFile, text = "Import a CBZ or PDF", filled = false) },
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
                            modifier = Modifier.animateItem(),
                            onClick = { onOpenManga(manga) },
                            subtitle = progress[manga.id]?.lastChapterLabel,
                            unread = unreadCount(chapterIds[manga.id], progress[manga.id]?.readChapterIds.orEmpty()) ?: 0,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(showSort, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showSort = false },
            )
        }
        AnimatedVisibility(
            showSort,
            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 64.dp, end = 24.dp),
            enter = fadeIn() + scaleIn(transformOrigin = TransformOrigin(1f, 0f), initialScale = 0.9f),
            exit = fadeOut(),
        ) {
            SourceMenu(label = "Sort by") {
                LibrarySort.entries.forEach { sort ->
                    SourceMenuRow(
                        label = sort.label,
                        selected = sort == settingsData.librarySort,
                        onClick = { settings.update { it.copy(librarySort = sort) }; showSort = false },
                    ) { Icon(NoriIcons.Sort, null, tint = c.ink, modifier = Modifier.size(20.dp)) }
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
