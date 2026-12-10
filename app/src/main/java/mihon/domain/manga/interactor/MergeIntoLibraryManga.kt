package mihon.domain.manga.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.interactor.SetLinkedManga
import tachiyomi.domain.manga.model.Manga

/** Links [Manga] from another source to the library entry of the same series, filling in its missing chapters. */
@Inject
class MergeIntoLibraryManga(
    private val setLinkedManga: SetLinkedManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val getChaptersByMangaId: GetChaptersByMangaId,
) {

    suspend operator fun invoke(libraryManga: Manga, manga: Manga) {
        setLinkedManga.link(mangaId = libraryManga.id, linkedMangaId = manga.id)
        // An entry only seen in a search result hasn't had its chapters fetched
        if (getChaptersByMangaId.await(manga.id).isEmpty()) {
            updateMangaFromRemote(manga = manga, updateChapters = true)
        }
    }
}
