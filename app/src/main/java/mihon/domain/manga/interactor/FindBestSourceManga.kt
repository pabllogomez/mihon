package mihon.domain.manga.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal
import kotlin.time.Duration.Companion.seconds

/** Finds which enabled source has a series with the most chapters. */
@Inject
class FindBestSourceManga(
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
) {

    data class Match(
        val source: CatalogueSource,
        val manga: SManga,
        val chapterCount: Int,
    )

    /**
     * Searches the sources in [preferredLanguage] for the series known by [titles], and the other sources only when
     * none of those has it. [preferredLanguage] is a language code such as "pt"; regional sources like "pt-BR" count.
     */
    suspend fun await(titles: List<String>, preferredLanguage: String): Match? {
        val searchTitles = titles.take(MAX_TITLES)
        val (preferredSources, otherSources) = getEnabledSources()
            .partition { it.lang.substringBefore('-') == preferredLanguage }
        return bestMatch(preferredSources, searchTitles) ?: bestMatch(otherSources, searchTitles)
    }

    private suspend fun bestMatch(sources: List<CatalogueSource>, titles: List<String>): Match? = coroutineScope {
        val permits = Semaphore(MAX_PARALLEL_SOURCES)
        sources
            .map { source -> async(Dispatchers.IO) { permits.withPermit { matchIn(source, titles) } } }
            .awaitAll()
            .filterNotNull()
            .maxByOrNull { it.chapterCount }
    }

    private suspend fun matchIn(source: CatalogueSource, titles: List<String>): Match? {
        return try {
            // A slow source would hold back every series after this one
            withTimeoutOrNull(SOURCE_TIMEOUT) {
                val manga = SeriesTitleMatch.findInSource(source, titles) ?: return@withTimeoutOrNull null
                val chapterCount = source
                    .getMangaUpdate(manga, emptyList(), fetchDetails = false, fetchChapters = true)
                    .chapters
                    .distinctChapterCount(manga.title)
                Match(source = source, manga = manga, chapterCount = chapterCount).takeIf { chapterCount > 0 }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "${source.name}: couldn't look for ${titles.first()}" }
            null
        }
    }

    private suspend fun getEnabledSources(): List<CatalogueSource> {
        val enabledLanguages = sourcePreferences.enabledLanguages.get()
        val disabledSources = sourcePreferences.disabledSources.get()
        return sourceManager.getAll()
            .filterIsInstance<CatalogueSource>()
            .filter { it.lang in enabledLanguages && "${it.id}" !in disabledSources && !it.isLocal() }
    }

    private companion object {
        const val MAX_PARALLEL_SOURCES = 5

        // Trackers can list many names; the first ones are the main ones and almost always enough
        const val MAX_TITLES = 4

        val SOURCE_TIMEOUT = 20.seconds
    }
}
