package app.thraize.nori.core.nav

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf

/** Screens that open on top of the tab bar. */
sealed interface Route {
    data class Detail(val mangaId: String) : Route
    data class Reader(val mangaId: String, val chapterId: String, val startPage: Int? = null) : Route
    data object GenreBrowser : Route
    /** A list that loads more as you scroll: a tag across sources, one source, or a row opened as a page. */
    data class Browse(val spec: BrowseSpec) : Route
    /** Reading stats, streaks and the year in review. */
    data object Stats : Route

    data object DownloadQueue : Route

    /** One page of settings, opened from the You tab. */
    data class Settings(val page: SettingsPage) : Route
}

/** The pages the You tab opens. [Noir] is only ever offered while that mode is on. */
enum class SettingsPage { Reading, Downloads, Sources, Files, Noir }

/** A minimal back stack. Tabs live underneath it and keep their state. */
@Stable
class Navigator {
    val stack = mutableStateListOf<Route>()

    val top: Route? get() = stack.lastOrNull()

    fun push(route: Route) {
        if (top != route) stack.add(route)
    }

    /** Swap the top screen (used for next/previous chapter so Back returns to the story). */
    fun replaceTop(route: Route) {
        if (stack.isNotEmpty()) stack[stack.lastIndex] = route else stack.add(route)
    }

    fun pop(): Boolean = stack.isNotEmpty().also { if (it) stack.removeAt(stack.lastIndex) }
}
