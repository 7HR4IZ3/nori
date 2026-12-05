package app.thraize.nori.core.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.thraize.nori.domain.Manga

/**
 * Holding a title anywhere (Home, Browse, Explore, Library, a title's "more like this"...) opens one shared menu for it.
 * The app shell owns the menu; a card only has to say which title was held.
 */
class TitleMenuController {
    /** The title whose menu is open, if any. */
    var title by mutableStateOf<Manga?>(null)
        private set

    fun show(manga: Manga) {
        title = manga
    }

    fun dismiss() {
        title = null
    }
}

/** Null outside the app shell (previews, tests): a hold then does nothing. */
val LocalTitleMenu = staticCompositionLocalOf<TitleMenuController?> { null }
