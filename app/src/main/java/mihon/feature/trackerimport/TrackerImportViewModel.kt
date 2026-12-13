package mihon.feature.trackerimport

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.TrackerListEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.manga.interactor.FindBestSourceManga
import mihon.domain.manga.model.toDomainManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import mihon.domain.track.interactor.SearchAlternativeTitles
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.chapter.interactor.SetMangaDefaultChapterFlags
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.track.repository.TrackRepository
import java.util.Locale
import kotlin.time.Clock

/** Lists the series on the user's tracker lists that the library lacks, and adds them from the best source. */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class TrackerImportViewModel(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val trackerManager: TrackerManager,
    private val getFavorites: GetFavorites,
    private val trackRepository: TrackRepository,
    private val findBestSourceManga: FindBestSourceManga,
    private val networkToLocalManga: NetworkToLocalManga,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val setMangaDefaultChapterFlags: SetMangaDefaultChapterFlags,
    private val updateManga: UpdateManga,
    private val getCategories: GetCategories,
    private val setMangaCategories: SetMangaCategories,
    private val libraryPreferences: LibraryPreferences,
) : ViewModel() {

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private var workJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // Reads the lists again when the user logs in, as on the first launch, where nobody is logged in yet
            trackerManager.loggedInTrackersFlow()
                .distinctUntilChangedBy { trackers -> trackers.map { it.id } }
                .collectLatest { trackers -> load(trackers) }
        }
    }

    private suspend fun load(loggedInTrackers: List<Tracker>) {
        state.update { it.copy(isLoading = true) }
        val lists = loggedInTrackers
            .map { tracker -> viewModelScope.async(Dispatchers.IO) { tracker to readList(tracker) } }
            .awaitAll()
        // Trackers that can't list the user's series give null and aren't mentioned
        val listedTrackers = lists.filter { (_, list) -> list != ListResult.Unsupported }
        val failedTrackers = lists
            .filter { (_, list) -> list == ListResult.Failed }
            .map { (tracker, _) -> tracker.name }
        val entries = lists.flatMap { (tracker, list) ->
            (list as? ListResult.Listed)?.entries.orEmpty().map { tracker to it }
        }

        val favorites = getFavorites.await()
        val libraryTracks = trackRepository.getTracksByMangaIds(favorites.map { it.id })
            .values
            .flatten()
            .mapTo(HashSet()) { it.trackerId to it.remoteId }
        val libraryTitles = favorites.mapTo(HashSet()) { SearchAlternativeTitles.normalize(it.title) }

        val works = groupBySeries(entries)
            .filterNot { group ->
                group.any { (tracker, entry) ->
                    (tracker.id to entry.track.remote_id) in libraryTracks ||
                        entry.titles.any { title ->
                            val normalizedTitle = SearchAlternativeTitles.normalize(title)
                            normalizedTitle.isNotEmpty() && normalizedTitle in libraryTitles
                        }
                }
            }
            .map { it.toWork() }
        val statuses = works.flatMap { it.statuses }.distinct()

        state.update {
            it.copy(
                isLoading = false,
                hasListingTrackers = listedTrackers.isNotEmpty(),
                failedTrackers = failedTrackers,
                works = works,
                statuses = statuses,
                selectedStatuses = statuses.toSet(),
            )
        }
    }

    private suspend fun readList(tracker: Tracker): ListResult {
        return try {
            tracker.getUserList()?.let { ListResult.Listed(it) } ?: ListResult.Unsupported
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't read the list of ${tracker.name}" }
            ListResult.Failed
        }
    }

    /** Puts together the entries of different trackers that share a name, which are the same series. */
    private fun groupBySeries(
        entries: List<Pair<Tracker, TrackerListEntry>>,
    ): List<List<Pair<Tracker, TrackerListEntry>>> {
        val groups = mutableListOf<MutableList<Pair<Tracker, TrackerListEntry>>>()
        val groupsByTitle = HashMap<String, MutableList<Pair<Tracker, TrackerListEntry>>>()
        entries.forEach { trackerEntry ->
            val (tracker, entry) = trackerEntry
            val normalizedTitles = entry.titles.map(SearchAlternativeTitles::normalize).filter { it.isNotEmpty() }
            val group = normalizedTitles
                .firstNotNullOfOrNull { groupsByTitle[it] }
                // Two entries of one tracker are two series, however alike their names
                ?.takeIf { group -> group.none { (groupTracker, _) -> groupTracker.id == tracker.id } }
                ?: mutableListOf<Pair<Tracker, TrackerListEntry>>().also { groups += it }
            group += trackerEntry
            normalizedTitles.forEach { groupsByTitle.putIfAbsent(it, group) }
        }
        return groups
    }

    private fun List<Pair<Tracker, TrackerListEntry>>.toWork(): Work {
        val (firstTracker, firstEntry) = first()
        return Work(
            key = "${firstTracker.id}-${firstEntry.track.remote_id}",
            title = firstEntry.track.title,
            coverUrl = firstNotNullOfOrNull { (_, entry) -> entry.track.cover_url.ifEmpty { null } },
            titles = flatMap { (_, entry) -> entry.titles }.distinct(),
            trackEntries = map { (tracker, entry) -> TrackEntry(tracker.id, tracker.name, entry) },
            statuses = mapNotNull { (tracker, entry) -> tracker.getStatus(entry.track.status) }.toSet(),
            lastChapterRead = maxOf { (_, entry) -> entry.track.last_chapter_read },
        )
    }

    fun toggleStatus(status: StringResource) {
        state.update {
            val selected = if (status in
                it.selectedStatuses
            ) {
                it.selectedStatuses - status
            } else {
                it.selectedStatuses + status
            }
            it.copy(selectedStatuses = selected)
        }
    }

    fun toggleWork(key: String) {
        updateWork(key) { it.copy(selected = !it.selected) }
    }

    fun selectAll(selected: Boolean) {
        val shownKeys = state.value.shownWorks.mapTo(HashSet()) { it.key }
        state.update { current ->
            current.copy(works = current.works.map { if (it.key in shownKeys) it.copy(selected = selected) else it })
        }
    }

    /** Looks for the best source of each selected series not found yet, one series at a time. */
    fun searchSources() {
        if (workJob?.isActive == true) return
        val works = state.value.shownWorks.filter { it.selected && it.result.canSearch }
        if (works.isEmpty()) return
        val language = Locale.getDefault().language
        workJob = viewModelScope.launch(Dispatchers.IO) {
            works.forEachIndexed { index, work ->
                state.update { it.copy(progress = Progress(Progress.Kind.SEARCHING, index, works.size)) }
                updateWork(work.key) { it.copy(result = Result.Searching) }
                val match = findBestSourceManga.await(work.titles, language)
                updateWork(work.key) { it.copy(result = match?.let(Result::Found) ?: Result.NotFound) }
            }
            state.update { it.copy(progress = null) }
        }
    }

    /** Adds every selected series a source was found for to the library, with its trackers bound. */
    fun addFound() {
        if (workJob?.isActive == true) return
        val works = state.value.shownWorks.filter { it.selected && it.result is Result.Found }
        if (works.isEmpty()) return
        // Outlives the screen, so leaving it doesn't leave series half added
        workJob = appScope.launch(Dispatchers.IO) {
            val categoryIds = defaultCategoryIds()
            works.forEachIndexed { index, work ->
                state.update { it.copy(progress = Progress(Progress.Kind.ADDING, index, works.size)) }
                val match = (work.result as Result.Found).match
                updateWork(work.key) { it.copy(result = Result.Adding) }
                val added = add(work, match, categoryIds)
                updateWork(work.key) { it.copy(result = if (added) Result.Added else Result.Found(match)) }
            }
            state.update { it.copy(progress = null) }
        }
    }

    private suspend fun add(work: Work, match: FindBestSourceManga.Match, categoryIds: List<Long>): Boolean {
        return try {
            val manga = networkToLocalManga(match.manga.toDomainManga(match.source.id))
            updateMangaFromRemote(source = match.source, manga = manga, updateChapters = true).getOrThrow()
            if (!manga.favorite) {
                setMangaDefaultChapterFlags.await(manga)
                updateManga.await(MangaUpdate(manga.id) { favoriteAt = Clock.System.now() })
                setMangaCategories.await(manga.id, categoryIds)
            }
            // Binding takes the status and progress from the tracker and marks the chapters read up to it
            work.trackEntries.forEach { trackEntry ->
                trackerManager.get(trackEntry.trackerId)?.register(trackEntry.entry.track, manga.id)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Couldn't add ${work.title} from ${match.source.name}" }
            false
        }
    }

    private suspend fun defaultCategoryIds(): List<Long> {
        val defaultCategoryId = libraryPreferences.defaultCategory.get().toLong()
        val hasDefaultCategory = defaultCategoryId != 0L && getCategories.await().any { it.id == defaultCategoryId }
        return if (hasDefaultCategory) listOf(defaultCategoryId) else emptyList()
    }

    private fun updateWork(key: String, transform: (Work) -> Work) {
        state.update { current ->
            current.copy(works = current.works.map { if (it.key == key) transform(it) else it })
        }
    }

    private sealed interface ListResult {
        data object Unsupported : ListResult
        data object Failed : ListResult
        data class Listed(val entries: List<TrackerListEntry>) : ListResult
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        /** Whether a logged in tracker can list the user's series. */
        val hasListingTrackers: Boolean = false,
        /** Names of the trackers whose list couldn't be read. */
        val failedTrackers: List<String> = emptyList(),
        val works: List<Work> = emptyList(),
        /** The statuses the series have on the trackers, which choose the series shown. */
        val statuses: List<StringResource> = emptyList(),
        val selectedStatuses: Set<StringResource> = emptySet(),
        val progress: Progress? = null,
    ) {
        val shownWorks: List<Work> = works.filter { work -> work.statuses.any { it in selectedStatuses } }
    }

    @Immutable
    data class Work(
        val key: String,
        val title: String,
        val coverUrl: String?,
        val titles: List<String>,
        val trackEntries: List<TrackEntry>,
        val statuses: Set<StringResource>,
        val lastChapterRead: Double,
        val selected: Boolean = true,
        val result: Result = Result.NotSearched,
    )

    data class TrackEntry(
        val trackerId: Long,
        val trackerName: String,
        val entry: TrackerListEntry,
    )

    sealed interface Result {
        /** Whether looking for a source again makes sense. */
        val canSearch: Boolean
            get() = this == NotSearched || this == NotFound

        data object NotSearched : Result
        data object Searching : Result
        data class Found(val match: FindBestSourceManga.Match) : Result
        data object NotFound : Result
        data object Adding : Result
        data object Added : Result
    }

    data class Progress(
        val kind: Kind,
        val done: Int,
        val total: Int,
    ) {
        enum class Kind { SEARCHING, ADDING }
    }
}
