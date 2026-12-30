package mihon.feature.mangadex

import dev.zacsweers.metro.Inject
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.Source
import mihon.data.mangadex.MangaDex
import mihon.data.mangadex.MangaDexGroups
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

/** Finds an entry's page on MangaDex, to open it there instead of on the source it was added from. */
@Inject
class FindMangaDexPage(
    private val mangaDex: MangaDex,
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
) {

    /** The enabled MangaDex source that opens the page, or null when none is enabled. */
    suspend fun enabledSource(): Source? {
        val disabledSources = sourcePreferences.disabledSources.get()
        return sourceManager.getAll()
            .firstOrNull { it.name == MangaDex.SOURCE_NAME && "${it.id}" !in disabledSources }
    }

    /** The page of [manga], read from a linked MangaDex entry or else searched by every title, or null if not found. */
    suspend fun await(manga: Manga, linkedManga: List<Manga>): String? {
        val linkedSeriesId = linkedManga
            .filter { sourceManager.get(it.source)?.name == MangaDex.SOURCE_NAME }
            .firstNotNullOfOrNull { MangaDexGroups.seriesId(it.url) }
        val seriesId = linkedSeriesId
            ?: mangaDex.findSeries((listOf(manga) + linkedManga).map { it.title }.distinct())?.id
            ?: return null
        return "$PAGE_URL/$seriesId"
    }

    companion object {
        private const val PAGE_URL = "https://mangadex.org/title"
    }
}
