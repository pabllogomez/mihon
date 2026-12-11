package mihon.domain.manga.interactor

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

    data class Match(
        val manga: Manga,
        val source: Source,
        val missingNumbers: List<Double>,
    )

    /** Which enabled languages to search the sources of. */
    sealed interface Languages {
        fun includes(language: String): Boolean

        data object All : Languages {
            override fun includes(language: String) = true
        }

        data class Only(val language: String) : Languages {
            override fun includes(language: String) = language == this.language
        }

        data class AllBut(val language: String) : Languages {
            override fun includes(language: String) = language != this.language
        }
    }

    sealed interface Event {
        data class Started(val sourceCount: Int) : Event
        data class SourceDone(val match: Match?) : Event
    }

    /**
     * Searches each enabled source except [excludedSourceIds] with [titles], the names of the series, and compares
     * the chapters of the closest result with [knownNumbers], the chapter numbers the entry already has.
     */
    fun search(
        titles: List<String>,
        knownNumbers: Set<Double>,
        excludedSourceIds: Set<Long>,
        languages: Languages,
    ): Flow<Event> {
        return channelFlow {
            val sources = getEnabledSources()
                .filter { it.id !in excludedSourceIds && languages.includes(it.lang) }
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
        var best: SManga? = null
        var bestScore = 0.0
        for (title in titles) {
            val results = source.getSearchManga(1, title, source.getFilterList()).mangas
            results.forEach { result ->
                val score = SeriesTitleMatch.score(result.title, titles)
                if (score > bestScore) {
                    best = result
                    bestScore = score
                }
            }
            if (bestScore >= SeriesTitleMatch.EXACT_SIMILARITY) break
        }
        return best.takeIf { bestScore >= SeriesTitleMatch.MIN_SIMILARITY }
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
    }
}
