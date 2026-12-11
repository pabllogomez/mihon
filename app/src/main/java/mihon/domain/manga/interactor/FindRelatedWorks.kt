package mihon.domain.manga.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.RelatedWork
import eu.kanade.tachiyomi.data.track.model.RelatedWorks
import mihon.data.mangadex.MangaDex
import tachiyomi.domain.manga.interactor.GetLinkedManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.interactor.GetTracks

/** Finds the works related to an entry on AniList: those recommended alongside it and its authors' other works. */
@Inject
class FindRelatedWorks(
    private val trackerManager: TrackerManager,
    private val getTracks: GetTracks,
    private val getLinkedManga: GetLinkedManga,
    private val mangaDex: MangaDex,
) {

    sealed interface Result {
        data class Found(val related: RelatedWorks) : Result

        /** The series couldn't be told apart for sure, so it's one of [candidates] or none. */
        data class Unsure(val candidates: List<RelatedWork>) : Result
    }

    suspend fun await(manga: Manga): Result {
        val aniList = trackerManager.aniList
        // An entry tracked on AniList is already tied to its series there
        val trackedId = getTracks.await(manga.id).firstOrNull { it.trackerId == aniList.id }?.remoteId
        if (trackedId != null) return Result.Found(aniList.relatedWorks(trackedId))

        // Linked entries are often listed under the series' name in other languages
        val titles = (listOf(manga) + getLinkedManga.await(manga.id)).map { it.title }.distinct()
        val candidates = titles.take(MAX_SEARCHED_TITLES)
            .flatMap { aniList.searchSeries(it) }
            .distinctBy { it.id }
            .sortedByDescending { similarity(it, titles) }
        val seriesId = candidates.firstOrNull()
            ?.takeIf { similarity(it, titles) >= SeriesTitleMatch.MIN_SIMILARITY }
            ?.id
            // AniList keeps few translated names, while MangaDex knows most and links to AniList
            ?: runCatching { mangaDex.findSeries(titles)?.aniListId }.getOrNull()
            ?: return Result.Unsure(candidates)
        return Result.Found(aniList.relatedWorks(seriesId))
    }

    suspend fun await(series: RelatedWork): RelatedWorks {
        return trackerManager.aniList.relatedWorks(series.id)
    }

    private fun similarity(series: RelatedWork, titles: List<String>): Double {
        return series.titles.maxOfOrNull { SeriesTitleMatch.score(it, titles) } ?: 0.0
    }

    private companion object {
        const val MAX_SEARCHED_TITLES = 3
    }
}
