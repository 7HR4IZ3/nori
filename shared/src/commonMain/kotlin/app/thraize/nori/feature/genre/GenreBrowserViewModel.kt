package app.thraize.nori.feature.genre

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.nori.data.MangaRepository
import app.thraize.nori.domain.MangaTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TagGroup(val title: String, val tags: List<MangaTag>)

data class GenreBrowserUi(
    val loading: Boolean = true,
    val error: Boolean = false,
    val groups: List<TagGroup> = emptyList(),
)

/** The full MangaDex tag directory, grouped the way it's filed on the site. */
class GenreBrowserViewModel(
    private val repository: MangaRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(GenreBrowserUi())
    val state: StateFlow<GenreBrowserUi> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = false) }
        viewModelScope.launch {
            try {
                val tags = repository.allTags()
                val groups = GroupOrder.mapNotNull { group ->
                    val matches = tags.filter { it.group == group && it.name.isNotBlank() }
                        .sortedBy { it.name.lowercase() }
                    if (matches.isEmpty()) null else TagGroup(group.label(), matches)
                }
                _state.update { it.copy(loading = false, groups = groups, error = groups.isEmpty()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = true) }
            }
        }
    }

    private fun String.label(): String = when (this) {
        "genre" -> "Genres"
        "theme" -> "Themes"
        "format" -> "Formats"
        "demographic" -> "Audiences"
        else -> replaceFirstChar { it.uppercase() } + "s"
    }

    private companion object {
        val GroupOrder = listOf("genre", "theme", "format", "demographic")
    }
}
