package tachiyomi.domain.manga.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository

/** The same series in other sources, linked to an entry to fill in the chapters it lacks. */
@Inject
class GetLinkedManga(
    private val mangaRepository: MangaRepository,
) {

    fun subscribeIds(mangaId: Long): Flow<List<Long>> {
        return mangaRepository.getLinkedMangaIdsAsFlow(mangaId)
    }

    /** Every link, as the entry's id to the linked entry's id. */
    fun subscribeAllLinks(): Flow<List<Pair<Long, Long>>> {
        return mangaRepository.getMangaLinksAsFlow()
    }

    suspend fun awaitAllLinks(): List<Pair<Long, Long>> {
        return mangaRepository.getMangaLinks()
    }

    suspend fun await(mangaId: Long): List<Manga> {
        return mangaRepository.getLinkedMangaIds(mangaId).map { mangaRepository.getMangaById(it) }
    }
}
