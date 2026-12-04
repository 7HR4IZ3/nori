@file:OptIn(ExperimentalSerializationApi::class)

package app.thraize.nori.data.remote.mangaplus

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/*
 * MANGA Plus (SHUEISHA) answers in protobuf. The field numbers below come from the public web
 * client's wire format (the same one community readers use); only the fields Nori needs are
 * declared, everything else is skipped by the decoder. The API is undocumented, so any of this
 * can change without notice: keep the surface small.
 */

@Serializable
class MpResponse(
    @ProtoNumber(1) val success: MpSuccess? = null,
    @ProtoNumber(2) val error: MpError? = null,
)

@Serializable
class MpError(
    @ProtoNumber(2) val englishPopup: MpPopup? = null,
    @ProtoNumber(3) val spanishPopup: MpPopup? = null,
)

@Serializable
class MpPopup(
    @ProtoNumber(1) val subject: String = "",
    @ProtoNumber(2) val body: String = "",
)

@Serializable
class MpSuccess(
    @ProtoNumber(8) val titleDetail: MpTitleDetail? = null,
    @ProtoNumber(10) val viewer: MpViewer? = null,
    @ProtoNumber(25) val allTitles: MpAllTitles? = null,
    @ProtoNumber(35) val allTitlesV3: MpAllTitlesV3? = null,
    @ProtoNumber(37) val ranking: MpRanking? = null,
    @ProtoNumber(38) val webHome: MpWebHome? = null,
)

@Serializable
class MpAllTitlesV3(
    @ProtoNumber(3) val titles: List<MpAllTitlesV3Entry> = emptyList(),
)

@Serializable
class MpAllTitlesV3Entry(
    @ProtoNumber(2) val title: MpTitle,
    @ProtoNumber(3) val genres: List<MpTag> = emptyList(),
)

@Serializable
class MpRanking(
    @ProtoNumber(3) val ranked: List<MpRankedTitles> = emptyList(),
)

@Serializable
class MpRankedTitles(
    @ProtoNumber(2) val titles: List<MpTitle> = emptyList(),
)

@Serializable
class MpAllTitles(
    @ProtoNumber(1) val groups: List<MpTitleGroup> = emptyList(),
)

@Serializable
class MpTitleGroup(
    @ProtoNumber(2) val titles: List<MpTitle> = emptyList(),
)

@Serializable
class MpWebHome(
    @ProtoNumber(2) val groups: List<MpUpdatedGroup> = emptyList(),
    @ProtoNumber(7) val featured: MpFeatured? = null,
)

@Serializable
class MpFeatured(
    @ProtoNumber(2) val title: MpUpdatedTitle,
)

@Serializable
class MpUpdatedGroup(
    @ProtoNumber(2) val titles: List<MpUpdatedTitle> = emptyList(),
)

@Serializable
class MpUpdatedTitle(
    @ProtoNumber(3) val latestChapters: List<MpLatestChapter> = emptyList(),
    @ProtoNumber(6) val updatedAt: Int = 0,
)

@Serializable
class MpLatestChapter(
    @ProtoNumber(1) val title: MpTitle,
)

@Serializable
class MpTitle(
    @ProtoNumber(1) val titleId: Int,
    @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val author: String? = null,
    @ProtoNumber(4) val portraitImageUrl: String = "",
    /** Absent on the wire means English (0). */
    @ProtoNumber(7) val language: Int = MP_ENGLISH,
)

@Serializable
class MpTitleDetail(
    @ProtoNumber(1) val title: MpTitle,
    @ProtoNumber(3) val overview: String = "",
    @ProtoNumber(7) val viewingPeriod: String = "",
    @ProtoNumber(8) val nonAppearanceInfo: String = "",
    @ProtoNumber(28) val chapterGroups: List<MpChapterGroup> = emptyList(),
    @ProtoNumber(31) val genres: List<MpTag> = emptyList(),
    @ProtoNumber(32) val labels: MpTitleLabels? = null,
)

@Serializable
class MpTitleLabels(
    @ProtoNumber(1) val releaseSchedule: Int = 0,
)

@Serializable
class MpTag(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val slug: String = "",
)

/**
 * A title shows its first few and its latest chapters for free; the ones in between (field 3) are
 * behind the MANGA Plus subscription and are deliberately not read.
 */
@Serializable
class MpChapterGroup(
    @ProtoNumber(2) val first: List<MpChapter> = emptyList(),
    @ProtoNumber(4) val last: List<MpChapter> = emptyList(),
)

@Serializable
class MpChapter(
    @ProtoNumber(2) val chapterId: Int,
    /** "#123", "ex", "Oneshot"... */
    @ProtoNumber(3) val name: String = "",
    @ProtoNumber(4) val subTitle: String? = null,
    @ProtoNumber(6) val startTimeStamp: Int = 0,
) {
    /** Free window passed: the chapter is listed but has no readable pages any more. */
    val isExpired: Boolean get() = subTitle == null
}

@Serializable
class MpViewer(
    @ProtoNumber(1) val pages: List<MpViewerPage> = emptyList(),
    @ProtoNumber(9) val titleId: Int? = null,
    @ProtoNumber(19) val viewToken: String? = null,
)

/** Pages that aren't art (ads, "next chapter" banners) have no [page]. */
@Serializable
class MpViewerPage(
    @ProtoNumber(1) val page: MpPage? = null,
)

@Serializable
class MpPage(
    @ProtoNumber(1) val imageUrl: String,
    /** Hex XOR key; the image bytes are scrambled with it, repeating. */
    @ProtoNumber(5) val encryptionKey: String? = null,
)

const val MP_ENGLISH = 0
const val MP_SPANISH = 1
const val MP_FRENCH = 2
const val MP_INDONESIAN = 3
const val MP_PORTUGUESE_BR = 4
const val MP_RUSSIAN = 5
const val MP_THAI = 6
const val MP_GERMAN = 7
const val MP_VIETNAMESE = 9
