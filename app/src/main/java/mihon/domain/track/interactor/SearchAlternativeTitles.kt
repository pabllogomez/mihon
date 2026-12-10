package mihon.domain.track.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.TitleSearchResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import kotlin.time.Duration.Companion.seconds

/**
 * Finds the series a search query may refer to, with their names in other languages, so sources that list a manga
 * under another name can still be searched.
 */
@Inject
class SearchAlternativeTitles(
    private val trackerManager: TrackerManager,
) {

    suspend operator fun invoke(query: String): List<TitleSearchResult> {
        val resultsPerTracker = supervisorScope {
            trackerManager.trackers
                .map { tracker ->
                    async {
                        try {
                            withTimeoutOrNull(TIMEOUT) { tracker.searchTitles(query) }.orEmpty()
                        } catch (e: Exception) {
                            logcat(LogPriority.WARN, e) { "${tracker.name}: alternative title search failed" }
                            emptyList()
                        }
                    }
                }
                .awaitAll()
        }
        return mergeSameSeries(resultsPerTracker.flatten()).take(MAX_RESULTS)
    }

    companion object {
        private val TIMEOUT = 10.seconds
        private const val MAX_RESULTS = 10

        // Every extra title is one more request to each source, which gets slow and trips rate limits
        private const val MAX_SEARCH_TITLES = 6

        private val notLetterOrDigit = Regex("[^\\p{L}\\p{N}]")

        fun normalize(title: String): String = title.lowercase().replace(notLetterOrDigit, "")

        /** Results from different trackers sharing a name are taken to be the same series and combined. */
        fun mergeSameSeries(results: List<TitleSearchResult>): List<TitleSearchResult> {
            val merged = mutableListOf<TitleSearchResult>()
            results.forEach { result ->
                val names = result.titles.map(::normalize).toSet()
                val index = merged.indexOfFirst { existing -> existing.titles.any { normalize(it) in names } }
                if (index == -1) {
                    merged += result
                } else {
                    val existing = merged[index]
                    merged[index] = existing.copy(
                        coverUrl = existing.coverUrl ?: result.coverUrl,
                        year = existing.year ?: result.year,
                        titles = (existing.titles + result.titles).distinctBy(::normalize),
                    )
                }
            }
            return merged
        }

        /** The query first, then the series' other names, without names that only differ in case or punctuation. */
        fun titlesToSearch(query: String, series: TitleSearchResult): List<String> {
            return (listOf(query) + series.titles)
                .filter { normalize(it).isNotEmpty() }
                .distinctBy(::normalize)
                .take(MAX_SEARCH_TITLES + 1)
        }
    }
}
