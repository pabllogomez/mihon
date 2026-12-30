package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.data.track.model.TitleSearchResult
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.domain.manga.interactor.SeriesTitleMatch
import mihon.domain.manga.interactor.distinctChapterCount
import mihon.domain.manga.model.toDomainManga
import mihon.domain.track.interactor.SearchAlternativeTitles
import mihon.feature.genresearch.GenreKey
import tachiyomi.core.common.preference.toggle
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

abstract class SearchViewModel(
    initialState: State = State(),
    sourcePreferences: SourcePreferences,
    private val sourceManager: SourceManager,
    private val extensionManager: ExtensionManager,
    private val networkToLocalManga: NetworkToLocalManga,
    private val getManga: GetManga,
    private val preferences: SourcePreferences,
    private val searchAlternativeTitles: SearchAlternativeTitles,
) : ViewModel() {

    val state: StateFlow<State>
        field = MutableStateFlow<State>(initialState)

    // Subclasses can't touch the backing field (Kotlin forbids a visibility modifier on one),
    // so state writes from them go through here.
    protected fun updateState(function: (State) -> State) {
        state.update(function)
    }

    private val coroutineDispatcher = Dispatchers.IO.limitedParallelism(5)

    // Separate from the searches, so counting doesn't wait for every search to be done
    private val countDispatcher = Dispatchers.IO.limitedParallelism(5)
    private var searchJob: Job? = null

    private val enabledLanguages = sourcePreferences.enabledLanguages.get()
    private val disabledSources = sourcePreferences.disabledSources.get()
    protected val pinnedSources = sourcePreferences.pinnedSources.get()

    private var lastQuery: String? = null
    private var lastSourceFilter: SourceFilter? = null
    private var lastSearchTitles: List<String> = emptyList()

    protected var extensionFilter: String? = null

    // Read by the comparator, which runs inside state updates where state.value is the previous state
    @Volatile
    private var rankByChapterCount = false

    open val sortComparator = { map: Map<Source, SearchItemResult> ->
        compareBy<Source>(
            { (map[it] as? SearchItemResult.Success)?.isEmpty ?: true },
            { source ->
                val chapterCount = (map[source] as? SearchItemResult.Success)?.chapterCount
                // Most chapters first, then sources whose chapters couldn't be counted
                if (rankByChapterCount) -(chapterCount ?: -1) else 0
            },
            { "${it.id}" !in pinnedSources },
            { "${it.name.lowercase()} (${it.lang})" },
        )
    }

    init {
        viewModelScope.launch {
            preferences.globalSearchFilterState.changes().collectLatest { onlyShowHasResults ->
                state.update { it.copy(onlyShowHasResults = onlyShowHasResults) }
            }
        }
        viewModelScope.launch {
            preferences.globalSearchAlternativeTitles.changes().collectLatest { enabled ->
                state.update { it.copy(searchAlternativeTitles = enabled) }
            }
        }
    }

    @Composable
    fun getManga(initialManga: Manga): androidx.compose.runtime.State<Manga> {
        return produceState(initialValue = initialManga) {
            getManga.subscribe(initialManga.url, initialManga.source)
                .filterNotNull()
                .collectLatest { manga ->
                    value = manga
                }
        }
    }

    open suspend fun getEnabledSources(): List<Source> {
        return sourceManager.getAll()
            .filter { (it.lang in enabledLanguages || it.isLocal()) && "${it.id}" !in disabledSources }
            .sortedWith(
                compareBy(
                    { "${it.id}" !in pinnedSources },
                    { "${it.name.lowercase()} (${it.lang})" },
                ),
            )
    }

    private suspend fun getSelectedSources(): List<Source> {
        val enabledSources = getEnabledSources()

        val filter = extensionFilter
        if (filter.isNullOrEmpty()) {
            return enabledSources
        }

        return extensionManager.getLoadedExtensions()
            .filter { it.pkgName == filter }
            .flatMap { it.sources }
            .filter { it in enabledSources }
    }

    fun updateSearchQuery(query: String?) {
        state.update { it.copy(searchQuery = query) }
    }

    fun setSourceFilter(filter: SourceFilter) {
        state.update { it.copy(sourceFilter = filter) }
        val author = state.value.author
        val genres = state.value.genres
        when {
            author != null -> searchAuthor(author.name)
            genres.isNotEmpty() -> searchGenres(genres)
            else -> search()
        }
    }

    fun toggleFilterResults() {
        preferences.globalSearchFilterState.toggle()
    }

    fun toggleAlternativeTitles() {
        preferences.globalSearchAlternativeTitles.toggle()
    }

    fun search() {
        val query = state.value.searchQuery
        val sourceFilter = state.value.sourceFilter

        if (query.isNullOrBlank()) return

        val sameQuery = this.lastQuery == query
        if (sameQuery && this.lastSourceFilter == sourceFilter) return

        this.lastQuery = query
        this.lastSourceFilter = sourceFilter

        searchJob?.cancel()

        if (sameQuery) {
            searchSources(lastSearchTitles, reuseResults = true)
            return
        }

        // A search scoped to one extension opens the single match straight away, so it isn't interrupted
        if (!preferences.globalSearchAlternativeTitles.get() || !extensionFilter.isNullOrEmpty()) {
            searchSources(listOf(query), reuseResults = false)
            return
        }

        searchJob = viewModelScope.launch(Dispatchers.IO) {
            state.update { it.copy(isLookingUpTitles = true, items = emptyMap()) }
            val series = searchAlternativeTitles(query)
            state.update { it.copy(isLookingUpTitles = false) }
            if (series.isEmpty()) {
                searchSources(listOf(query), reuseResults = false)
            } else {
                state.update { it.copy(dialog = Dialog.ChooseSeries(query, series)) }
            }
        }
    }

    /** Searches with a series' names already known, such as those of a related work. */
    fun search(query: String, titles: List<String>) {
        lastQuery = query
        lastSourceFilter = state.value.sourceFilter
        searchSources(titles, reuseResults = false)
    }

    fun onSeriesChosen(series: TitleSearchResult?) {
        val dialog = state.value.dialog as? Dialog.ChooseSeries ?: return
        state.update { it.copy(dialog = null) }
        val titles = if (series == null) {
            listOf(dialog.query)
        } else {
            SearchAlternativeTitles.titlesToSearch(dialog.query, series)
        }
        searchSources(titles, reuseResults = false)
    }

    fun openGenresDialog() {
        state.update { it.copy(dialog = Dialog.ChooseGenres(genres = null)) }
        viewModelScope.launch(Dispatchers.IO) {
            val sourceGenres = getSelectedSources()
                .map { source -> async { source.genreNames().map { it to source.id } } }
                .awaitAll()
            val genres = sourceGenres
                .flatten()
                .groupBy { (name, _) -> GenreKey.of(name) }
                .map { (key, namedGenres) ->
                    // The spelling most sources use first, and the earlier source's on a tie, which is a pinned one
                    val spellings = namedGenres
                        .groupBy { (name, _) -> name.lowercase() }
                        .values
                        .sortedByDescending { it.size }
                        .map { it.first().first }
                    GenreOption(
                        key = key,
                        name = spellings.first(),
                        otherNames = spellings.drop(1),
                        sourceCount = namedGenres.distinctBy { (_, sourceId) -> sourceId }.size,
                    )
                }
                .sortedBy { it.name.lowercase() }
            // Unless it was closed meanwhile
            state.update { current ->
                if (current.dialog is Dialog.ChooseGenres) {
                    current.copy(
                        dialog = Dialog.ChooseGenres(genres),
                    )
                } else {
                    current
                }
            }
        }
    }

    /**
     * Lists the entries of every source that has any of [genres], in all of the ones it has: requiring every genre
     * would leave out most sources, as they each name and offer different ones.
     */
    fun searchGenres(genres: List<String>) {
        // So searching the same text again afterwards isn't taken for the search already shown
        lastQuery = null
        rankByChapterCount = false
        state.update {
            it.copy(
                dialog = null,
                genres = genres,
                author = null,
                searchTitles = emptyList(),
                rankedByChapterCount = false,
            )
        }

        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            val genreKeys = genres.mapTo(HashSet(), GenreKey::of)
            val sourceFilters = getSelectedSources()
                .filter { source -> source.genreNames().any { GenreKey.of(it) in genreKeys } }
                .mapNotNull { source -> source.filtersWithGenres(genreKeys)?.let { filters -> source to filters } }
            searchWithFilters(sourceFilters)
        }
    }

    /**
     * Lists the works of [author] in every source that can look up an author, leaving the others out, as most
     * sources only match a search against titles.
     */
    fun searchAuthor(author: String) {
        // So searching the same text again afterwards isn't taken for the search already shown
        lastQuery = null
        rankByChapterCount = false
        state.update {
            it.copy(
                dialog = null,
                searchQuery = author,
                author = AuthorSearch(author, sourceCount = null),
                genres = emptyList(),
                searchTitles = emptyList(),
                rankedByChapterCount = false,
                items = emptyMap(),
            )
        }

        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            val sourceFilters = getSelectedSources()
                .mapNotNull { source -> source.filtersWithAuthor(author)?.let { filters -> source to filters } }
            state.update { it.copy(author = it.author?.copy(sourceCount = sourceFilters.size)) }
            searchWithFilters(sourceFilters)
        }
    }

    /** Searches each source with its own filters set and no text, as genre and author searches need. */
    private suspend fun searchWithFilters(sourceFilters: List<Pair<Source, FilterList>>) {
        coroutineScope {
            updateItems(sourceFilters.associate { (source, _) -> source to SearchItemResult.Loading })

            sourceFilters.map { (source, filters) ->
                async {
                    val result = try {
                        val page = withContext(coroutineDispatcher) { source.getSearchManga(1, "", filters) }
                        val mangas = page.mangas
                            .map { it.toDomainManga(source.id) }
                            .distinctBy { it.url }
                        SearchItemResult.Success(networkToLocalManga(mangas))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SearchItemResult.Error(e)
                    }
                    if (isActive) updateItem(source, result)
                }
            }
                .awaitAll()
        }
    }

    /** The source's filters with its author filter set to [author], or null when it has none. */
    private fun Source.filtersWithAuthor(author: String): FilterList? {
        val filters = getFilterListOrNull() ?: return null
        val authorFilter = filters
            .flatMap { filter ->
                if (filter is Filter.Group<*>) filter.state.filterIsInstance<Filter<*>>() else listOf(filter)
            }
            .filterIsInstance<Filter.Text>()
            .firstOrNull { authorFilterName.containsMatchIn(it.name) }
            ?: return null
        authorFilter.state = author
        return filters
    }

    // Building a source's filters can be slow, and the genres are listed and then searched with
    private val genreNamesBySource = ConcurrentHashMap<Long, List<String>>()

    private fun Source.genreNames(): List<String> {
        return genreNamesBySource.getOrPut(id) {
            genreFilters(getFilterListOrNull() ?: return emptyList())
                .map { it.name.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
        }
    }

    /** The source's filters with each of [genreKeys] it offers picked, or null when it offers none. */
    private fun Source.filtersWithGenres(genreKeys: Set<String>): FilterList? {
        val filters = getFilterListOrNull() ?: return null
        val matchingFilters = genreFilters(filters)
            .groupBy { GenreKey.of(it.name) }
            .filterKeys { it in genreKeys }
            .values
            .map { it.first() }
        if (matchingFilters.isEmpty()) return null
        matchingFilters.forEach { filter ->
            when (filter) {
                is Filter.TriState -> filter.state = Filter.TriState.STATE_INCLUDE
                is Filter.CheckBox -> filter.state = true
                else -> {}
            }
        }
        return filters
    }

    /** The options sources group under a filter, which is where they list their genres and tags. */
    private fun genreFilters(filters: FilterList): List<Filter<*>> {
        return filters
            .filterIsInstance<Filter.Group<*>>()
            .flatMap { group -> group.state.filterIsInstance<Filter<*>>() }
            .filter { it is Filter.CheckBox || it is Filter.TriState }
    }

    private fun Source.getFilterListOrNull(): FilterList? {
        return try {
            getFilterList()
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't get the filters of $name" }
            null
        }
    }

    private fun searchSources(titles: List<String>, reuseResults: Boolean) {
        lastSearchTitles = titles
        rankByChapterCount = false
        state.update {
            it.copy(searchTitles = titles, genres = emptyList(), author = null, rankedByChapterCount = false)
        }

        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            val sources = getSelectedSources()

            // Reuse previous results if possible
            if (reuseResults) {
                val existingResults = state.value.items
                updateItems(
                    sources
                        .associateWith { existingResults[it] ?: SearchItemResult.Loading },
                )
            } else {
                updateItems(
                    sources
                        .associateWith { SearchItemResult.Loading },
                )
            }

            sources.map { source ->
                async {
                    if (state.value.items[source] !is SearchItemResult.Loading) {
                        return@async
                    }

                    val found = mutableListOf<Manga>()
                    var firstError: Exception? = null
                    titles.forEach { title ->
                        try {
                            val page = withContext(coroutineDispatcher) {
                                source.getSearchManga(1, title, source.getFilterList())
                            }
                            val newManga = page.mangas
                                .map { it.toDomainManga(source.id) }
                                .filter { manga -> found.none { it.url == manga.url } }
                                .distinctBy { it.url }
                                .let { networkToLocalManga(it) }
                            found += newManga
                            if (isActive) {
                                updateItem(source, SearchItemResult.Success(found.toList(), isComplete = false))
                            }
                        } catch (e: Exception) {
                            if (firstError == null) firstError = e
                        }
                    }
                    val error = firstError
                    if (isActive && found.isEmpty()) {
                        val result = if (error != null) {
                            SearchItemResult.Error(error)
                        } else {
                            SearchItemResult.Success(emptyList())
                        }
                        updateItem(source, result)
                    }

                    if (found.isEmpty()) return@async
                    val closest = SeriesTitleMatch.closest(found, titles) { it.title }
                    val chapters = closest?.let { fetchChapterSummary(source, it) }
                    if (isActive) {
                        val result = SearchItemResult.Success(
                            result = found.toList(),
                            chapterCount = chapters?.count,
                            latestChapterAt = chapters?.latestUploadAt,
                        )
                        updateItem(source, result)
                    }
                }
            }
                .awaitAll()

            // Only once every source is done, so results don't jump around while they come in
            rankByChapterCount = true
            // Together, so the screen never sees the new order without the flag that scrolls to it
            state.update { it.copy(items = it.items.sorted(), rankedByChapterCount = true) }
        }
    }

    private class ChapterSummary(val count: Int, val latestUploadAt: Long?)

    private suspend fun fetchChapterSummary(source: Source, manga: Manga): ChapterSummary? {
        return try {
            // A slow source would hold back ordering the results, which waits for every count
            withTimeoutOrNull(CHAPTER_COUNT_TIMEOUT) {
                withContext(countDispatcher) {
                    val chapters = source
                        .getMangaUpdate(manga.toSManga(), emptyList(), fetchDetails = false, fetchChapters = true)
                        .chapters
                    ChapterSummary(
                        count = chapters.distinctChapterCount(manga.title),
                        // Sources without dates give 0
                        latestUploadAt = chapters.maxOfOrNull { it.date_upload }?.takeIf { it > 0 },
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't count the chapters of ${manga.title} in ${source.name}" }
            null
        }
    }

    private fun updateItems(items: Map<Source, SearchItemResult>) {
        state.update {
            it.copy(
                items = items.sorted(),
            )
        }
    }

    private fun updateItem(source: Source, result: SearchItemResult) {
        state.update { currentState ->
            val key = currentState.items.keys.find { it.id == source.id } ?: return@update currentState
            val newItems = currentState.items + (key to result)
            currentState.copy(
                items = newItems.sorted(),
            )
        }
    }

    private fun Map<Source, SearchItemResult>.sorted(): Map<Source, SearchItemResult> {
        return toList()
            .sortedWith(compareBy(sortComparator(this)) { it.first })
            .toMap()
    }

    fun setMigrateDialog(currentId: Long, target: Manga) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = getManga.await(currentId) ?: return@launch
            state.update { it.copy(dialog = Dialog.Migrate(target, current)) }
        }
    }

    fun clearDialog() {
        state.update { it.copy(dialog = null) }
    }

    @Immutable
    data class State(
        val from: Manga? = null,
        val searchQuery: String? = null,
        val sourceFilter: SourceFilter = SourceFilter.PinnedOnly,
        val onlyShowHasResults: Boolean = false,
        val items: Map<Source, SearchItemResult> = mapOf(),
        val dialog: Dialog? = null,
        val searchAlternativeTitles: Boolean = true,
        val isLookingUpTitles: Boolean = false,
        /** Every title sources are searched with; more than one when alternative titles are used. */
        val searchTitles: List<String> = emptyList(),
        /** Genres searched instead of a text, every one of them in each source. */
        val genres: List<String> = emptyList(),
        /** An author whose works are searched instead of a text, in the sources that can look one up. */
        val author: AuthorSearch? = null,
        /** Whether results are ordered by how many chapters they have, which happens once every source is done. */
        val rankedByChapterCount: Boolean = false,
    ) {
        val progress: Int = items.count { (_, result) ->
            result !is SearchItemResult.Loading && (result as? SearchItemResult.Success)?.isComplete != false
        }
        val total: Int = items.size
        val filteredItems = items.filter { (_, result) -> result.isVisible(onlyShowHasResults) }
    }

    sealed interface Dialog {
        data class Migrate(val target: Manga, val current: Manga) : Dialog
        data class ChooseSeries(val query: String, val series: List<TitleSearchResult>) : Dialog

        /** [genres] is null while they're being read from the sources. */
        data class ChooseGenres(val genres: List<GenreOption>?) : Dialog
    }
}

@Immutable
data class AuthorSearch(
    val name: String,
    /** How many of the chosen sources can look up an author, null while that's being checked. */
    val sourceCount: Int?,
)

@Immutable
data class GenreOption(
    /** What every name of the genre has in common, from [mihon.feature.genresearch.GenreKey]. */
    val key: String,
    val name: String,
    /** How other sources spell it. */
    val otherNames: List<String>,
    /** How many of the searched sources offer it. */
    val sourceCount: Int,
)

enum class SourceFilter {
    All,
    PinnedOnly,
}

sealed interface SearchItemResult {
    data object Loading : SearchItemResult

    data class Error(
        val throwable: Throwable,
    ) : SearchItemResult

    data class Success(
        val result: List<Manga>,
        /** Chapters of the result that best matches the searched titles, once they're fetched. */
        val chapterCount: Int? = null,
        /** When the newest of those chapters came out, in epoch milliseconds, if the source dates them. */
        val latestChapterAt: Long? = null,
        /** False while more titles are searched or the chapters are counted. */
        val isComplete: Boolean = true,
    ) : SearchItemResult {
        val isEmpty: Boolean
            get() = result.isEmpty()
    }

    fun isVisible(onlyShowHasResults: Boolean): Boolean {
        return !onlyShowHasResults || (this is Success && !this.isEmpty)
    }
}

private val CHAPTER_COUNT_TIMEOUT = 10.seconds

// How sources name a text filter for the author, in the languages they're most often in
private val authorFilterName = Regex("autor|author|auteur|autore|mangaka|作者|작가", RegexOption.IGNORE_CASE)
