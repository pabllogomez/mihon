package eu.kanade.domain.track.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.manga.interactor.GetLinkedManga
import tachiyomi.domain.track.interactor.UpsertTrack
import tachiyomi.domain.track.model.Track
import kotlin.math.max

@Inject
class SyncChapterProgressWithTrack(
    private val updateChapter: UpdateChapter,
    private val upsertTrack: UpsertTrack,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    private val getLinkedManga: GetLinkedManga,
) {

    suspend fun await(
        mangaId: Long,
        remoteTrack: Track,
        tracker: Tracker,
    ) {
        if (tracker !is EnhancedTracker) {
            markReadUpTo(mangaId, remoteTrack.lastChapterRead)
            return
        }

        val sortedChapters = getChaptersByMangaId.await(mangaId)
            .sortedBy { it.chapterNumber }
            .filter { it.isRecognizedNumber }

        val chapterUpdates = sortedChapters
            .filter { chapter -> chapter.chapterNumber <= remoteTrack.lastChapterRead && !chapter.read }
            .map { ChapterUpdate(it.id) { read = true } }

        // only take into account continuous reading
        val localLastRead = sortedChapters.takeWhile { it.read }.lastOrNull()?.chapterNumber ?: 0F
        val lastRead = max(remoteTrack.lastChapterRead, localLastRead.toDouble())
        val updatedTrack = remoteTrack.copy(lastChapterRead = lastRead).toDbTrack()

        try {
            // Trackers apply changes such as the status to this track; some return a search result
            val _ = tracker.update(updatedTrack)
            updateChapter.awaitAll(chapterUpdates)
            upsertTrack.await(updatedTrack.toDomainTrack(idRequired = false)!!)
        } catch (e: Throwable) {
            logcat(LogPriority.WARN, e)
        }
    }

    /**
     * Marks the chapters up to the one a tracker says was read last as read, those of linked entries too since they
     * fill in the same series. The tracker keeps its own progress, which also counts reading done elsewhere.
     */
    private suspend fun markReadUpTo(mangaId: Long, lastChapterRead: Double) {
        if (lastChapterRead <= 0) return
        val mangaIds = listOf(mangaId) + getLinkedManga.await(mangaId).map { it.id }
        val chapterUpdates = mangaIds
            .flatMap { getChaptersByMangaId.await(it) }
            .filter { chapter ->
                chapter.isRecognizedNumber && chapter.chapterNumber <= lastChapterRead && !chapter.read
            }
            .map { ChapterUpdate(it.id) { read = true } }
        updateChapter.awaitAll(chapterUpdates)
    }
}
