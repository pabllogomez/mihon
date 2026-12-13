package mihon.feature.tracklibrary

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.domain.track.interactor.SearchTrackerByAllTitles
import mihon.feature.secretarea.SecretArea
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.repository.TrackRepository

/** Finds the library entries on the trackers they aren't tracked with yet, and tracks them all at once. */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class TrackLibraryViewModel(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val trackerManager: TrackerManager,
    private val getFavorites: GetFavorites,
    private val trackRepository: TrackRepository,
    private val secretArea: SecretArea,
    private val searchTrackerByAllTitles: SearchTrackerByAllTitles,
) : ViewModel() {

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private var workJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) { load() }
    }

    private suspend fun load() {
        // Enhanced trackers, such as Komga, track their own source's entries on their own
        val trackers = trackerManager.loggedInTrackers().filterNot { it is EnhancedTracker }
        // Secret entries stay off trackers, where others could see them
        val secretIds = secretArea.awaitSecretMangaIds()
        val favorites = getFavorites.await().filterNot { it.id in secretIds }
        val trackedTrackerIds = trackRepository.getTracksByMangaIds(favorites.map { it.id })
            .mapValues { (_, tracks) -> tracks.mapTo(HashSet()) { it.trackerId } }

        val entries = favorites
            .map { manga ->
                val tracked = trackedTrackerIds[manga.id].orEmpty()
                Entry(
                    manga = manga,
                    untrackedTrackerIds = trackers.map { it.id }.filterNot { it in tracked }.toSet(),
                )
            }
            .filter { it.untrackedTrackerIds.isNotEmpty() }
            .sortedBy { it.manga.title.lowercase() }

        state.update {
            it.copy(
                isLoading = false,
                trackers = trackers.map { tracker -> TrackerOption(tracker.id, tracker.name) },
                selectedTrackerIds = trackers.mapTo(HashSet()) { tracker -> tracker.id },
                entries = entries,
            )
        }
    }

    fun toggleTracker(trackerId: Long) {
        state.update {
            val selected = it.selectedTrackerIds
            it.copy(selectedTrackerIds = if (trackerId in selected) selected - trackerId else selected + trackerId)
        }
    }

    fun toggleEntry(mangaId: Long) {
        updateEntry(mangaId) { it.copy(selected = !it.selected) }
    }

    fun selectAll(selected: Boolean) {
        val shownIds = state.value.shownEntries.mapTo(HashSet()) { it.manga.id }
        state.update { current ->
            current.copy(
                entries = current.entries.map {
                    if (it.manga.id in
                        shownIds
                    ) {
                        it.copy(selected = selected)
                    } else {
                        it
                    }
                },
            )
        }
    }

    /** Looks for each selected entry on the chosen trackers it isn't on yet, one entry at a time. */
    fun searchTrackers() {
        if (workJob?.isActive == true) return
        val current = state.value
        val searches = current.shownEntries
            .filter { it.selected }
            .map { entry -> entry to entry.pendingTrackerIds(current.selectedTrackerIds) }
            .filter { (_, trackerIds) -> trackerIds.isNotEmpty() }
        if (searches.isEmpty()) return

        workJob = viewModelScope.launch(Dispatchers.IO) {
            searches.forEachIndexed { index, (entry, trackerIds) ->
                state.update { it.copy(progress = Progress(Progress.Kind.SEARCHING, index, searches.size)) }
                trackerIds.forEach { trackerId ->
                    val tracker = trackerManager.get(trackerId) ?: return@forEach
                    setResult(entry.manga.id, trackerId, Result.Searching)
                    setResult(entry.manga.id, trackerId, findMatch(tracker, entry.manga.title))
                }
            }
            state.update { it.copy(progress = null) }
        }
    }

    private suspend fun findMatch(tracker: Tracker, title: String): Result {
        return try {
            searchTrackerByAllTitles.findMatch(tracker, title)?.let(Result::Found) ?: Result.NotFound
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "${tracker.name}: couldn't look for $title" }
            Result.NotFound
        }
    }

    /** Tracks every selected entry with the matches found on the chosen trackers. */
    fun trackFound() {
        if (workJob?.isActive == true) return
        val current = state.value
        val bindings = current.shownEntries
            .filter { it.selected }
            .flatMap { entry ->
                entry.results
                    .filterKeys { it in current.selectedTrackerIds }
                    .mapNotNull { (trackerId, result) ->
                        (result as? Result.Found)?.let { Binding(entry.manga.id, trackerId, it.match) }
                    }
            }
        if (bindings.isEmpty()) return

        // Outlives the screen, so leaving it doesn't leave entries half tracked
        workJob = appScope.launch(Dispatchers.IO) {
            bindings.forEachIndexed { index, binding ->
                state.update { it.copy(progress = Progress(Progress.Kind.TRACKING, index, bindings.size)) }
                setResult(binding.mangaId, binding.trackerId, Result.Tracking)
                val tracked = register(binding)
                setResult(
                    binding.mangaId,
                    binding.trackerId,
                    if (tracked) Result.Tracked else Result.Found(binding.match),
                )
            }
            state.update { it.copy(progress = null) }
        }
    }

    private suspend fun register(binding: Binding): Boolean {
        val tracker = trackerManager.get(binding.trackerId) ?: return false
        return try {
            tracker.register(binding.match, binding.mangaId)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "${tracker.name}: couldn't track ${binding.match.title}" }
            false
        }
    }

    private fun setResult(mangaId: Long, trackerId: Long, result: Result) {
        updateEntry(mangaId) { it.copy(results = it.results + (trackerId to result)) }
    }

    private fun updateEntry(mangaId: Long, transform: (Entry) -> Entry) {
        state.update { current ->
            current.copy(entries = current.entries.map { if (it.manga.id == mangaId) transform(it) else it })
        }
    }

    private data class Binding(val mangaId: Long, val trackerId: Long, val match: TrackSearch)

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        /** The logged in trackers an entry can be tracked with from here. */
        val trackers: List<TrackerOption> = emptyList(),
        val selectedTrackerIds: Set<Long> = emptySet(),
        val entries: List<Entry> = emptyList(),
        val progress: Progress? = null,
    ) {
        /** Entries missing from at least one chosen tracker. */
        val shownEntries: List<Entry> = entries.filter { entry ->
            entry.untrackedTrackerIds.any { it in selectedTrackerIds }
        }
    }

    data class TrackerOption(val id: Long, val name: String)

    @Immutable
    data class Entry(
        val manga: Manga,
        val untrackedTrackerIds: Set<Long>,
        val selected: Boolean = true,
        val results: Map<Long, Result> = emptyMap(),
    ) {
        /** The chosen trackers this entry still has to be looked for on. */
        fun pendingTrackerIds(selectedTrackerIds: Set<Long>): List<Long> {
            return untrackedTrackerIds
                .filter { it in selectedTrackerIds }
                .filter { trackerId -> results[trackerId].let { it == null || it == Result.NotFound } }
        }
    }

    sealed interface Result {
        data object Searching : Result
        data class Found(val match: TrackSearch) : Result
        data object NotFound : Result
        data object Tracking : Result
        data object Tracked : Result
    }

    data class Progress(
        val kind: Kind,
        val done: Int,
        val total: Int,
    ) {
        enum class Kind { SEARCHING, TRACKING }
    }
}
