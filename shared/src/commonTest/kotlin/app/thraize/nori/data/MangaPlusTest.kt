package app.thraize.nori.data

import app.thraize.nori.core.network.RateLimiter
import app.thraize.nori.data.remote.ApiException
import app.thraize.nori.data.remote.mangaplus.MangaPlusApi
import app.thraize.nori.data.remote.mangaplus.MpChapter
import app.thraize.nori.data.remote.mangaplus.MpChapterGroup
import app.thraize.nori.data.remote.mangaplus.MpLanguages
import app.thraize.nori.data.remote.mangaplus.MpRankedTitles
import app.thraize.nori.data.remote.mangaplus.MpRanking
import app.thraize.nori.data.remote.mangaplus.MpResponse
import app.thraize.nori.data.remote.mangaplus.MpSuccess
import app.thraize.nori.data.remote.mangaplus.MpTag
import app.thraize.nori.data.remote.mangaplus.MpTitle
import app.thraize.nori.data.remote.mangaplus.MpTitleDetail
import app.thraize.nori.data.remote.mangaplus.MpTitleLabels
import app.thraize.nori.data.remote.mangaplus.MP_SPANISH
import app.thraize.nori.data.remote.mangaplus.mangaPlusLanguage
import app.thraize.nori.domain.CoverSize
import app.thraize.nori.domain.MangaStatus
import app.thraize.nori.domain.coverUrl
import app.thraize.nori.domain.isMangaPlus
import app.thraize.nori.core.storage.AppScope
import app.thraize.nori.core.storage.JsonStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal fun settingsForTest(): Settings = Settings(
    JsonStore(FakeFileSystem(), "/settings.json".toPath(), SettingsData.serializer(), SettingsData()),
    AppScope(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)),
)

@OptIn(ExperimentalSerializationApi::class)
class MangaPlusTest {
    private fun bytes(success: MpSuccess) =
        ProtoBuf.encodeToByteArray(MpResponse.serializer(), MpResponse(success = success))

    private fun api(engine: MockEngine) = MangaPlusApi(HttpClient(engine) { expectSuccess = false }, RateLimiter(0))

    @Test
    fun rankingKeepsOnlyTheRequestedLanguageAndDropsDuplicates() = runTest {
        val ranking = MpRanking(
            ranked = listOf(
                MpRankedTitles(
                    titles = listOf(
                        MpTitle(100020, "One Piece", "Eiichiro Oda", "https://x/100020.jpg"), // English (absent on the wire)
                        MpTitle(100079, "Wan Pisu", language = 6), // Thai
                        MpTitle(100020, "One Piece", "Eiichiro Oda", "https://x/100020.jpg"), // duplicate
                        MpTitle(0, "broken"),
                    ),
                ),
            ),
        )
        val engine = MockEngine { respond(bytes(MpSuccess(ranking = ranking)), HttpStatusCode.OK) }

        val titles = api(engine).ranking(MpLanguages.first())

        assertEquals(listOf(100020), titles.map { it.titleId })
    }

    @Test
    fun titleMapsToAMangaWithAPrefixedIdAndAbsoluteCover() {
        val manga = MpTitle(100020, "One Piece", "Eiichiro Oda / Someone Else", "https://x/cover.jpg").toDomain()

        assertEquals("mp-100020", manga.id)
        assertTrue(manga.isMangaPlus)
        assertEquals(listOf("Eiichiro Oda", "Someone Else"), manga.authors)
        assertEquals("https://x/cover.jpg", manga.coverUrl(CoverSize.Thumb256))
        assertEquals("https://x/cover.jpg", manga.coverUrl(CoverSize.Original))
    }

    @Test
    fun detailMapsStatusGenresAndHidesExpiredAndScheduledChapters() = runTest {
        val detail = MpTitleDetail(
            title = MpTitle(100020, "One Piece", "Eiichiro Oda"),
            overview = "A pirate story.",
            viewingPeriod = "Updates weekly.",
            genres = listOf(MpTag("Adventure", "adventure")),
            labels = MpTitleLabels(releaseSchedule = 8),
            chapterGroups = listOf(
                MpChapterGroup(
                    first = listOf(
                        MpChapter(1, "#001", "Romance Dawn", 1_547_996_400),
                        MpChapter(2, "#002", null, 1_547_996_400), // expired: no subtitle
                    ),
                    last = listOf(
                        MpChapter(3, "ex", "Bonus", 1_547_996_400),
                        MpChapter(4, "#1200", "Lily's Letter", Int.MAX_VALUE), // not out yet
                    ),
                ),
            ),
        )
        val engine = MockEngine { respond(bytes(MpSuccess(titleDetail = detail)), HttpStatusCode.OK) }
        val source = MangaPlusSource(api(engine), settingsForTest())

        val manga = source.manga("mp-100020")
        val chapters = source.chapters("mp-100020")

        assertEquals(MangaStatus.Completed, manga.status)
        assertEquals("A pirate story.\n\nUpdates weekly.", manga.description)
        assertEquals("Adventure", manga.tags.single().name)
        assertTrue(manga.tags.single().id.startsWith("mp-"), "genre ids must never reach MangaDex as tag ids")
        assertEquals(setOf("mp-1", "mp-3"), chapters.map { it.id }.toSet())
        val first = chapters.first { it.id == "mp-1" }
        assertEquals("1", first.number)
        assertEquals("Romance Dawn", first.title)
        assertEquals("MANGA Plus", first.group)
        assertEquals("en", first.language)
        assertNull(chapters.first { it.id == "mp-3" }.number)
        assertEquals("ex · Bonus", chapters.first { it.id == "mp-3" }.title)
    }

    @Test
    fun chapterPrefixIsDroppedFromSubtitlesButNeverEmptiesThem() {
        assertEquals("FOR MYSELF", withoutChapterPrefix("Chapter 3: FOR MYSELF"))
        assertEquals("Lily's Letter", withoutChapterPrefix("Chapter 1200: Lily's Letter"))
        assertEquals("Island", withoutChapterPrefix("Capítulo 12 - Island"))
        assertEquals("Chapter 3", withoutChapterPrefix("Chapter 3"))
        assertEquals("A Very Normal Title", withoutChapterPrefix("A Very Normal Title"))
    }

    @Test
    fun anErrorPopupBecomesAReadableException() = runTest {
        val error = ProtoBuf.encodeToByteArray(
            MpResponse.serializer(),
            MpResponse(error = app.thraize.nori.data.remote.mangaplus.MpError(englishPopup = app.thraize.nori.data.remote.mangaplus.MpPopup("Not Found", "Chapter expired"))),
        )
        val engine = MockEngine { respond(error, HttpStatusCode.OK) }

        val e = assertFailsWith<ApiException.Source> { api(engine).viewer(5, MpLanguages.first(), app.thraize.nori.data.remote.mangaplus.MpQuality.High) }

        assertEquals("Chapter expired", e.message)
    }

    @Test
    fun garbageIsReportedNotCrashed() = runTest {
        val engine = MockEngine { respond(byteArrayOf(0x0a, 0x7f, 0x01), HttpStatusCode.OK) }

        assertFailsWith<ApiException.Source> { api(engine).allTitles(MpLanguages.first()) }
    }

    @Test
    fun readingLanguageMapsToTheMatchingEditionOrEnglish() {
        assertEquals("en", mangaPlusLanguage(emptyList()).code)
        assertEquals("en", mangaPlusLanguage(listOf("ja", "en")).code)
        assertEquals(MP_SPANISH, mangaPlusLanguage(listOf("es-la")).proto)
        assertEquals("pt-br", mangaPlusLanguage(listOf("PT-BR")).code)
        assertFalse(mangaPlusLanguage(listOf("xx")).code == "xx")
    }
}
