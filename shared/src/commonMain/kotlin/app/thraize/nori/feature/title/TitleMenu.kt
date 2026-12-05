package app.thraize.nori.feature.title

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.nav.BrowseSpec
import app.thraize.nori.core.ui.HideDockWhile
import app.thraize.nori.core.ui.PlatformBackHandler
import app.thraize.nori.core.ui.TitleMenuController
import app.thraize.nori.core.ui.components.CoverImage
import app.thraize.nori.core.ui.components.NoriSheet
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.SourceIcon
import app.thraize.nori.core.ui.components.SourceMenuDivider
import app.thraize.nori.core.ui.components.SourceMenuRow
import app.thraize.nori.core.ui.components.SourceStack
import app.thraize.nori.core.ui.components.TagChip
import app.thraize.nori.core.ui.components.label
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.ui.theme.pastelFor
import app.thraize.nori.data.LibraryStore
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.data.ProgressStore
import app.thraize.nori.data.Settings
import app.thraize.nori.data.Shelf
import app.thraize.nori.data.ShelfStore
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.Manga
import app.thraize.nori.domain.MangaTag
import app.thraize.nori.domain.coverUrl
import app.thraize.nori.domain.source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * The shared menu for a held title, drawn over everything (dock included). Opening it makes no requests: it only uses
 * what the card already knows. Anything that needs the network (similar titles, other sources) runs when tapped.
 */
@Composable
fun TitleMenuLayer(
    controller: TitleMenuController,
    onOpen: (Manga) -> Unit,
    onRead: (mangaId: String, chapterId: String) -> Unit,
    onBrowse: (BrowseSpec) -> Unit,
) {
    val shown = controller.title
    HideDockWhile(shown != null)
    PlatformBackHandler(shown != null) { controller.dismiss() }
    // Kept after the title is gone so the sheet slides out with its content instead of collapsing.
    var last by remember { mutableStateOf<Manga?>(null) }
    if (shown != null) last = shown

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(shown != null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { controller.dismiss() },
            )
        }
        AnimatedVisibility(
            shown != null,
            Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            last?.let { manga ->
                TitleMenuSheet(
                    manga = manga,
                    onDismiss = controller::dismiss,
                    onOpen = onOpen,
                    onRead = onRead,
                    onBrowse = onBrowse,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TitleMenuSheet(
    manga: Manga,
    onDismiss: () -> Unit,
    onOpen: (Manga) -> Unit,
    onRead: (mangaId: String, chapterId: String) -> Unit,
    onBrowse: (BrowseSpec) -> Unit,
    library: LibraryStore = koinInject(),
    shelves: ShelfStore = koinInject(),
    progress: ProgressStore = koinInject(),
    settings: Settings = koinInject(),
    repository: MangaRepository = koinInject(),
) {
    val c = Nori.colors
    val scope = rememberCoroutineScope()
    val items by library.items.collectAsState()
    val shelfData by shelves.data.collectAsState()
    val reading by progress.progress.collectAsState()
    val prefs by settings.data.collectAsState()

    val inLibrary = items.any { it.id == manga.id }
    val mine = reading[manga.id]
    // Partway through a chapter: pick it up. Otherwise the title page offers the right next chapter.
    val continuing = mine != null && mine.lastChapterId !in mine.readChapterIds
    val muted = manga.id in prefs.mutedTitles

    var showLists by remember(manga.id) { mutableStateOf(false) }
    var busy by remember(manga.id) { mutableStateOf<String?>(null) }
    var others by remember(manga.id) { mutableStateOf<List<Manga>?>(null) }

    // Shelves and lists belong to titles you keep: using one keeps the title, with its full details when they can be had.
    suspend fun keep() {
        if (library.contains(manga.id)) return
        val full = try {
            repository.manga(manga.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            manga
        }
        library.toggle(full)
    }

    fun act(block: () -> Unit): () -> Unit = { onDismiss(); block() }

    NoriSheet(onDismiss = onDismiss) {
        Column(Modifier.heightIn(max = 640.dp).verticalScroll(rememberScrollState())) {
            // The cover, on its own at the top.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, c.hairline, RoundedCornerShape(20.dp))
                    .background(c.pastelFor(manga.id)),
            ) {
                CoverImage(
                    url = manga.coverUrl(CoverSize.Medium512),
                    seed = manga.id,
                    contentDescription = manga.title,
                    modifier = Modifier.fillMaxSize(),
                )
                SourceStack(manga.source, manga.alsoOn, Modifier.align(Alignment.BottomStart).padding(10.dp))
            }

            Text(
                manga.title,
                style = NoriType.sectionTitle,
                color = c.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 14.dp),
            )
            val sub = listOfNotNull(
                manga.authors.takeIf { it.isNotEmpty() }?.joinToString(", "),
                manga.status.label().takeIf { it.isNotEmpty() },
                manga.year?.toString(),
            ).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(sub, style = NoriType.small, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            // Tags are shortcuts: tap one for more of it, across every source.
            val tags = (manga.tags.filter { it.group.equals("genre", ignoreCase = true) } + manga.tags.filterNot { it.group.equals("genre", ignoreCase = true) })
                .take(6)
            if (tags.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tags.forEach { tag ->
                        TagChip(
                            tag.name,
                            c.pastels[(tag.id.hashCode() and Int.MAX_VALUE) % c.pastels.size],
                            onClick = act { onBrowse(BrowseSpec.Tag(tag.name, tag.id)) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            MenuRow(NoriIcons.Play, if (continuing) "Continue ${mine?.lastChapterLabel.orEmpty()}".trim() else "Open") {
                act { if (continuing && mine != null) onRead(manga.id, mine.lastChapterId) else onOpen(manga) }()
            }

            // Library, shelf and lists.
            if (inLibrary) {
                MenuRow(NoriIcons.Trash, "Remove from library") { act { library.toggle(manga) }() }
            } else {
                MenuRow(NoriIcons.Library, "Add to library", detail = if (busy == "keep") "Adding…" else null) {
                    busy = "keep"
                    scope.launch { keep(); busy = null }
                }
            }
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("Shelf", style = NoriType.small, color = c.inkSoft, modifier = Modifier.padding(bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    val current = shelfData.shelves[manga.id]
                    Shelf.entries.forEach { shelf ->
                        PickChip(shelf.label, current == shelf) {
                            scope.launch {
                                keep()
                                shelves.setShelf(manga.id, if (current == shelf) null else shelf)
                            }
                        }
                    }
                }
            }
            MenuRow(NoriIcons.Bookmark, if (showLists) "Hide lists" else "Add to list…") { showLists = !showLists }
            if (showLists) {
                ListsPanel(
                    manga = manga,
                    names = shelfData.listNames,
                    memberOf = shelfData.lists[manga.id].orEmpty(),
                    onToggle = { name -> scope.launch { keep(); shelves.toggleInList(manga.id, name) } },
                    onCreate = { name ->
                        scope.launch {
                            keep()
                            shelves.createList(name)
                            shelves.toggleInList(manga.id, name.trim())
                        }
                    },
                )
            }
            SourceMenuDivider()

            // Discovery. These ask the sites, so they run when tapped, with a quiet "finding" note while they do.
            MenuRow(NoriIcons.Sparkle, "More like this", detail = if (busy == "similar") "Finding…" else null) {
                if (busy == null) {
                    busy = "similar"
                    scope.launch {
                        val similar = try {
                            repository.similar(manga, 24)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            emptyList()
                        }
                        val tag: MangaTag? = manga.tags.firstOrNull { it.group.equals("genre", ignoreCase = true) } ?: manga.tags.firstOrNull()
                        busy = null
                        onDismiss()
                        onBrowse(
                            BrowseSpec.Section(
                                id = "similar", title = "Like ${manga.title}", items = similar,
                                like = tag?.let { BrowseSpec.Tag(it.name, it.id) }, exclude = manga.id,
                            ),
                        )
                    }
                }
            }
            val authorId = manga.authorIds.firstOrNull()
            val author = manga.authors.firstOrNull()
            if (authorId != null && author != null) {
                MenuRow(NoriIcons.You, "More by $author") { act { onBrowse(BrowseSpec.Author(author, authorId)) }() }
            }
            if (repository.sourceKinds.size > 1) {
                MenuRow(NoriIcons.Globe, "Find on other sources", detail = if (busy == "others") "Searching…" else null) {
                    if (busy == null && others == null) {
                        busy = "others"
                        scope.launch {
                            others = try {
                                repository.alternatives(manga)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                emptyList()
                            }
                            busy = null
                        }
                    }
                }
                others?.let { found ->
                    if (found.isEmpty()) {
                        SourceMenuRow(label = "Not found on other sources", selected = false, enabled = false, onClick = {}) {
                            Icon(NoriIcons.Close, null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
                        }
                    }
                    found.forEach { alt ->
                        SourceMenuRow(
                            label = "Read on ${alt.source.title}",
                            selected = false,
                            onClick = act { onOpen(alt) },
                            detail = alt.title,
                        ) { SourceIcon(alt.source, size = 24.dp, ring = false) }
                    }
                }
            }
            if (inLibrary) {
                SourceMenuDivider()
                MenuRow(
                    if (muted) NoriIcons.Updates else NoriIcons.Pause,
                    if (muted) "Unmute updates" else "Mute updates",
                    detail = if (muted) "No new-chapter alerts for this title" else null,
                ) {
                    settings.update { it.copy(mutedTitles = if (muted) it.mutedTitles - manga.id else it.mutedTitles + manga.id) }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, detail: String? = null, onClick: () -> Unit) {
    SourceMenuRow(label = label, selected = false, onClick = onClick, detail = detail) {
        Icon(icon, null, tint = Nori.colors.ink, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun PickChip(text: String, selected: Boolean, onClick: () -> Unit) {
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

/** The reader's own lists: tap one to put the title in or take it out, or make a new one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListsPanel(
    manga: Manga,
    names: List<String>,
    memberOf: Set<String>,
    onToggle: (String) -> Unit,
    onCreate: (String) -> Unit,
) {
    val c = Nori.colors
    var newList by remember(manga.id) { mutableStateOf("") }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            names.forEach { name -> PickChip(name, name in memberOf) { onToggle(name) } }
            if (names.isEmpty()) Text("No lists yet", style = NoriType.small, color = c.inkSoft)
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
                onClick = { onCreate(newList); newList = "" },
                text = "Add",
                enabled = newList.isNotBlank(),
            )
        }
    }
}
