package app.thraize.nori.feature.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.thraize.nori.core.ui.components.NoriSheet
import app.thraize.nori.core.ui.components.OptionLabel
import app.thraize.nori.core.ui.components.PillButton
import app.thraize.nori.core.ui.theme.Nori
import app.thraize.nori.core.ui.theme.NoriType
import app.thraize.nori.data.ExploreFilters
import app.thraize.nori.data.today
import app.thraize.nori.domain.ContentRating
import app.thraize.nori.domain.MangaTag

private val Demographics = listOf("shounen" to "Shounen", "shoujo" to "Shoujo", "seinen" to "Seinen", "josei" to "Josei")
private val Statuses = listOf("ongoing" to "Ongoing", "completed" to "Completed", "hiatus" to "Hiatus", "cancelled" to "Cancelled")

/**
 * Explore's filter sheet. Tag chips cycle through three states: off, included, excluded.
 * Nothing is applied until "Show results" is tapped, so backing out leaves the search untouched.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExploreFilterSheet(
    onDismiss: () -> Unit,
    initial: ExploreFilters,
    tags: List<MangaTag>,
    allowedRatings: List<ContentRating>,
    onApply: (ExploreFilters) -> Unit,
) {
    val c = Nori.colors
    var draft by remember(initial) { mutableStateOf(initial) }
    val years = remember { val now = today().year; (now downTo now - 9).toList() }

    NoriSheet(
        onDismiss = onDismiss,
        footer = {
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillButton(
                    onClick = { draft = ExploreFilters() },
                    text = "Reset",
                    filled = false,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    onClick = { onApply(draft) },
                    text = if (draft.isEmpty) "Show results" else "Show results · ${draft.count}",
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Filters", style = NoriType.sectionTitle, color = c.ink)

        if (tags.isNotEmpty()) {
            Column {
                OptionLabel("Tags")
                Text(
                    "Tap once to include, twice to exclude",
                    style = NoriType.small,
                    color = c.inkSoft,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    tags.forEach { tag ->
                        val included = tag.id in draft.includedTagIds
                        val excluded = tag.id in draft.excludedTagIds
                        Text(
                            tag.name,
                            style = NoriType.chip,
                            color = when {
                                included -> c.onAccent
                                excluded -> c.statusCancelled
                                else -> c.ink
                            },
                            textDecoration = if (excluded) TextDecoration.LineThrough else null,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    when {
                                        included -> c.accent
                                        excluded -> c.pastels[5]
                                        else -> c.canvas
                                    },
                                )
                                .clickable(role = Role.Checkbox, onClickLabel = tag.name) {
                                    draft = when {
                                        included -> draft.copy(
                                            includedTagIds = draft.includedTagIds - tag.id,
                                            excludedTagIds = draft.excludedTagIds + tag.id,
                                        )
                                        excluded -> draft.copy(excludedTagIds = draft.excludedTagIds - tag.id)
                                        else -> draft.copy(includedTagIds = draft.includedTagIds + tag.id)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }

        Column {
            OptionLabel("Status")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Statuses.forEach { (key, label) ->
                    ToggleChip(label, key in draft.statuses) {
                        draft = draft.copy(statuses = draft.statuses.toggle(key))
                    }
                }
            }
        }

        Column {
            OptionLabel("Audience")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Demographics.forEach { (key, label) ->
                    ToggleChip(label, key in draft.demographics) {
                        draft = draft.copy(demographics = draft.demographics.toggle(key))
                    }
                }
            }
        }

        Column {
            OptionLabel("Year")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                ToggleChip("Any", draft.year == null) { draft = draft.copy(year = null) }
                years.forEach { year ->
                    ToggleChip(year.toString(), draft.year == year) {
                        draft = draft.copy(year = if (draft.year == year) null else year)
                    }
                }
            }
        }

        if (allowedRatings.size > 1) {
            Column {
                OptionLabel("Content")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    allowedRatings.forEach { rating ->
                        ToggleChip(rating.label(), rating.api in draft.contentRatings) {
                            draft = draft.copy(contentRatings = draft.contentRatings.toggle(rating.api))
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = Nori.colors
    Text(
        label,
        style = NoriType.chip,
        color = if (selected) c.onAccent else c.ink,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) c.accent else c.canvas)
            .clickable(role = Role.Checkbox, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

private fun Set<String>.toggle(value: String): Set<String> =
    if (value in this) this - value else this + value

private fun ContentRating.label(): String = when (this) {
    ContentRating.Safe -> "Safe"
    ContentRating.Suggestive -> "Suggestive"
    ContentRating.Erotica -> "Erotica"
    ContentRating.Pornographic -> "Pornographic"
}
