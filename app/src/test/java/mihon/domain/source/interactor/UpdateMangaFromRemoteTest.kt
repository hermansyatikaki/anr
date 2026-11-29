package mihon.domain.source.interactor

import eu.kanade.domain.chapter.interactor.SyncChaptersWithSource
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class UpdateMangaFromRemoteTest {

    // A manga whose user has set a custom cover URL: `thumbnailUrl` returns it, `ogThumbnailUrl` is the source's
    private val manga: Manga = spyk(
        Manga.create().copy(id = 1L, source = 2L, url = "/manga/1", ogTitle = "Title", ogThumbnailUrl = SOURCE_URL),
    ).also { every { it.thumbnailUrl } returns CUSTOM_URL }

    private val mangaUpdate = slot<MangaUpdate>()
    private val mangaRepository = mockk<MangaRepository> {
        coEvery { update(capture(mangaUpdate)) } returns true
        coEvery { getMangaById(any()) } returns manga
    }
    private val chapterRepository = mockk<ChapterRepository> {
        coEvery { getChapterByMangaId(any(), any()) } returns emptyList()
    }
    private val syncChaptersWithSource = mockk<SyncChaptersWithSource> {
        coEvery { await(any(), any(), any(), any(), any()) } returns emptyList()
    }
    private val coverCache = mockk<CoverCache>(relaxed = true)

    private val updateMangaFromRemote = UpdateMangaFromRemote(
        sourceManager = mockk(),
        chapterRepository = chapterRepository,
        mangaRepository = mangaRepository,
        syncChaptersWithSource = syncChaptersWithSource,
        coverCache = coverCache,
        libraryPreferences = mockk(relaxed = true),
        downloadManager = mockk<DownloadManager>(relaxed = true),
    )

    @Test
    fun `toSManga passes the source cover URL, not the custom one`() {
        manga.toSManga().thumbnail_url shouldBe SOURCE_URL
    }

    @Test
    fun `update without details keeps the source cover URL and the cover cache`() = runBlocking<Unit> {
        // Like a source that skips the details request: it hands back the SManga it was given
        val source = mockk<Source> {
            coEvery { getMangaUpdate(any(), any(), false, true) } answers { SMangaUpdate(firstArg(), secondArg()) }
        }

        updateMangaFromRemote(source, manga, fetchDetails = false, fetchChapters = true).isSuccess shouldBe true

        mangaUpdate.captured.thumbnailUrl shouldBe SOURCE_URL
        mangaUpdate.captured.coverLastModified shouldBe null
        verify(exactly = 0) { coverCache.deleteFromCache(any(), any()) }
    }

    @Test
    fun `update with details stores the new source cover URL`() = runBlocking<Unit> {
        val source = mockk<Source> {
            coEvery { getMangaUpdate(any(), any(), true, true) } answers {
                val details = SManga.create().apply {
                    url = manga.url
                    title = "Title"
                    thumbnail_url = NEW_SOURCE_URL
                }
                SMangaUpdate(details, secondArg())
            }
        }

        updateMangaFromRemote(source, manga, fetchDetails = true, fetchChapters = true).isSuccess shouldBe true

        mangaUpdate.captured.thumbnailUrl shouldBe NEW_SOURCE_URL
    }

    // KMK -->
    @Test
    fun `fetch timeout fails the update without saving anything`() = runBlocking<Unit> {
        val source = mockk<Source> {
            coEvery { getMangaUpdate(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
        }

        val result = updateMangaFromRemote(
            source,
            manga,
            fetchDetails = true,
            fetchChapters = true,
            fetchTimeout = 50.milliseconds,
        )

        result.exceptionOrNull().shouldBeInstanceOf<TimeoutCancellationException>()
        coVerify(exactly = 0) { mangaRepository.update(any()) }
        coVerify(exactly = 0) { syncChaptersWithSource.await(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `fetch timeout doesn't apply to the database writes`() = runBlocking<Unit> {
        val source = mockk<Source> {
            coEvery { getMangaUpdate(any(), any(), false, true) } answers { SMangaUpdate(firstArg(), secondArg()) }
        }

        updateMangaFromRemote(
            source,
            manga,
            fetchDetails = false,
            fetchChapters = true,
            fetchTimeout = 10.seconds,
        ).isSuccess shouldBe true

        coVerify(exactly = 1) { syncChaptersWithSource.await(any(), any(), any(), any(), any()) }
    }
    // KMK <--

    @Test
    fun `metadata only refresh does not resync unchanged chapters`() = runBlocking<Unit> {
        coEvery { chapterRepository.getChapterByMangaId(any(), any()) } returns listOf(
            Chapter.create().copy(id = 1L, mangaId = manga.id, url = "/chapter/1", name = "Chapter 1"),
        )
        val source = mockk<Source> {
            coEvery { getMangaUpdate(any(), any(), true, false) } answers { SMangaUpdate(firstArg(), secondArg()) }
        }
        updateMangaFromRemote(source, manga, fetchDetails = true).isSuccess shouldBe true
        coVerify(exactly = 0) { syncChaptersWithSource.await(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `same manga updates wait for the earlier fetch to finish`() = runBlocking<Unit> {
        withTimeout(10.seconds) {
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            val source = mockk<Source> {
                coEvery { getMangaUpdate(any(), any(), false, true) } coAnswers {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                    SMangaUpdate(firstArg(), secondArg())
                }
            }
            val first = async { updateMangaFromRemote(source, manga, fetchChapters = true) }
            firstStarted.await()
            val second = async(start = CoroutineStart.UNDISPATCHED) {
                updateMangaFromRemote(source, manga, fetchChapters = true)
            }
            try {
                coVerify(exactly = 1) { source.getMangaUpdate(any(), any(), false, true) }
            } finally {
                releaseFirst.complete(Unit)
            }
            first.await().isSuccess shouldBe true
            second.await().isSuccess shouldBe true
            coVerify(exactly = 2) { source.getMangaUpdate(any(), any(), false, true) }
        }
    }

    private companion object {
        const val SOURCE_URL = "https://source.example/cover.jpg"
        const val NEW_SOURCE_URL = "https://source.example/cover-v2.jpg"
        const val CUSTOM_URL = "https://custom.example/my-cover.jpg"
    }
}
