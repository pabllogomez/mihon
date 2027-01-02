package mihon.domain.readingstats

import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Duration
import kotlin.time.Instant

interface ReadingSessionRepository {

    suspend fun insert(chapterId: Long, startedAt: Instant, duration: Duration, pages: Int)

    /** Every session, the earliest first. */
    suspend fun getAll(): List<ReadingSession>

    suspend fun getFinishedManga(): List<FinishedManga>
}

/** A stretch of reading one chapter of an entry. */
data class ReadingSession(
    val mangaId: Long,
    val title: String,
    val cover: MangaCover,
    val startedAt: Instant,
    val duration: Duration,
    val pages: Int,
)

/** An entry with every chapter read, finished when the last of them was. */
data class FinishedManga(
    val mangaId: Long,
    val title: String,
    val finishedAt: Instant,
)
