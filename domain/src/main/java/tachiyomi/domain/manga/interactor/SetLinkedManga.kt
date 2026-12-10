package tachiyomi.domain.manga.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.manga.repository.MangaRepository

@Inject
class SetLinkedManga(
    private val mangaRepository: MangaRepository,
) {

    suspend fun link(mangaId: Long, linkedMangaId: Long) {
        mangaRepository.linkManga(mangaId = mangaId, linkedMangaId = linkedMangaId)
    }

    suspend fun unlink(mangaId: Long, linkedMangaId: Long) {
        mangaRepository.unlinkManga(mangaId = mangaId, linkedMangaId = linkedMangaId)
    }
}
