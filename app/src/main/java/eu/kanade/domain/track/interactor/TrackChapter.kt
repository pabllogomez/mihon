package eu.kanade.domain.track.interactor

import android.content.Context
import dev.zacsweers.metro.Inject
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.domain.track.service.DelayedTrackingUpdateWorker
import eu.kanade.domain.track.store.DelayedTrackingStore
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.interactor.GetLinkedManga
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.UpsertTrack

@Inject
class TrackChapter(
    private val getTracks: GetTracks,
    private val trackerManager: TrackerManager,
    private val upsertTrack: UpsertTrack,
    private val delayedTrackingStore: DelayedTrackingStore,
    private val getLinkedManga: GetLinkedManga,
    private val getChaptersByMangaId: GetChaptersByMangaId,
) {

    /** Moves the trackers forward to the highest chapter read, for chapters marked read rather than read. */
    suspend fun awaitReadProgress(context: Context, mangaId: Long) {
        await(context, mangaId, readProgress(mangaId))
    }

    /** The highest chapter read of the entry, its linked entries included, or 0 when none is. */
    suspend fun readProgress(mangaId: Long): Double {
        return (listOf(mangaId) + getLinkedManga.await(mangaId).map { it.id })
            .flatMap { getChaptersByMangaId.await(it) }
            .filter { it.read && it.isRecognizedNumber }
            .maxOfOrNull { it.chapterNumber }
            ?: 0.0
    }

    /**
     * Sets the progress of the entry's trackers to [chapterNumber], only forward unless [allowDecrease]. A chapter of a
     * linked entry counts for the library entries it fills in, which hold the tracks.
     */
    suspend fun await(
        context: Context,
        mangaId: Long,
        chapterNumber: Double,
        setupJobOnFailure: Boolean = true,
        allowDecrease: Boolean = false,
    ) {
        coroutineScope {
            val tracks = getTracks.await(mangaId).ifEmpty {
                getLinkedManga.awaitAllLinks()
                    .filter { (_, linkedMangaId) -> linkedMangaId == mangaId }
                    .flatMap { (ownerId, _) -> getTracks.await(ownerId) }
            }
            if (tracks.isEmpty()) return@coroutineScope

            tracks.mapNotNull { track ->
                val service = trackerManager.get(track.trackerId)
                val changes = if (allowDecrease) {
                    chapterNumber != track.lastChapterRead
                } else {
                    chapterNumber > track.lastChapterRead
                }
                if (service == null || !service.isLoggedIn || !changes) {
                    return@mapNotNull null
                }

                async {
                    runCatching {
                        try {
                            val updatedTrack = service.refresh(track.toDbTrack())
                                .toDomainTrack(idRequired = true)!!
                                .copy(lastChapterRead = chapterNumber)
                                .toDbTrack()
                            // Trackers apply changes such as the status to this track; some return a search result
                            val _ = service.update(updatedTrack, true)
                            upsertTrack.await(updatedTrack.toDomainTrack(idRequired = true)!!)
                            delayedTrackingStore.remove(track.id)
                        } catch (e: Exception) {
                            delayedTrackingStore.add(track.id, chapterNumber)
                            if (setupJobOnFailure) {
                                DelayedTrackingUpdateWorker.setupTask(context)
                            }
                            throw e
                        }
                    }
                }
            }
                .awaitAll()
                .mapNotNull { it.exceptionOrNull() }
                .forEach { logcat(LogPriority.WARN, it) }
        }
    }
}
