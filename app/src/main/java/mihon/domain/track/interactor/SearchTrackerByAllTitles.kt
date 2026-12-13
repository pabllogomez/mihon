package mihon.domain.track.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import logcat.LogPriority
import mihon.domain.manga.interactor.SeriesTitleMatch
import tachiyomi.core.common.util.system.logcat

/** Searches a tracker with every name of a series, as global search does with sources. */
@Inject
class SearchTrackerByAllTitles(
    private val searchAlternativeTitles: SearchAlternativeTitles,
) {

    /** The names of the series [title] refers to, [title] first, or just [title] when no series is close to it. */
    suspend fun titlesFor(title: String): List<String> {
        val series = searchAlternativeTitles(title)
            .map { it to SeriesTitleMatch.score(title, it.titles) }
            .filter { (_, score) -> score >= SeriesTitleMatch.MIN_SIMILARITY }
            .maxByOrNull { (_, score) -> score }
            ?.first
            ?: return listOf(title)
        return SearchAlternativeTitles.titlesToSearch(title, series)
    }

    /**
     * Emits the results for [query] first, then again with those for the series' other names added as each search
     * finishes, closest to any of the names first. A failed search of another name is skipped; one of [query] throws.
     */
    fun search(tracker: Tracker, query: String): Flow<List<TrackSearch>> = flow {
        val results = tracker.search(query).toMutableList()
        emit(results.distinctBy { it.remote_id })

        val otherTitles = titlesFor(query).drop(1)
        if (otherTitles.isEmpty()) return@flow
        val titles = listOf(query) + otherTitles
        otherTitles.forEach { title ->
            results += searchOrEmpty(tracker, title)
            emit(sortByCloseness(results.distinctBy { it.remote_id }, titles))
        }
    }

    /** The tracker's entry for the series named [title], or null when none is close enough to one of its names. */
    suspend fun findMatch(tracker: Tracker, title: String): TrackSearch? {
        var titles = listOf(title)
        var best = closestWithScore(tracker.search(title), titles)
        if (best != null && best.second >= SeriesTitleMatch.EXACT_SIMILARITY) return best.first

        // Only names that aren't a near exact match cost the extra requests for the series' other names
        titles = titlesFor(title)
        for (otherTitle in titles.drop(1)) {
            val candidate = closestWithScore(searchOrEmpty(tracker, otherTitle), titles)
            if (candidate != null && candidate.second > (best?.second ?: 0.0)) best = candidate
            if (best != null && best.second >= SeriesTitleMatch.EXACT_SIMILARITY) break
        }
        return best?.takeIf { (_, score) -> score >= SeriesTitleMatch.MIN_SIMILARITY }?.first
    }

    private suspend fun searchOrEmpty(tracker: Tracker, title: String): List<TrackSearch> {
        return try {
            tracker.search(title)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "${tracker.name}: search for $title failed" }
            emptyList()
        }
    }

    private fun closestWithScore(results: List<TrackSearch>, titles: List<String>): Pair<TrackSearch, Double>? {
        return results
            .map { it to SeriesTitleMatch.score(it.title, titles) }
            .maxByOrNull { (_, score) -> score }
    }

    private fun sortByCloseness(results: List<TrackSearch>, titles: List<String>): List<TrackSearch> {
        return results.sortedByDescending { SeriesTitleMatch.score(it.title, titles) }
    }
}
