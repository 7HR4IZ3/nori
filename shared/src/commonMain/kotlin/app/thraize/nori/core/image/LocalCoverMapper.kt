package app.thraize.nori.core.image

import app.thraize.nori.domain.LOCAL_COVER_PREFIX
import coil3.map.Mapper
import coil3.request.Options
import okio.Path

/**
 * Covers of imported files are stored as `nori-local:<title>/cover.jpg`, relative to the saved-chapters folder, so they keep working
 * when the app's folder moves (a restored device, an iOS container change). This turns one into the file it names.
 */
class LocalCoverMapper(private val root: Path) : Mapper<String, Path> {
    override fun map(data: String, options: Options): Path? =
        if (data.startsWith(LOCAL_COVER_PREFIX)) root / data.removePrefix(LOCAL_COVER_PREFIX) else null
}
