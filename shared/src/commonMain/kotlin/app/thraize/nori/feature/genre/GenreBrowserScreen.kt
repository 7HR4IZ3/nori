package app.thraize.nori.feature.genre

import app.thraize.nori.core.ui.leaveOnEscape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thraize.nori.core.ui.PageScrollbar
import app.thraize.nori.core.ui.Desk
import app.thraize.nori.core.ui.components.EmptyState
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.components.RoundIconButton
import app.thraize.nori.core.ui.icons.NoriIcons
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.core.ui.theme.pastelFor
import app.thraize.nori.domain.MangaTag
import org.koin.compose.viewmodel.koinViewModel

/**
 * The tag directory. Genres are the headline: a grid of soft, colourful tiles. Themes, formats and audiences
 * are quieter chips beneath. A filter field narrows everything as you type.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreBrowserScreen(
    onBack: () -> Unit,
    onOpenTag: (MangaTag) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GenreBrowserViewModel = koinViewModel(),
) {
    val ui by viewModel.state.collectAsState()
    val c = Nori.colors
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    val needle = query.trim().lowercase()

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = if (Desk.roomy) Desk.gutter else 16.dp, end = Desk.gutter, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoundIconButton(NoriIcons.ChevronLeft, "Back", onBack)
            Text("Browse", style = NoriType.screenTitle, color = c.ink, modifier = Modifier.weight(1f))
        }

        when {
            ui.loading -> Column(Modifier.padding(horizontal = Desk.gutter, vertical = 4.dp)) {
                Box(Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(c.surface))
                Spacer(Modifier.height(18.dp))
                repeat(4) { row ->
                    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(2) { col ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(c.pastels[(row * 2 + col) % c.pastels.size]),
                            )
                        }
                    }
                }
            }
            ui.error -> EmptyState(
                icon = NoriIcons.CloudOff,
                title = "Can't load tags",
                hint = "Check your connection and try again.",
                tint = c.pastels[5],
                modifier = Modifier.padding(top = 70.dp),
                action = { PillButton(onClick = viewModel::load, text = "Retry", icon = NoriIcons.Refresh) },
            )
            else -> {
                val groups = remember(ui.groups, needle) {
                    if (needle.isEmpty()) ui.groups
                    else ui.groups.mapNotNull { g ->
                        g.tags.filter { it.name.lowercase().contains(needle) }
                            .takeIf { it.isNotEmpty() }
                            ?.let { TagGroup(g.title, it) }
                    }
                }
                Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = Desk.gutter, end = Desk.gutter, top = 0.dp, bottom = Desk.bottomRoom),
                ) {
                    item(key = "filter") { FilterField(query, onChange = { query = it }, modifier = Modifier.padding(bottom = 20.dp).then(if (Desk.roomy) Modifier.widthIn(max = 460.dp) else Modifier)) }

                    if (groups.isEmpty()) {
                        item(key = "none") {
                            EmptyState(
                                icon = NoriIcons.Search,
                                title = "No tag matches",
                                hint = "Try a shorter word.",
                                modifier = Modifier.padding(top = 30.dp),
                            )
                        }
                    }
                    items(groups, key = { it.title }) { group ->
                        Column(Modifier.padding(bottom = 24.dp)) {
                            Row(
                                Modifier.padding(start = 4.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(group.title, style = NoriType.sectionTitle, color = c.ink)
                                Text("  ${group.tags.size}", style = NoriType.sectionTitle, color = c.inkSoft)
                            }
                            if (group.title == "Genres") {
                                // Two columns of tiles (more in a wide window), built as rows so the whole screen stays one lazy list.
                                val roomy = Desk.roomy
                                BoxWithConstraints {
                                    val columns = if (roomy) (maxWidth / 210.dp).toInt().coerceAtLeast(2) else 2
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        group.tags.chunked(columns).forEach { line ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                line.forEach { tag ->
                                                    GenreTile(tag, onClick = { onOpenTag(tag) }, modifier = Modifier.weight(1f))
                                                }
                                                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                    }
                                }
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    group.tags.forEach { tag -> TagPill(tag, group.title, onClick = { onOpenTag(tag) }) }
                                }
                            }
                        }
                    }
                }
                PageScrollbar(listState)
                }
            }
        }
    }
}

/** A genre as a soft pastel tile: serif name on the left, a small arrow to say "open". */
@Composable
private fun GenreTile(tag: MangaTag, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Nori.colors
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .height(64.dp)
            .clip(shape)
            .background(c.pastelFor(tag.id))
            .border(1.dp, c.hairline.copy(alpha = 0.6f), shape)
            .clickable(role = Role.Button, onClickLabel = tag.name, onClick = onClick)
            .padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            tag.name,
            style = NoriType.sectionTitle.copy(fontSize = 16.sp),
            color = c.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(c.surface.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) { Icon(NoriIcons.ChevronRight, null, tint = c.ink, modifier = Modifier.size(15.dp)) }
    }
}

/** Themes, formats and audiences: quiet chips, tinted per group so the sections read apart. */
@Composable
private fun TagPill(tag: MangaTag, groupTitle: String, onClick: () -> Unit) {
    val c = Nori.colors
    val tint: Color = when (groupTitle) {
        "Themes" -> c.pastels[1]
        "Formats" -> c.pastels[3]
        "Audiences" -> c.pastels[0]
        else -> c.pastels[4]
    }
    Text(
        tag.name,
        style = NoriType.chip,
        color = c.ink,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(tint.copy(alpha = if (c.isDark) 0.9f else 0.7f))
            .clickable(role = Role.Button, onClickLabel = tag.name, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
private fun FilterField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Nori.colors
    val focus = LocalFocusManager.current
    Row(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(CircleShape)
            .background(c.surface)
            .border(1.dp, c.hairline, CircleShape)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NoriIcons.Search, null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Filter tags", style = NoriType.caption, color = c.inkSoft)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = NoriType.caption.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().leaveOnEscape(),
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Clear") { onChange("") },
                contentAlignment = Alignment.Center,
            ) { Icon(NoriIcons.Close, "Clear", tint = c.inkSoft, modifier = Modifier.size(16.dp)) }
        }
    }
}
