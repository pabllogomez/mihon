package mihon.data.readingstats

import app.cash.sqldelight.async.coroutines.awaitAsList
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import mihon.domain.readingstats.FinishedManga
import mihon.domain.readingstats.ReadingSession
import mihon.domain.readingstats.ReadingSessionRepository
import tachiyomi.data.Database
import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ReadingSessionRepositoryImpl(
    private val database: Database,
) : ReadingSessionRepository {

    override suspend fun insert(chapterId: Long, startedAt: Instant, duration: Duration, pages: Int) {
        database.reading_sessionQueries.insert(
            startedAt = startedAt.toEpochMilliseconds(),
            duration = duration.inWholeMilliseconds,
            pages = pages.toLong(),
            chapterId = chapterId,
        )
    }

    override suspend fun getAll(): List<ReadingSession> {
        return database.reading_sessionQueries
            .getAll { mangaId, title, sourceId, favoriteAt, coverUrl, coverLastModified, startedAt, duration, pages ->
                ReadingSession(
                    mangaId = mangaId,
                    title = title,
                    cover = MangaCover(
                        mangaId = mangaId,
                        sourceId = sourceId,
                        isMangaFavorite = favoriteAt != null,
                        url = coverUrl,
                        lastModified = coverLastModified,
                    ),
                    startedAt = Instant.fromEpochMilliseconds(startedAt),
                    duration = duration.milliseconds,
                    pages = pages.toInt(),
                )
            }
            .awaitAsList()
    }

    override suspend fun getFinishedManga(): List<FinishedManga> {
        return database.reading_sessionQueries
            .getFinishedManga { mangaId, title, finishedAt ->
                FinishedManga(mangaId, title, Instant.fromEpochMilliseconds(finishedAt ?: 0))
            }
            .awaitAsList()
    }
}
