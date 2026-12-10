package mihon.domain.manga.interactor

import com.aallam.similarity.NormalizedLevenshtein
import dev.zacsweers.metro.Inject
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import logcat.LogPriority
import mihon.domain.manga.model.toDomainManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import mihon.domain.track.interactor.SearchAlternativeTitles
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal

/** Looks for a series in every enabled source and reports those that have chapters an entry lacks. */
@Inject
class FindMissingChapters(
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val getChaptersByMangaId: GetChaptersByMangaId,
) {

    private val similarity = NormalizedLevenshtein()

    data class Match(
        val manga: Manga,
        val source: Source,
        val missingNumbers: List<Double>,
    )

    sealed interface Event {
        data class Started(val sourceCount: Int) : Event
        data class SourceDone(val match: Match?) : Event
    }

    /**
     * Searches each enabled source except [excludedSourceIds] with [titles], the names of the series, and compares
     * the chapters of the closest result with [knownNumbers], the chapter numbers the entry already has.
     */
    fun search(titles: List<String>, knownNumbers: Set<Double>, excludedSourceIds: Set<Long>): Flow<Event> {
        return channelFlow {
            val sources = getEnabledSources().filter { it.id !in excludedSourceIds }
            send(Event.Started(sources.size))
            val permits = Semaphore(MAX_PARALLEL_SOURCES)
            sources.forEach { source ->
                launch(Dispatchers.IO) {
                    permits.withPermit { searchSource(source, titles, knownNumbers) }
                }
            }
        }
    }

    private suspend fun ProducerScope<Event>.searchSource(
        source: CatalogueSource,
        titles: List<String>,
        knownNumbers: Set<Double>,
    ) {
        val match = try {
            findMatch(source, titles, knownNumbers)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "${source.name}: missing chapter search failed" }
            null
        }
        send(Event.SourceDone(match))
    }

    private suspend fun findMatch(source: CatalogueSource, titles: List<String>, knownNumbers: Set<Double>): Match? {
        val sourceManga = findClosestManga(source, titles) ?: return null
        val manga = networkToLocalManga(sourceManga.toDomainManga(source.id))
        updateMangaFromRemote(source = source, manga = manga, updateChapters = true).getOrThrow()
        val missingNumbers = getChaptersByMangaId.await(manga.id)
            .filter { it.isRecognizedNumber && it.chapterNumber !in knownNumbers }
            .map { it.chapterNumber }
            .distinct()
            .sorted()
        if (missingNumbers.isEmpty()) return null
        return Match(manga = manga, source = source, missingNumbers = missingNumbers)
    }

    private suspend fun findClosestManga(source: CatalogueSource, titles: List<String>): SManga? {
        val normalizedTitles = titles.map(SearchAlternativeTitles::normalize)
        var best: SManga? = null
        var bestScore = 0.0
        for (title in titles) {
            val results = source.getSearchManga(1, title, source.getFilterList()).mangas
            results.forEach { result ->
                val resultTitle = SearchAlternativeTitles.normalize(result.title)
                val score = normalizedTitles.maxOf { matchScore(it, resultTitle) }
                if (score > bestScore) {
                    best = result
                    bestScore = score
                }
            }
            if (bestScore >= EXACT_MATCH_SIMILARITY) break
        }
        return best.takeIf { bestScore >= MIN_MATCH_SIMILARITY }
    }

    private fun matchScore(title: String, resultTitle: String): Double {
        val score = similarity.similarity(title, resultTitle)
        // Sources often add other names or a subtitle to the title
        val containsTitle = title.length >= MIN_CONTAINED_TITLE_LENGTH && title in resultTitle
        return if (containsTitle) maxOf(score, CONTAINED_TITLE_SIMILARITY) else score
    }

    private suspend fun getEnabledSources(): List<CatalogueSource> {
        val enabledLanguages = sourcePreferences.enabledLanguages.get()
        val disabledSources = sourcePreferences.disabledSources.get()
        return sourceManager.getAll()
            .filterIsInstance<CatalogueSource>()
            .filter { it.lang in enabledLanguages && "${it.id}" !in disabledSources && !it.isLocal() }
    }

    companion object {
        private const val MAX_PARALLEL_SOURCES = 5

        // Titles are compared without case, spaces or punctuation, so a close match is very likely the same series
        private const val MIN_MATCH_SIMILARITY = 0.8
        private const val EXACT_MATCH_SIMILARITY = 0.95
        private const val CONTAINED_TITLE_SIMILARITY = 0.85
        private const val MIN_CONTAINED_TITLE_LENGTH = 5
    }
}
