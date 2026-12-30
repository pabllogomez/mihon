package eu.kanade.tachiyomi.ui.manga

import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastFilter
import androidx.compose.ui.util.fastMap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.core.preference.asState
import eu.kanade.core.util.addOrRemove
import eu.kanade.core.util.insertSeparators
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.chapter.interactor.GetAvailableScanlators
import eu.kanade.domain.chapter.interactor.SetReadStatus
import eu.kanade.domain.manga.interactor.GetExcludedScanlators
import eu.kanade.domain.manga.interactor.SetExcludedScanlators
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.chaptersFiltered
import eu.kanade.domain.manga.model.downloadedFilter
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.domain.track.interactor.AddTracks
import eu.kanade.domain.track.interactor.RefreshTracks
import eu.kanade.domain.track.interactor.TrackChapter
import eu.kanade.domain.track.model.AutoTrackState
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.presentation.manga.DownloadAction
import eu.kanade.presentation.manga.RelatedWorksKind
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.RelatedWork
import eu.kanade.tachiyomi.data.track.model.TitleSearchResult
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.getNameForMangaInfo
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.util.chapter.getNextUnread
import eu.kanade.tachiyomi.util.removeCovers
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import mihon.data.mangadex.MangaDex
import mihon.data.mangadex.MangaDexGroups
import mihon.data.mangadex.ScanGroup
import mihon.domain.chapter.interactor.FilterChaptersForDownload
import mihon.domain.manga.interactor.FindChapterVolumes
import mihon.domain.manga.interactor.FindMissingChapters
import mihon.domain.manga.interactor.FindRelatedWorks
import mihon.domain.manga.interactor.MergeIntoLibraryManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import mihon.domain.track.interactor.SearchAlternativeTitles
import mihon.feature.mangadex.FindMangaDexPage
import mihon.feature.scangroups.FavoriteScanGroups
import mihon.feature.scangroups.FindScanGroupWorks
import mihon.feature.scangroups.GroupWorks
import mihon.feature.scangroups.GroupWorksResult
import mihon.feature.scangroups.ScanlatorsError
import mihon.feature.scangroups.key
import mihon.feature.secretarea.SecretArea
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.preference.CheckboxState
import tachiyomi.core.common.preference.TriState
import tachiyomi.core.common.preference.mapAsCheckboxState
import tachiyomi.core.common.util.lang.SubscriberGate
import tachiyomi.core.common.util.lang.pausedWhileUnsubscribed
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.category.interactor.SetMangaCategories
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.chapter.interactor.SetMangaDefaultChapterFlags
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.model.NoChaptersException
import tachiyomi.domain.chapter.service.ChapterVolume
import tachiyomi.domain.chapter.service.calculateChapterGap
import tachiyomi.domain.chapter.service.getChapterSort
import tachiyomi.domain.chapter.service.missingChaptersCount
import tachiyomi.domain.chapter.service.missingChaptersFromLinked
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.GetDuplicateLibraryManga
import tachiyomi.domain.manga.interactor.GetLinkedManga
import tachiyomi.domain.manga.interactor.GetMangaWithChapters
import tachiyomi.domain.manga.interactor.SetLinkedManga
import tachiyomi.domain.manga.interactor.SetMangaChapterFlags
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaWithChapterCount
import tachiyomi.domain.manga.model.applyFilter
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.i18n.MR
import tachiyomi.source.local.isLocal
import kotlin.math.floor
import kotlin.time.Duration.Companion.seconds

@AssistedInject
class MangaViewModel(
    @Assisted private val mangaId: Long,
    @Assisted private val isFromSource: Boolean,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val context: Context,
    private val basePreferences: BasePreferences,
    private val sourcePreferences: SourcePreferences,
    private val libraryPreferences: LibraryPreferences,
    trackPreferences: TrackPreferences,
    readerPreferences: ReaderPreferences,
    private val trackerManager: TrackerManager,
    private val trackChapter: TrackChapter,
    private val downloadManager: DownloadManager,
    private val downloadCache: DownloadCache,
    private val getMangaAndChapters: GetMangaWithChapters,
    private val getLinkedManga: GetLinkedManga,
    private val setLinkedManga: SetLinkedManga,
    private val searchAlternativeTitles: SearchAlternativeTitles,
    private val findMissingChapters: FindMissingChapters,
    private val findChapterVolumes: FindChapterVolumes,
    private val findRelatedWorks: FindRelatedWorks,
    private val findScanGroupWorks: FindScanGroupWorks,
    private val favoriteScanGroups: FavoriteScanGroups,
    private val findMangaDexPage: FindMangaDexPage,
    private val mangaDex: MangaDex,
    private val mergeIntoLibraryManga: MergeIntoLibraryManga,
    private val getDuplicateLibraryManga: GetDuplicateLibraryManga,
    private val getAvailableScanlators: GetAvailableScanlators,
    private val getExcludedScanlators: GetExcludedScanlators,
    private val setExcludedScanlators: SetExcludedScanlators,
    private val setMangaChapterFlags: SetMangaChapterFlags,
    private val setMangaDefaultChapterFlags: SetMangaDefaultChapterFlags,
    private val setReadStatus: SetReadStatus,
    private val updateChapter: UpdateChapter,
    private val updateManga: UpdateManga,
    private val getCategories: GetCategories,
    private val secretArea: SecretArea,
    private val getTracks: GetTracks,
    private val addTracks: AddTracks,
    private val setMangaCategories: SetMangaCategories,
    private val filterChaptersForDownload: FilterChaptersForDownload,
    private val updateMangaFromRemote: UpdateMangaFromRemote,
    private val sourceManager: SourceManager,
    private val refreshTracks: RefreshTracks,
    private val coverCache: CoverCache,
) : ViewModel() {

    private val subscriberGate = SubscriberGate()

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long, isFromSource: Boolean): MangaViewModel
    }

    val snackbarHostState: SnackbarHostState = SnackbarHostState()

    private val successState: State.Success?
        get() = state.value as? State.Success

    val manga: Manga?
        get() = successState?.manga

    val source: Source?
        get() = successState?.source

    private val isFavorited: Boolean
        get() = manga?.favorite ?: false

    private val allChapters: List<ChapterList.Item>?
        get() = successState?.chapters

    private val filteredChapters: List<ChapterList.Item>?
        get() = successState?.processedChapters

    val chapterSwipeStartAction = libraryPreferences.swipeToEndAction.get()
    val chapterSwipeEndAction = libraryPreferences.swipeToStartAction.get()
    var autoTrackState = trackPreferences.autoUpdateTrackOnMarkRead.get()

    private val skipFiltered by readerPreferences.skipFiltered.asState(viewModelScope)

    val isUpdateIntervalEnabled =
        LibraryPreferences.MANGA_OUTSIDE_RELEASE_PERIOD in libraryPreferences.autoUpdateMangaRestrictions.get()

    private val selectedPositions: Array<Int> = arrayOf(-1, -1) // first and last selected index in list
    private val selectedChapterIds = MutableStateFlow(emptySet<Long>())

    private val dialog = MutableStateFlow<Dialog?>(null)

    private val _groupWorks = MutableStateFlow<GroupWorks?>(null)
    val groupWorks: StateFlow<GroupWorks?> = _groupWorks

    val favoriteScanGroupKeys = favoriteScanGroups.subscribe()
        .map { groups -> groups.mapTo(HashSet()) { it.key } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), emptySet())

    /** The enabled MangaDex source, which the WebView button offers to open the entry in. */
    val mangaDexSourceId: StateFlow<Long?> = flow { emit(findMangaDexPage.enabledSource()?.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val mangaDexPage: StateFlow<String?>
        field = MutableStateFlow<String?>(null)

    private val isRefreshingData = MutableStateFlow(false)

    private val chapterVolumes = MutableStateFlow(emptyMap<Double, Int>())

    private val downloadStates = MutableStateFlow(emptyMap<Long, Download.State>())

    // Progress ticks often, so only the download indicators that read it recompose instead of every tick rebuilding
    // the chapter list
    private val downloadProgress = mutableStateMapOf<Long, Int>()

    // A finished chapter leaves the queue, and its last status change can be lost with it, so its state is left to
    // the queried item once it's no longer queued
    private val queuedDownloadStates = combine(downloadStates, downloadManager.queueState) { states, queue ->
        val queuedChapterIds = queue.mapTo(HashSet()) { it.chapter.id }
        states.filterKeys { it in queuedChapterIds }
    }

    private val hideMissingChapters = libraryPreferences.hideMissingChapters.get()

    private var hasPromptedToAddBefore = false

    private val defaultChapterFlagsJob = viewModelScope.launch {
        val manga = getMangaAndChapters.awaitManga(mangaId)
        if (!manga.favorite) {
            setMangaDefaultChapterFlags.await(manga)
        }
    }

    private val linkedMangaAndChapters = getLinkedManga.subscribeIds(mangaId)
        .distinctUntilChanged()
        .flatMapLatest { linkedIds ->
            if (linkedIds.isEmpty()) {
                flowOf(emptyList())
            } else {
                val linkedFlows = linkedIds.map { linkedId ->
                    flow { emitAll(getMangaAndChapters.subscribe(linkedId, applyScanlatorFilter = true)) }
                }
                combine(linkedFlows) { it.toList() }
            }
        }
        .distinctUntilChanged()

    private val mangaAndChapters = combine(
        flow {
            // So an entry outside the library isn't shown with its old chapter settings first
            defaultChapterFlagsJob.join()
            emitAll(getMangaAndChapters.subscribe(mangaId, applyScanlatorFilter = true))
        }
            .distinctUntilChanged(),
        linkedMangaAndChapters,
        downloadCache.changes.pausedWhileUnsubscribed(),
        downloadManager.queueState.pausedWhileUnsubscribed(),
    ) { (manga, chapters), linked, _, _ ->
        val source = sourceManager.getOrStub(manga.source)
        val addedChapters = missingChaptersFromLinked(chapters, linked.map { (_, linkedChapters) -> linkedChapters })
        val linkedItems = linked.zip(addedChapters).flatMap { (linkedEntry, added) ->
            val linkedManga = linkedEntry.first
            val linkedSource = sourceManager.getOrStub(linkedManga.source)
            val otherLanguage = linkedSource.lang.takeIf {
                it != source.lang && it !in LANGUAGELESS_SOURCE_LANGS && source.lang !in LANGUAGELESS_SOURCE_LANGS
            }
            added.toChapterListItems(linkedManga, sourceName = linkedSource.name, language = otherLanguage)
        }
        MangaAndChapters(
            manga = manga,
            source = source,
            sourceName = source.getNameForMangaInfo(sourcePreferences),
            chapters = chapters.toChapterListItems(manga) + linkedItems,
            linkedManga = linked.map { (linkedManga, _) -> linkedManga },
        )
    }

    private val scanlators = combine(
        getAvailableScanlators.subscribe(mangaId).distinctUntilChanged(),
        getExcludedScanlators.subscribe(mangaId).distinctUntilChanged(),
        ::Pair,
    )

    private val trackers = flow { emit(sourceManager.getOrStub(getMangaAndChapters.awaitManga(mangaId).source)) }
        .flatMapLatest { source ->
            combine(
                getTracks.subscribe(mangaId).catch { logcat(LogPriority.ERROR, it) },
                trackerManager.loggedInTrackersFlow(),
            ) { mangaTracks, loggedInTrackers ->
                // Show only if the service supports this manga's source
                val supportedTrackers = loggedInTrackers.filter { (it as? EnhancedTracker)?.accept(source) ?: true }
                val supportedTrackerIds = supportedTrackers.map { it.id }.toHashSet()
                val supportedTrackerTracks = mangaTracks.filter { it.trackerId in supportedTrackerIds }
                supportedTrackerTracks.size to supportedTrackers.isNotEmpty()
            }
        }
        .distinctUntilChanged()
        .onStart { emit(0 to false) }

    val state: StateFlow<State> = combine(
        mangaAndChapters,
        scanlators,
        trackers,
        combine(selectedChapterIds, queuedDownloadStates.pausedWhileUnsubscribed(), chapterVolumes, ::Triple),
        combine(dialog, isRefreshingData, basePreferences.downloadedOnly.changes(), ::Triple),
    ) {
            mangaAndChapters,
            (availableScanlators, excludedScanlators),
            (trackingCount, hasLoggedInTrackers),
            (selectedIds, downloads, volumesByChapter),
            (dialog, isRefreshingData, downloadedOnly),
        ->
        State.Success(
            manga = mangaAndChapters.manga,
            source = mangaAndChapters.source,
            sourceName = mangaAndChapters.sourceName,
            linkedManga = mangaAndChapters.linkedManga,
            isFromSource = isFromSource,
            chapters = mangaAndChapters.chapters.map { item ->
                val downloadState = downloads[item.id]
                val selected = item.id in selectedIds
                if (downloadState == null && !selected) return@map item
                item.copy(
                    downloadState = downloadState ?: item.downloadState,
                    selected = selected,
                )
            },
            availableScanlators = availableScanlators,
            excludedScanlators = excludedScanlators,
            trackingCount = trackingCount,
            hasLoggedInTrackers = hasLoggedInTrackers,
            isRefreshingData = isRefreshingData,
            dialog = dialog,
            hideMissingChapters = hideMissingChapters,
            downloadedOnly = downloadedOnly,
            chapterVolumes = volumesByChapter,
        )
    }
        // Composition would otherwise build these on first read, on the main thread, for every new state
        .onEach {
            val _ = it.processedChapters
            val _ = it.chapterListItems
            val _ = it.isAnySelected
            val _ = it.selectedChapters
            val _ = it.hasUnreadChapters
            val _ = it.hasReadChapters
            val _ = it.missingChapterCount
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope + subscriberGate, subscriberGate.whileSubscribed(5.seconds), State.Loading)

    init {
        viewModelScope.launch(Dispatchers.Default) {
            downloadManager.statusFlow()
                .filter { isShownManga(it.manga.id) }
                .catch { logcat(LogPriority.ERROR, it) }
                .collect(::updateDownloadState)
        }
        viewModelScope.launch(Dispatchers.Default) {
            downloadManager.progressFlow()
                .filter { isShownManga(it.manga.id) }
                .catch { logcat(LogPriority.ERROR, it) }
                .collect { downloadProgress[it.chapter.id] = it.progress }
        }

        viewModelScope.launch {
            // The state loads the entry and its chapters anyway, so they aren't queried separately
            val loadedState = state.filterIsInstance<State.Success>().first()
            val manga = loadedState.manga
            val needRefreshInfo = !manga.initialized
            val needRefreshChapter = loadedState.chapters.isEmpty()

            // Fetch info-chapters when needed
            if (needRefreshInfo || needRefreshChapter) {
                isRefreshingData.value = true
                fetchAllFromSource(
                    manga = manga,
                    manualFetch = false,
                    updateDetails = needRefreshInfo,
                    updateChapters = needRefreshChapter,
                )
                isRefreshingData.value = false
            }
        }
        viewModelScope.launch { pullTrackerProgress() }
    }

    /** Marks as read what was read on other devices, which the trackers hear about. */
    private suspend fun pullTrackerProgress() {
        refreshTracks.await(mangaId).forEach { (tracker, e) ->
            logcat(LogPriority.WARN, e) { "Failed to refresh track data mangaId=$mangaId for service ${tracker?.id}" }
        }
    }

    fun fetchAllFromSource(manualFetch: Boolean = true) {
        viewModelScope.launch { pullTrackerProgress() }
        viewModelScope.launch {
            isRefreshingData.value = true
            fetchAllFromSource(
                manga = getMangaAndChapters.awaitManga(mangaId),
                manualFetch = manualFetch,
                updateDetails = true,
                updateChapters = true,
            )
            isRefreshingData.value = false
        }
    }

    private suspend fun fetchAllFromSource(
        manga: Manga,
        manualFetch: Boolean,
        updateDetails: Boolean,
        updateChapters: Boolean,
    ) {
        try {
            val update = updateMangaFromRemote(
                source = sourceManager.getOrStub(manga.source),
                manga = manga,
                updateDetails = updateDetails,
                updateChapters = updateChapters,
                manualFetch = manualFetch,
            )
                .getOrThrow()

            if (manualFetch) {
                downloadNewChapters(update.newChapters)
            }
        } catch (_: CancellationException) {
            // ignore
        } catch (e: Exception) {
            val message = if (e is NoChaptersException) {
                context.stringResource(MR.strings.no_chapters_error)
            } else {
                logcat(LogPriority.ERROR, e)
                with(context) { e.formattedMessage }
            }

            viewModelScope.launch {
                snackbarHostState.showSnackbar(message = message)
            }
        }
        // Also when the entry's own source fails, as its chapters may be elsewhere
        if (updateChapters) {
            fetchLinkedChapters(manualFetch)
        }
    }

    private suspend fun fetchLinkedChapters(manualFetch: Boolean) {
        getLinkedManga.await(mangaId).forEach { linkedManga ->
            updateMangaFromRemote(
                manga = linkedManga,
                updateChapters = true,
                manualFetch = manualFetch,
            )
                .onFailure { logcat(LogPriority.ERROR, it) { "Failed to update linked entry ${linkedManga.id}" } }
        }
    }

    private fun isShownManga(id: Long): Boolean {
        return id == mangaId || successState?.linkedManga?.any { it.id == id } == true
    }

    fun unlinkManga(linkedManga: Manga) {
        viewModelScope.launch {
            setLinkedManga.unlink(mangaId = mangaId, linkedMangaId = linkedManga.id)
        }
    }

    private var missingChaptersJob: Job? = null

    fun showRelatedWorks(kind: RelatedWorksKind) {
        val manga = successState?.manga ?: return
        loadRelatedWorks(kind) { findRelatedWorks.await(manga) }
    }

    /** Shows the works related to [series], chosen when the entry's own series wasn't certain. */
    fun showRelatedWorks(kind: RelatedWorksKind, series: RelatedWork) {
        loadRelatedWorks(kind) { FindRelatedWorks.Result.Found(findRelatedWorks.await(series)) }
    }

    private fun loadRelatedWorks(kind: RelatedWorksKind, load: suspend () -> FindRelatedWorks.Result) {
        dialog.value = Dialog.RelatedWorks(kind, RelatedWorksStep.Loading)
        viewModelScope.launch(Dispatchers.IO) {
            val step = try {
                when (val result = load()) {
                    is FindRelatedWorks.Result.Found -> {
                        val works = when (kind) {
                            RelatedWorksKind.SIMILAR -> result.related.similar
                            RelatedWorksKind.SAME_AUTHOR -> result.related.byAuthors
                        }
                        RelatedWorksStep.Works(works)
                    }
                    is FindRelatedWorks.Result.Unsure -> RelatedWorksStep.ChoosingSeries(result.candidates)
                }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
                RelatedWorksStep.Failed
            }
            // Unless the dialog was closed or replaced meanwhile
            dialog.update { current ->
                if (current is Dialog.RelatedWorks && current.kind == kind) current.copy(step = step) else current
            }
        }
    }

    fun showOtherSourcesDialog() {
        // Multi-language, local and missing sources have no one language to start with
        val mainLanguage = successState?.source?.lang?.takeUnless { it in LANGUAGELESS_SOURCE_LANGS }
        dialog.value = Dialog.OtherSources(mainLanguage = mainLanguage)
    }

    private fun updateOtherSourcesDialog(function: (Dialog.OtherSources) -> Dialog.OtherSources) {
        dialog.update { current -> if (current is Dialog.OtherSources) function(current) else current }
    }

    fun findMissingChapters(languages: FindMissingChapters.Languages) {
        val manga = successState?.manga ?: return
        val knownTitles = (dialog.value as? Dialog.OtherSources)?.titles
        missingChaptersJob?.cancel()
        missingChaptersJob = viewModelScope.launch(Dispatchers.IO) {
            updateOtherSourcesDialog { it.copy(languages = languages) }
            // A search in more languages goes on with the series already chosen
            if (knownTitles != null) {
                searchSourcesForMissingChapters(knownTitles)
                return@launch
            }
            updateOtherSourcesDialog { it.copy(step = OtherSourcesStep.LookingUpTitles, matches = emptyList()) }
            val series = searchAlternativeTitles(manga.title)
            if (series.isEmpty()) {
                searchSourcesForMissingChapters(listOf(manga.title))
            } else {
                updateOtherSourcesDialog { it.copy(step = OtherSourcesStep.ChoosingSeries(manga.title, series)) }
            }
        }
    }

    fun onMissingChaptersSeriesChosen(series: TitleSearchResult?) {
        val dialog = dialog.value as? Dialog.OtherSources ?: return
        val step = dialog.step as? OtherSourcesStep.ChoosingSeries ?: return
        val titles = if (series == null) {
            listOf(step.query)
        } else {
            SearchAlternativeTitles.titlesToSearch(step.query, series)
        }
        missingChaptersJob?.cancel()
        missingChaptersJob = viewModelScope.launch(Dispatchers.IO) {
            searchSourcesForMissingChapters(titles)
        }
    }

    private suspend fun searchSourcesForMissingChapters(titles: List<String>) {
        val state = successState ?: return
        val dialogState = dialog.value as? Dialog.OtherSources ?: return
        val knownNumbers = state.chapters
            .filter { it.chapter.isRecognizedNumber }
            .mapTo(HashSet()) { it.chapter.chapterNumber }
        val linkedSourceIds = (state.linkedManga + state.manga).map { it.source }
        val matchedSourceIds = dialogState.matches.map { it.source.id }
        val excludedSourceIds = (linkedSourceIds + matchedSourceIds).toSet()
        updateOtherSourcesDialog {
            it.copy(titles = titles, step = OtherSourcesStep.Searching(searched = 0, total = 0))
        }
        findMissingChapters.search(titles, knownNumbers, excludedSourceIds, dialogState.languages).collect { event ->
            when (event) {
                is FindMissingChapters.Event.Started -> updateOtherSourcesDialog {
                    it.copy(step = OtherSourcesStep.Searching(searched = 0, total = event.sourceCount))
                }
                is FindMissingChapters.Event.SourceDone -> updateOtherSourcesDialog { current ->
                    val step = current.step as? OtherSourcesStep.Searching ?: return@updateOtherSourcesDialog current
                    val matches = (current.matches + listOfNotNull(event.match))
                        .sortedByDescending { it.missingNumbers.size }
                    current.copy(step = step.copy(searched = step.searched + 1), matches = matches)
                }
            }
        }
        updateOtherSourcesDialog { it.copy(step = OtherSourcesStep.Done) }
    }

    fun linkMissingChaptersMatch(match: FindMissingChapters.Match) {
        viewModelScope.launch {
            setLinkedManga.link(mangaId = mangaId, linkedMangaId = match.manga.id)
            removeLinkedFromMatches(listOf(match))
        }
    }

    /** Links every match that still adds chapters, those with the most first so they take precedence. */
    fun linkAllMissingChaptersMatches() {
        val matches = (dialog.value as? Dialog.OtherSources)?.matches ?: return
        viewModelScope.launch {
            val coveredNumbers = HashSet<Double>()
            val linkedMatches = mutableListOf<FindMissingChapters.Match>()
            matches.sortedByDescending { it.missingNumbers.size }.forEach { match ->
                if (coveredNumbers.containsAll(match.missingNumbers)) return@forEach
                setLinkedManga.link(mangaId = mangaId, linkedMangaId = match.manga.id)
                coveredNumbers += match.missingNumbers
                linkedMatches += match
            }
            removeLinkedFromMatches(linkedMatches)
        }
    }

    // What linked entries add is no longer missing for the other matches
    private fun removeLinkedFromMatches(linkedMatches: List<FindMissingChapters.Match>) {
        val linkedIds = linkedMatches.mapTo(HashSet()) { it.manga.id }
        val addedNumbers = linkedMatches.flatMapTo(HashSet()) { it.missingNumbers }
        updateOtherSourcesDialog { current ->
            val remaining = current.matches
                .filter { it.manga.id !in linkedIds }
                .map { it.copy(missingNumbers = it.missingNumbers - addedNumbers) }
                .filter { it.missingNumbers.isNotEmpty() }
            current.copy(matches = remaining)
        }
    }

    // Manga info - start

    fun toggleFavorite() {
        toggleFavorite(
            onRemoved = {
                viewModelScope.launch {
                    if (!hasDownloads()) return@launch
                    val result = snackbarHostState.showSnackbar(
                        message = context.stringResource(MR.strings.delete_downloads_for_manga),
                        actionLabel = context.stringResource(MR.strings.action_delete),
                        withDismissAction = true,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        deleteDownloads()
                    }
                }
            },
        )
    }

    /**
     * Update favorite status of manga, (removes / adds) manga (to / from) library.
     */
    fun toggleFavorite(
        onRemoved: () -> Unit,
        checkDuplicate: Boolean = true,
    ) {
        val state = successState ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val manga = state.manga

            if (isFavorited) {
                // Remove from library
                if (updateManga.awaitUpdateFavorite(manga.id, false)) {
                    manga.removeCovers(coverCache)
                    onRemoved()
                }
            } else {
                // Add to library
                // First, check if duplicate exists if callback is provided
                if (checkDuplicate) {
                    val duplicates = getDuplicateLibraryManga(manga)

                    if (duplicates.isNotEmpty()) {
                        dialog.value = Dialog.DuplicateManga(manga, duplicates)
                        return@launch
                    }
                }

                // Now check if user previously set categories, when available
                val categories = getCategories()
                val defaultCategoryId = libraryPreferences.defaultCategory.get().toLong()
                val defaultCategory = categories.find { it.id == defaultCategoryId }
                when {
                    // Default category set
                    defaultCategory != null -> {
                        val result = updateManga.awaitUpdateFavorite(manga.id, true)
                        if (!result) return@launch
                        moveMangaToCategory(defaultCategory)
                    }

                    // Automatic 'Default' or no categories
                    defaultCategoryId == 0L || categories.isEmpty() -> {
                        val result = updateManga.awaitUpdateFavorite(manga.id, true)
                        if (!result) return@launch
                        moveMangaToCategory(null)
                    }

                    // Choose a category
                    else -> showChangeCategoryDialog()
                }

                // Finally match with enhanced tracking when available
                appScope.launch { addTracks.bindEnhancedTrackers(manga, state.source) }
            }
        }
    }

    fun showRemoveFromLibraryDialog() {
        if (successState?.manga?.favorite == true) dialog.value = Dialog.RemoveFromLibrary
    }

    fun showChangeCategoryDialog() {
        val manga = successState?.manga ?: return
        viewModelScope.launch {
            val categories = getCategories()
            val selection = getMangaCategoryIds(manga)
            dialog.value = Dialog.ChangeCategory(
                manga = manga,
                initialSelection = categories.mapAsCheckboxState { it.id in selection },
            )
        }
    }

    fun showSetFetchIntervalDialog() {
        val manga = successState?.manga ?: return
        dialog.value = Dialog.SetFetchInterval(manga)
    }

    fun setFetchInterval(manga: Manga, interval: Int) {
        viewModelScope.launch {
            updateManga.awaitUpdateFetchInterval(
                // Custom intervals are negative
                manga.copy(fetchInterval = -interval),
            )
        }
    }

    /**
     * Returns true if the manga has any downloads.
     */
    private fun hasDownloads(): Boolean {
        val manga = successState?.manga ?: return false
        return downloadManager.getDownloadCount(manga) > 0
    }

    /**
     * Deletes all the downloads for the manga.
     */
    private fun deleteDownloads() {
        val state = successState ?: return
        appScope.launch { downloadManager.deleteManga(state.manga, state.source) }
    }

    /**
     * Get user categories.
     *
     * @return List of categories, not including the default category
     */
    suspend fun getCategories(): List<Category> {
        return secretArea.withoutHiddenCategories(getCategories.await()).filterNot { it.isSystemCategory }
    }

    /**
     * Gets the category id's the manga is in, if the manga is not in a category, returns the default id.
     *
     * @param manga the manga to get categories from.
     * @return Array of category ids the manga is in, if none returns default id
     */
    private suspend fun getMangaCategoryIds(manga: Manga): List<Long> {
        return getCategories.await(manga.id)
            .map { it.id }
    }

    fun moveMangaToCategoriesAndAddToLibrary(manga: Manga, categories: List<Long>) {
        moveMangaToCategory(categories)
        if (manga.favorite) return

        viewModelScope.launch {
            updateManga.awaitUpdateFavorite(manga.id, true)
        }
    }

    /**
     * Move the given manga to categories.
     *
     * @param categories the selected categories.
     */
    private fun moveMangaToCategories(categories: List<Category>) {
        val categoryIds = categories.map { it.id }
        moveMangaToCategory(categoryIds)
    }

    private fun moveMangaToCategory(categoryIds: List<Long>) {
        viewModelScope.launch {
            setMangaCategories.await(mangaId, categoryIds)
        }
    }

    /**
     * Move the given manga to the category.
     *
     * @param category the selected category, or null for default category.
     */
    private fun moveMangaToCategory(category: Category?) {
        moveMangaToCategories(listOfNotNull(category))
    }

    // Manga info - end

    // Chapters list - start

    private fun updateDownloadState(download: Download) {
        val chapterId = download.chapter.id
        downloadStates.update {
            // Terminal states are derived by the queried item itself, so drop the override instead
            // of letting it outlive reality, e.g. showing a since deleted chapter as downloaded.
            if (download.status == Download.State.NOT_DOWNLOADED || download.status == Download.State.DOWNLOADED) {
                it - chapterId
            } else {
                it + (chapterId to download.status)
            }
        }
        if (download.status == Download.State.DOWNLOADING) {
            downloadProgress[chapterId] = download.progress
        } else {
            downloadProgress.remove(chapterId)
        }
    }

    fun getDownloadProgress(chapterId: Long): Int {
        return downloadProgress[chapterId] ?: 0
    }

    private fun List<Chapter>.toChapterListItems(
        manga: Manga,
        sourceName: String? = null,
        language: String? = null,
    ): List<ChapterList.Item> {
        val isLocal = manga.isLocal()
        val queuedDownloads = if (isLocal) emptyMap() else downloadManager.getQueuedDownloadsByChapterId()
        val downloadedChapterIds = if (isLocal) emptySet() else downloadManager.getDownloadedChapterIds(this, manga)
        return map { chapter ->
            val activeDownload = queuedDownloads[chapter.id]
            val downloaded = isLocal || chapter.id in downloadedChapterIds
            val downloadState = when {
                activeDownload != null -> activeDownload.status
                downloaded -> Download.State.DOWNLOADED
                else -> Download.State.NOT_DOWNLOADED
            }

            ChapterList.Item(
                chapter = chapter,
                downloadState = downloadState,
                sourceName = sourceName,
                language = language,
            )
        }
    }

    /**
     * @throws IllegalStateException if the swipe action is [LibraryPreferences.ChapterSwipeAction.Disabled]
     */
    fun chapterSwipe(chapterItem: ChapterList.Item, swipeAction: LibraryPreferences.ChapterSwipeAction) {
        viewModelScope.launch {
            executeChapterSwipeAction(chapterItem, swipeAction)
        }
    }

    /**
     * @throws IllegalStateException if the swipe action is [LibraryPreferences.ChapterSwipeAction.Disabled]
     */
    private fun executeChapterSwipeAction(
        chapterItem: ChapterList.Item,
        swipeAction: LibraryPreferences.ChapterSwipeAction,
    ) {
        val chapter = chapterItem.chapter
        when (swipeAction) {
            LibraryPreferences.ChapterSwipeAction.ToggleRead -> {
                markChaptersRead(listOf(chapter), !chapter.read)
            }
            LibraryPreferences.ChapterSwipeAction.ToggleBookmark -> {
                bookmarkChapters(listOf(chapter), !chapter.bookmark)
            }
            LibraryPreferences.ChapterSwipeAction.Download -> {
                val downloadAction: ChapterDownloadAction = when (chapterItem.downloadState) {
                    Download.State.ERROR,
                    Download.State.NOT_DOWNLOADED,
                    -> ChapterDownloadAction.START_NOW
                    Download.State.QUEUE,
                    Download.State.DOWNLOADING,
                    -> ChapterDownloadAction.CANCEL
                    Download.State.DOWNLOADED -> ChapterDownloadAction.DELETE
                }
                runChapterDownloadActions(
                    items = listOf(chapterItem),
                    action = downloadAction,
                )
            }
            LibraryPreferences.ChapterSwipeAction.Disabled -> throw IllegalStateException()
        }
    }

    /**
     * Returns the next unread chapter or null if everything is read.
     */
    fun getNextUnreadChapter(): Chapter? {
        val successState = successState ?: return null
        return successState.chapters.getNextUnread(successState.manga, successState.downloadedOnly)
    }

    private fun getUnreadChapters(): List<Chapter> {
        val chapterItems = if (skipFiltered) filteredChapters.orEmpty() else allChapters.orEmpty()
        return chapterItems
            .filter { (chapter, dlStatus) -> !chapter.read && dlStatus == Download.State.NOT_DOWNLOADED }
            .map { it.chapter }
    }

    private fun getUnreadChaptersSorted(): List<Chapter> {
        val manga = successState?.manga ?: return emptyList()
        val chaptersSorted = getUnreadChapters().sortedWith(getChapterSort(manga))
        return if (manga.sortDescending()) chaptersSorted.reversed() else chaptersSorted
    }

    private fun getBookmarkedChapters(): List<Chapter> {
        val chapterItems = if (skipFiltered) filteredChapters.orEmpty() else allChapters.orEmpty()
        return chapterItems
            .filter { (chapter, dlStatus) -> chapter.bookmark && dlStatus == Download.State.NOT_DOWNLOADED }
            .map { it.chapter }
    }

    private fun startDownload(
        chapters: List<Chapter>,
        startNow: Boolean,
    ) {
        if (successState == null) return
        val startNowId = if (startNow) chapters.singleOrNull()?.id ?: return else null

        viewModelScope.launch {
            // The queueing outlives the screen, the add to library prompt doesn't
            appScope.launch {
                if (startNowId != null) {
                    downloadManager.startDownloadNow(startNowId)
                } else {
                    downloadChapters(chapters)
                }
            }.join()
            if (startNowId == null) toggleAllSelection(false)

            if (!isFavorited && !hasPromptedToAddBefore) {
                hasPromptedToAddBefore = true
                val result = snackbarHostState.showSnackbar(
                    message = context.stringResource(MR.strings.snack_add_to_library),
                    actionLabel = context.stringResource(MR.strings.action_add),
                    withDismissAction = true,
                )
                if (result == SnackbarResult.ActionPerformed && !isFavorited) {
                    toggleFavorite()
                }
            }
        }
    }

    fun runChapterDownloadActions(
        items: List<ChapterList.Item>,
        action: ChapterDownloadAction,
    ) {
        when (action) {
            ChapterDownloadAction.START -> {
                startDownload(items.map { it.chapter }, false)
                if (items.any { it.downloadState == Download.State.ERROR }) {
                    downloadManager.startDownloads()
                }
            }
            ChapterDownloadAction.START_NOW -> {
                val chapter = items.singleOrNull()?.chapter ?: return
                startDownload(listOf(chapter), true)
            }
            ChapterDownloadAction.CANCEL -> {
                val chapterId = items.singleOrNull()?.id ?: return
                cancelDownload(chapterId)
            }
            ChapterDownloadAction.DELETE -> {
                deleteChapters(items.map { it.chapter })
            }
        }
    }

    fun runDownloadAction(action: DownloadAction) {
        val chaptersToDownload = when (action) {
            DownloadAction.NEXT_1_CHAPTER -> getUnreadChaptersSorted().take(1)
            DownloadAction.NEXT_5_CHAPTERS -> getUnreadChaptersSorted().take(5)
            DownloadAction.NEXT_10_CHAPTERS -> getUnreadChaptersSorted().take(10)
            DownloadAction.NEXT_25_CHAPTERS -> getUnreadChaptersSorted().take(25)
            DownloadAction.UNREAD_CHAPTERS -> getUnreadChapters()
            DownloadAction.BOOKMARKED_CHAPTERS -> getBookmarkedChapters()
        }
        if (chaptersToDownload.isNotEmpty()) {
            startDownload(chaptersToDownload, false)
        }
    }

    private fun cancelDownload(chapterId: Long) {
        val activeDownload = downloadManager.getQueuedDownloadOrNull(chapterId) ?: return
        viewModelScope.launch {
            downloadManager.cancelQueuedDownloads(listOf(activeDownload))
            updateDownloadState(activeDownload.apply { status = Download.State.NOT_DOWNLOADED })
        }
    }

    fun markPreviousChapterRead(pointer: Chapter) {
        val manga = successState?.manga ?: return
        val chapters = filteredChapters.orEmpty().map { it.chapter }
        val prevChapters = if (manga.sortDescending()) chapters.asReversed() else chapters
        val pointerPos = prevChapters.indexOf(pointer)
        if (pointerPos != -1) markChaptersRead(prevChapters.take(pointerPos), true)
    }

    /**
     * Mark the selected chapter list as read/unread.
     * @param chapters the list of selected chapters.
     * @param read whether to mark chapters as read or unread.
     */
    fun markChaptersRead(chapters: List<Chapter>, read: Boolean) {
        toggleAllSelection(false)
        if (chapters.isEmpty()) return
        viewModelScope.launch {
            // The read state is written even if the screen closes, the tracking prompt isn't
            appScope.launch {
                val _ = setReadStatus.await(
                    read = read,
                    chapters = chapters.toTypedArray(),
                )
            }.join()

            if (successState?.hasLoggedInTrackers == false || autoTrackState == AutoTrackState.NEVER) {
                return@launch
            }
            if (!read) {
                offerTrackerDecrease()
                return@launch
            }

            refreshTrackers()

            val tracks = getTracks.await(mangaId)
            val maxChapterNumber = chapters.maxOf { it.chapterNumber }
            val shouldPromptTrackingUpdate = tracks.any { track -> maxChapterNumber > track.lastChapterRead }

            if (!shouldPromptTrackingUpdate) return@launch
            if (autoTrackState == AutoTrackState.ALWAYS) {
                trackChapter.await(context, mangaId, maxChapterNumber)
                context.toast(context.stringResource(MR.strings.trackers_updated_summary, maxChapterNumber.toInt()))
                return@launch
            }

            val result = snackbarHostState.showSnackbar(
                message = context.stringResource(MR.strings.confirm_tracker_update, maxChapterNumber.toInt()),
                actionLabel = context.stringResource(MR.strings.action_ok),
                duration = SnackbarDuration.Short,
                withDismissAction = true,
            )

            if (result == SnackbarResult.ActionPerformed) {
                trackChapter.await(context, mangaId, maxChapterNumber)
            }
        }
    }

    /** Trackers never go back on their own, since chapters are often marked unread only to read them again. */
    private suspend fun offerTrackerDecrease() {
        val progress = trackChapter.readProgress(mangaId)
        if (getTracks.await(mangaId).none { progress < it.lastChapterRead }) return

        val result = snackbarHostState.showSnackbar(
            message = context.stringResource(MR.strings.confirm_tracker_update, progress.toInt()),
            actionLabel = context.stringResource(MR.strings.action_ok),
            duration = SnackbarDuration.Long,
            withDismissAction = true,
        )
        if (result == SnackbarResult.ActionPerformed) {
            trackChapter.await(context, mangaId, progress, allowDecrease = true)
            context.toast(context.stringResource(MR.strings.trackers_updated_summary, progress.toInt()))
        }
    }

    private suspend fun refreshTrackers() {
        refreshTracks.await(mangaId)
            .filter { it.first != null }
            .forEach { (track, e) ->
                logcat(LogPriority.ERROR, e) {
                    "Failed to refresh track data mangaId=$mangaId for service ${track!!.id}"
                }
                withContext(Dispatchers.Main) {
                    context.toast(
                        context.stringResource(
                            MR.strings.track_error,
                            track!!.name,
                            e.message ?: "",
                        ),
                    )
                }
            }
    }

    /**
     * Downloads the given list of chapters with the manager.
     * @param chapters the list of chapters to download.
     */
    private suspend fun downloadChapters(chapters: List<Chapter>) {
        val state = successState ?: return
        chapters.groupBy { it.mangaId }.forEach { (chapterMangaId, mangaChapters) ->
            val chapterManga = state.getManga(chapterMangaId) ?: return@forEach
            downloadManager.downloadChapters(chapterManga, mangaChapters)
        }
    }

    /**
     * Bookmarks the given list of chapters.
     * @param chapters the list of chapters to bookmark.
     */
    fun bookmarkChapters(chapters: List<Chapter>, bookmarked: Boolean) {
        viewModelScope.launch {
            chapters
                .filterNot { it.bookmark == bookmarked }
                .map { ChapterUpdate(it.id) { bookmark = bookmarked } }
                .let { updateChapter.awaitAll(it) }
        }
        toggleAllSelection(false)
    }

    /**
     * Deletes the given list of chapter.
     *
     * @param chapters the list of chapters to delete.
     */
    fun deleteChapters(chapters: List<Chapter>) {
        val state = successState ?: return
        // Outlives the screen, which the delete dialog usually closes along with
        appScope.launch {
            chapters.groupBy { it.mangaId }.forEach { (chapterMangaId, mangaChapters) ->
                val chapterManga = state.getManga(chapterMangaId) ?: return@forEach
                try {
                    downloadManager.deleteChapters(
                        mangaChapters,
                        chapterManga,
                        sourceManager.getOrStub(chapterManga.source),
                    )
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e)
                }
            }
        }
    }

    private fun downloadNewChapters(chapters: List<Chapter>) {
        appScope.launch {
            val manga = successState?.manga ?: return@launch
            val chaptersToDownload = filterChaptersForDownload.await(manga, chapters)

            if (chaptersToDownload.isNotEmpty()) {
                downloadChapters(chaptersToDownload)
            }
        }
    }

    /**
     * Sets the read filter and requests an UI update.
     * @param state whether to display only unread chapters or all chapters.
     */
    fun setUnreadFilter(state: TriState) {
        val manga = successState?.manga ?: return

        val flag = when (state) {
            TriState.DISABLED -> Manga.SHOW_ALL
            TriState.ENABLED_IS -> Manga.CHAPTER_SHOW_UNREAD
            TriState.ENABLED_NOT -> Manga.CHAPTER_SHOW_READ
        }
        appScope.launch {
            setMangaChapterFlags.awaitSetUnreadFilter(manga, flag)
        }
    }

    /**
     * Sets the download filter and requests an UI update.
     * @param state whether to display only downloaded chapters or all chapters.
     */
    fun setDownloadedFilter(state: TriState) {
        val manga = successState?.manga ?: return

        val flag = when (state) {
            TriState.DISABLED -> Manga.SHOW_ALL
            TriState.ENABLED_IS -> Manga.CHAPTER_SHOW_DOWNLOADED
            TriState.ENABLED_NOT -> Manga.CHAPTER_SHOW_NOT_DOWNLOADED
        }

        appScope.launch {
            setMangaChapterFlags.awaitSetDownloadedFilter(manga, flag)
        }
    }

    /**
     * Sets the bookmark filter and requests an UI update.
     * @param state whether to display only bookmarked chapters or all chapters.
     */
    fun setBookmarkedFilter(state: TriState) {
        val manga = successState?.manga ?: return

        val flag = when (state) {
            TriState.DISABLED -> Manga.SHOW_ALL
            TriState.ENABLED_IS -> Manga.CHAPTER_SHOW_BOOKMARKED
            TriState.ENABLED_NOT -> Manga.CHAPTER_SHOW_NOT_BOOKMARKED
        }

        appScope.launch {
            setMangaChapterFlags.awaitSetBookmarkFilter(manga, flag)
        }
    }

    /**
     * Sets the active display mode.
     * @param mode the mode to set.
     */
    fun setDisplayMode(mode: Long) {
        val manga = successState?.manga ?: return

        appScope.launch {
            setMangaChapterFlags.awaitSetDisplayMode(manga, mode)
        }
    }

    /**
     * Sets the sorting method and requests an UI update.
     * @param sort the sorting mode.
     */
    fun setSorting(sort: Long) {
        val manga = successState?.manga ?: return

        appScope.launch {
            setMangaChapterFlags.awaitSetSortingModeOrFlipOrder(manga, sort)
        }
    }

    fun toggleOrganized() {
        val state = successState ?: return

        appScope.launch {
            setMangaChapterFlags.awaitSetOrganized(state.manga, organized = !state.isOrganized)
        }
    }

    fun loadChapterVolumes() {
        val state = successState?.takeIf { it.isOrganized } ?: return
        // Linked entries are often listed under the series' name in other languages
        val titles = (listOf(state.manga) + state.linkedManga).map { it.title }.distinct()

        viewModelScope.launch(Dispatchers.IO) {
            chapterVolumes.value = findChapterVolumes.await(titles)
        }
    }

    fun setCurrentSettingsAsDefault(applyToExisting: Boolean) {
        val manga = successState?.manga ?: return
        viewModelScope.launch {
            appScope.launch {
                libraryPreferences.setChapterSettingsDefault(manga)
                if (applyToExisting) {
                    setMangaDefaultChapterFlags.awaitAll()
                }
            }.join()
            snackbarHostState.showSnackbar(message = context.stringResource(MR.strings.chapter_settings_updated))
        }
    }

    fun resetToDefaultSettings() {
        val manga = successState?.manga ?: return
        viewModelScope.launch {
            setMangaDefaultChapterFlags.await(manga)
        }
    }

    fun toggleSelection(
        item: ChapterList.Item,
        selected: Boolean,
        fromLongPress: Boolean = false,
    ) {
        val chapters = successState?.processedChapters ?: return
        val selectedIndex = chapters.indexOfFirst { it.id == item.chapter.id }
        if (selectedIndex < 0) return

        // Read from the ids, as the state catches up with a selection only after it's been made
        val selectedIds = HashSet(selectedChapterIds.value)
        if ((item.id in selectedIds) == selected) return

        val firstSelection = chapters.none { it.id in selectedIds }
        selectedIds.addOrRemove(item.id, selected)

        if (selected && fromLongPress) {
            if (firstSelection) {
                selectedPositions[0] = selectedIndex
                selectedPositions[1] = selectedIndex
            } else {
                // Try to select the items in-between when possible
                val range: IntRange
                if (selectedIndex < selectedPositions[0]) {
                    range = selectedIndex + 1..<selectedPositions[0]
                    selectedPositions[0] = selectedIndex
                } else if (selectedIndex > selectedPositions[1]) {
                    range = (selectedPositions[1] + 1)..<selectedIndex
                    selectedPositions[1] = selectedIndex
                } else {
                    // Just select itself
                    range = IntRange.EMPTY
                }

                range.forEach { selectedIds.add(chapters[it].id) }
            }
        } else if (!fromLongPress) {
            if (!selected) {
                if (selectedIndex == selectedPositions[0]) {
                    selectedPositions[0] = chapters.indexOfFirst { it.id in selectedIds }
                } else if (selectedIndex == selectedPositions[1]) {
                    selectedPositions[1] = chapters.indexOfLast { it.id in selectedIds }
                }
            } else {
                if (selectedIndex < selectedPositions[0]) {
                    selectedPositions[0] = selectedIndex
                } else if (selectedIndex > selectedPositions[1]) {
                    selectedPositions[1] = selectedIndex
                }
            }
        }
        selectedChapterIds.value = selectedIds
    }

    fun toggleAllSelection(selected: Boolean) {
        selectedChapterIds.value = if (selected) allChapters.orEmpty().mapTo(HashSet()) { it.id } else emptySet()
        selectedPositions[0] = -1
        selectedPositions[1] = -1
    }

    fun invertSelection() {
        val selectedIds = selectedChapterIds.value
        selectedChapterIds.value = allChapters.orEmpty().filterNot { it.id in selectedIds }.mapTo(HashSet()) { it.id }
        selectedPositions[0] = -1
        selectedPositions[1] = -1
    }

    // Chapters list - end

    sealed interface Dialog {
        data class ChangeCategory(
            val manga: Manga,
            val initialSelection: List<CheckboxState<Category>>,
        ) : Dialog
        data class DeleteChapters(val chapters: List<Chapter>) : Dialog
        data class DuplicateManga(val manga: Manga, val duplicates: List<MangaWithChapterCount>) : Dialog
        data class Migrate(val target: Manga, val current: Manga) : Dialog
        data class SetFetchInterval(val manga: Manga) : Dialog
        data object RemoveFromLibrary : Dialog
        data object SettingsSheet : Dialog
        data object FullCover : Dialog
        data class RelatedWorks(val kind: RelatedWorksKind, val step: RelatedWorksStep) : Dialog
        data class Scanlators(val step: ScanlatorsStep) : Dialog
        data class OpenWebPage(val findingMangaDexPage: Boolean = false) : Dialog
        data class OtherSources(
            val mainLanguage: String? = null,
            val step: OtherSourcesStep = OtherSourcesStep.Idle,
            val matches: List<FindMissingChapters.Match> = emptyList(),
            val languages: FindMissingChapters.Languages = FindMissingChapters.Languages.All,
            /** The names of the series searched for, once known. */
            val titles: List<String>? = null,
        ) : Dialog
    }

    fun dismissDialog() {
        missingChaptersJob?.cancel()
        scanlatorsJob?.cancel()
        mangaDexPageJob?.cancel()
        dialog.value = null
    }

    fun showOpenWebPage() {
        dialog.value = Dialog.OpenWebPage()
    }

    private var mangaDexPageJob: Job? = null

    fun openInMangaDex() {
        val current = successState ?: return
        mangaDexPageJob?.cancel()
        dialog.value = Dialog.OpenWebPage(findingMangaDexPage = true)
        mangaDexPageJob = viewModelScope.launch(Dispatchers.IO) {
            val pageUrl = try {
                findMangaDexPage.await(current.manga, current.linkedManga)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Couldn't find ${current.manga.title} on MangaDex" }
                dialog.update { if (it is Dialog.OpenWebPage) null else it }
                snackbarHostState.showSnackbar(context.stringResource(MR.strings.mangadex_page_failed))
                return@launch
            }
            dialog.update { if (it is Dialog.OpenWebPage) null else it }
            if (pageUrl != null) {
                mangaDexPage.value = pageUrl
            } else {
                snackbarHostState.showSnackbar(context.stringResource(MR.strings.mangadex_page_not_found))
            }
        }
    }

    fun consumeMangaDexPage() {
        mangaDexPage.value = null
    }

    fun showDeleteChapterDialog(chapters: List<Chapter>) {
        dialog.value = Dialog.DeleteChapters(chapters)
    }

    fun showSettingsDialog() {
        dialog.value = Dialog.SettingsSheet
    }

    fun showCoverDialog() {
        dialog.value = Dialog.FullCover
    }

    /** Fills in the missing chapters of [libraryManga], an entry of the same series, from [manga]. */
    fun mergeIntoLibraryManga(manga: Manga, libraryManga: Manga) {
        // Outlives the screen, which may close right after
        appScope.launch {
            mergeIntoLibraryManga(libraryManga = libraryManga, manga = manga)
        }
    }

    fun showMigrateDialog(duplicate: Manga) {
        val manga = successState?.manga ?: return
        dialog.value = Dialog.Migrate(target = manga, current = duplicate)
    }

    fun setExcludedScanlators(excludedScanlators: Set<String>) {
        viewModelScope.launch {
            setExcludedScanlators.await(mangaId, excludedScanlators)
        }
    }

    private var scanlatorsJob: Job? = null

    fun showScanlators() {
        val current = successState ?: return
        scanlatorsJob?.cancel()
        dialog.value = Dialog.Scanlators(ScanlatorsStep.Loading)
        scanlatorsJob = viewModelScope.launch(Dispatchers.IO) {
            val seriesId = current.manga.url
                .takeIf { current.source.name == MangaDex.SOURCE_NAME }
                ?.let(MangaDexGroups::seriesId)
            var feedFailed = false
            val feedGroups = seriesId?.let { id ->
                try {
                    mangaDex.seriesGroups(id, MangaDexGroups.feedLanguage(current.source.lang))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.WARN, e) { "Couldn't get the scanlators of ${current.manga.title}" }
                    feedFailed = true
                    null
                }
            }
            val groups = feedGroups?.takeIf { it.isNotEmpty() }
                ?.map { ScanGroup(it.name, it.id) }
                ?: MangaDexGroups.fromScanlators(current.chapters.map { it.chapter.scanlator })
            val step = when {
                groups.isNotEmpty() -> ScanlatorsStep.Groups(groups)
                feedFailed -> ScanlatorsStep.Failed(ScanlatorsError.LOAD_FAILED)
                else -> ScanlatorsStep.Empty
            }
            updateScanlatorsStep(step)
        }
    }

    fun openScanlatorGroup(group: ScanGroup) {
        val current = successState ?: return
        scanlatorsJob?.cancel()
        dialog.value = Dialog.Scanlators(ScanlatorsStep.Resolving(group))
        scanlatorsJob = viewModelScope.launch(Dispatchers.IO) {
            when (val result = findScanGroupWorks.await(group, current.source)) {
                is GroupWorksResult.Failed -> updateScanlatorsStep(ScanlatorsStep.Failed(result.reason))
                is GroupWorksResult.Found -> {
                    dialog.update { if (it is Dialog.Scanlators) null else it }
                    _groupWorks.value = result.works
                }
            }
        }
    }

    fun toggleFavoriteScanGroup(group: ScanGroup) {
        favoriteScanGroups.toggle(group)
    }

    fun consumeGroupWorks() {
        _groupWorks.value = null
    }

    private fun updateScanlatorsStep(step: ScanlatorsStep) {
        dialog.update { if (it is Dialog.Scanlators) Dialog.Scanlators(step) else it }
    }

    private data class MangaAndChapters(
        val manga: Manga,
        val source: Source,
        val sourceName: String,
        val chapters: List<ChapterList.Item>,
        val linkedManga: List<Manga>,
    )

    sealed interface RelatedWorksStep {
        data object Loading : RelatedWorksStep
        data class ChoosingSeries(val candidates: List<RelatedWork>) : RelatedWorksStep
        data class Works(val works: List<RelatedWork>) : RelatedWorksStep
        data object Failed : RelatedWorksStep
    }

    sealed interface OtherSourcesStep {
        data object Idle : OtherSourcesStep
        data object LookingUpTitles : OtherSourcesStep
        data class ChoosingSeries(val query: String, val series: List<TitleSearchResult>) : OtherSourcesStep
        data class Searching(val searched: Int, val total: Int) : OtherSourcesStep
        data object Done : OtherSourcesStep
    }

    sealed interface ScanlatorsStep {
        data object Loading : ScanlatorsStep
        data class Groups(val groups: List<ScanGroup>) : ScanlatorsStep
        data class Resolving(val group: ScanGroup) : ScanlatorsStep
        data object Empty : ScanlatorsStep
        data class Failed(val reason: ScanlatorsError) : ScanlatorsStep
    }

    sealed interface State {
        @Immutable
        data object Loading : State

        @Immutable
        data class Success(
            val manga: Manga,
            val source: Source,
            val sourceName: String,
            /** The same series in other sources, filling in the chapters this entry lacks. */
            val linkedManga: List<Manga> = emptyList(),
            val isFromSource: Boolean,
            val chapters: List<ChapterList.Item>,
            val availableScanlators: Set<String>,
            val excludedScanlators: Set<String>,
            val trackingCount: Int = 0,
            val hasLoggedInTrackers: Boolean = false,
            val isRefreshingData: Boolean = false,
            val dialog: Dialog? = null,
            val hideMissingChapters: Boolean = false,
            val downloadedOnly: Boolean = false,
            /** The volume of each chapter number on MangaDex, trusted over chapter names since sources differ. */
            val chapterVolumes: Map<Double, Int> = emptyMap(),
        ) : State {
            val processedChapters by lazy {
                chapters.applyFilters(manga).toList()
            }

            fun getManga(id: Long): Manga? {
                return if (id == manga.id) manga else linkedManga.find { it.id == id }
            }

            val isAnySelected by lazy {
                chapters.fastAny { it.selected }
            }

            val selectedChapters by lazy {
                processedChapters.fastFilter { it.selected }
            }

            val hasUnreadChapters by lazy {
                processedChapters.fastAny { !it.chapter.read }
            }

            val hasReadChapters by lazy {
                chapters.fastAny { it.chapter.read }
            }

            val missingChapterCount by lazy {
                if (hideMissingChapters) return@lazy 0
                processedChapters.fastMap { it.chapter.chapterNumber }.missingChaptersCount()
            }

            /** Whether chapters are ordered and named by number, which also splits them by volume. */
            val isOrganized: Boolean
                get() = manga.sorting == Manga.CHAPTER_SORTING_NUMBER &&
                    manga.displayMode == Manga.CHAPTER_DISPLAY_NUMBER

            val chapterListItems by lazy {
                val items = if (hideMissingChapters) processedChapters else withMissingCounts()
                if (isOrganized) items.withVolumeHeaders() else items
            }

            private fun withMissingCounts(): List<ChapterList> {
                return processedChapters.insertSeparators { before, after ->
                    val (lowerChapter, higherChapter) = if (manga.sortDescending()) {
                        after to before
                    } else {
                        before to after
                    }
                    if (higherChapter == null) return@insertSeparators null

                    if (lowerChapter == null) {
                        floor(higherChapter.chapter.chapterNumber)
                            .toInt()
                            .minus(1)
                            .coerceAtLeast(0)
                    } else {
                        calculateChapterGap(higherChapter.chapter, lowerChapter.chapter)
                    }
                        .takeIf { it > 0 }
                        ?.let { missingCount ->
                            ChapterList.MissingCount(
                                id = "${lowerChapter?.id}-${higherChapter.id}",
                                count = missingCount,
                            )
                        }
                }
            }

            // Chapters whose names carry no volume, e.g. from a linked source, stay under the volume before them
            private fun List<ChapterList>.withVolumeHeaders(): List<ChapterList> {
                var currentVolume: Int? = null
                return buildList {
                    this@withVolumeHeaders.forEach { item ->
                        val chapter = (item as? ChapterList.Item)?.chapter
                        val volume = chapter?.let { chapterVolumes[it.chapterNumber] ?: ChapterVolume.parse(it.name) }
                        if (volume != null && volume != currentVolume) {
                            currentVolume = volume
                            add(ChapterList.VolumeHeader(id = "${item.id}", volume = volume))
                        }
                        add(item)
                    }
                }
            }

            val scanlatorFilterActive: Boolean
                get() = excludedScanlators.intersect(availableScanlators).isNotEmpty()

            val filterActive: Boolean
                get() = scanlatorFilterActive || manga.chaptersFiltered(downloadedOnly)

            /**
             * Applies the view filters to the list of chapters obtained from the database.
             * @return an observable of the list of chapters filtered and sorted.
             */
            private fun List<ChapterList.Item>.applyFilters(manga: Manga): Sequence<ChapterList.Item> {
                val isLocalManga = manga.isLocal()
                val unreadFilter = manga.unreadFilter
                val downloadedFilter = manga.downloadedFilter(downloadedOnly)
                val bookmarkedFilter = manga.bookmarkedFilter
                // Chapters from other sources have no place in this source's order, so the number orders them
                val chapterSort = if (linkedManga.isNotEmpty() && manga.sorting == Manga.CHAPTER_SORTING_SOURCE) {
                    val numberSortingFlags = (manga.chapterFlags and Manga.CHAPTER_SORTING_MASK.inv()) or
                        Manga.CHAPTER_SORTING_NUMBER
                    getChapterSort(manga.copy(chapterFlags = numberSortingFlags))
                } else {
                    getChapterSort(manga)
                }
                return asSequence()
                    .filter { (chapter) -> applyFilter(unreadFilter) { !chapter.read } }
                    .filter { (chapter) -> applyFilter(bookmarkedFilter) { chapter.bookmark } }
                    .filter { applyFilter(downloadedFilter) { it.isDownloaded || isLocalManga } }
                    .sortedWith { (chapter1), (chapter2) -> chapterSort(chapter1, chapter2) }
            }
        }
    }
}

@Immutable
sealed class ChapterList {
    @Immutable
    data class MissingCount(
        val id: String,
        val count: Int,
    ) : ChapterList()

    @Immutable
    data class VolumeHeader(
        val id: String,
        val volume: Int,
    ) : ChapterList()

    @Immutable
    data class Item(
        val chapter: Chapter,
        val downloadState: Download.State,
        val selected: Boolean = false,
        /** The source the chapter comes from when it isn't the entry's own, i.e. from a linked entry. */
        val sourceName: String? = null,
        /** The language of a linked chapter that isn't in the entry's language. */
        val language: String? = null,
    ) : ChapterList() {
        val id = chapter.id
        val isDownloaded = downloadState == Download.State.DOWNLOADED
    }
}

private val LANGUAGELESS_SOURCE_LANGS = setOf("all", "other", "")
