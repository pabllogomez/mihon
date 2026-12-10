package mihon.domain.manga.interactor

import com.aallam.similarity.NormalizedLevenshtein
import mihon.domain.track.interactor.SearchAlternativeTitles

/** Tells which of a source's search results is the series known by some names. */
object SeriesTitleMatch {

    private val similarity = NormalizedLevenshtein()

    /** How closely [resultTitle] matches the closest of [titles], from 0 to 1. */
    fun score(resultTitle: String, titles: List<String>): Double {
        val normalizedResult = SearchAlternativeTitles.normalize(resultTitle)
        return titles.maxOfOrNull { title ->
            val normalizedTitle = SearchAlternativeTitles.normalize(title)
            val score = similarity.similarity(normalizedTitle, normalizedResult)
            // Sources often add other names or a subtitle to the title
            val containsTitle = normalizedTitle.length >= MIN_CONTAINED_TITLE_LENGTH &&
                normalizedTitle in normalizedResult
            if (containsTitle) maxOf(score, CONTAINED_TITLE_SIMILARITY) else score
        } ?: 0.0
    }

    /** The result that is most likely the series, or null when none is close enough. */
    fun <T> closest(results: List<T>, titles: List<String>, title: (T) -> String): T? {
        return results
            .map { it to score(title(it), titles) }
            .filter { (_, score) -> score >= MIN_SIMILARITY }
            .maxByOrNull { (_, score) -> score }
            ?.first
    }

    // Titles are compared without case, spaces or punctuation, so a close match is very likely the same series
    const val MIN_SIMILARITY = 0.8
    const val EXACT_SIMILARITY = 0.95
    private const val CONTAINED_TITLE_SIMILARITY = 0.85
    private const val MIN_CONTAINED_TITLE_LENGTH = 5
}
