package eu.kanade.tachiyomi.ui.browse.extension

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.extension.interactor.GetExtensionsByType
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.system.LocaleHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.preference.getAndSet
import tachiyomi.i18n.MR
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class ExtensionsViewModel(
    private val preferences: SourcePreferences,
    basePreferences: BasePreferences,
    private val extensionManager: ExtensionManager,
    private val getExtensions: GetExtensionsByType,
    private val context: Context,
) : ViewModel() {

    private val currentDownloads = MutableStateFlow<Map<String, InstallStep>>(hashMapOf())

    // Public so BrowseTab's search bar can observe it without subscribing to the whole state.
    val searchQuery: StateFlow<String?>
        field = MutableStateFlow(null)

    // Public so the tab badge can observe it without subscribing to the whole state.
    val updatesCount = preferences.extensionUpdatesCount.changes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), 0)

    val skippedInBulkInstall = preferences.extensionsSkippedInBulkInstall.changes()
        .stateIn(viewModelScope, SharingStarted.Eagerly, preferences.extensionsSkippedInBulkInstall.get())

    private val isRefreshing = MutableStateFlow(false)

    // Public so the tab can show the test's dialog without subscribing to the whole state.
    val extensionTest: StateFlow<ExtensionTest?>
        field = MutableStateFlow(null)
    private var extensionTestJob: Job? = null

    private val queuedInstalls = ConcurrentHashMap<String, Job>()
    private val queuedInstallPermits = Semaphore(MAX_PARALLEL_QUEUED_INSTALLS)

    private fun extensionMapper(map: Map<String, InstallStep>): (Extension) -> ExtensionUiModel.Item = {
        ExtensionUiModel.Item(it, map[it.pkgName] ?: InstallStep.Idle)
    }

    @Suppress("LocalVariableName")
    private val items = combine(
        searchQuery
            // No query is the common case on every open, so don't delay it
            .debounce { if (it.isNullOrEmpty()) Duration.ZERO else 0.25.seconds }
            .map { searchQueryPredicate(it ?: "") },
        currentDownloads,
        getExtensions.subscribe(),
    ) { predicate, downloads, (_updates, _loaded, _available, _notLoaded) ->
        buildMap {
            val updates = _updates.filter(predicate).map(extensionMapper(downloads))
            if (updates.isNotEmpty()) {
                put(ExtensionUiModel.Header.Resource(MR.strings.ext_updates_pending), updates)
            }

            val notLoaded = _notLoaded.filter(predicate).map(extensionMapper(downloads))
            if (notLoaded.isNotEmpty()) {
                put(ExtensionUiModel.Header.Resource(MR.strings.ext_not_loaded), notLoaded)
            }

            val loaded = _loaded.filter(predicate).map(extensionMapper(downloads))
            if (loaded.isNotEmpty()) {
                put(ExtensionUiModel.Header.Resource(MR.strings.ext_installed), loaded)
            }

            val languagesWithExtensions = _available
                .filter(predicate)
                .groupBy { it.lang }
                .toSortedMap(LocaleHelper.comparator)
                .map { (lang, exts) ->
                    ExtensionUiModel.Header.Text(lang, LocaleHelper.getSourceDisplayName(lang, context)) to
                        exts.map(extensionMapper(downloads))
                }
            if (languagesWithExtensions.isNotEmpty()) {
                putAll(languagesWithExtensions)
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    val state: StateFlow<State> = combine(
        items,
        searchQuery,
        isRefreshing,
        preferences.extensionUpdatesCount.changes(),
        basePreferences.extensionInstaller.changes(),
    ) { items, searchQuery, isRefreshing, updates, installer ->
        State(
            isLoading = items == null,
            isRefreshing = isRefreshing,
            items = items.orEmpty(),
            updates = updates,
            installer = installer,
            searchQuery = searchQuery,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), State())

    init {

        viewModelScope.launch(Dispatchers.IO) { findAvailableExtensions() }
    }

    fun searchQueryPredicate(query: String): (Extension) -> Boolean {
        val subqueries = query.split(",")
            .map { it.trim() }
            .filterNot { it.isBlank() }

        if (subqueries.isEmpty()) return { true }

        return { extension ->
            subqueries.any { subquery ->
                if (extension.name.contains(subquery, ignoreCase = true)) return@any true

                when (extension) {
                    is Extension.Loaded -> extension.sources.any { source ->
                        source.name.contains(subquery, ignoreCase = true) ||
                            (source as? HttpSource)?.getHomeUrl()?.contains(subquery, ignoreCase = true) == true ||
                            source.id == subquery.toLongOrNull()
                    }

                    is Extension.Available -> extension.sources.any {
                        it.name.contains(subquery, ignoreCase = true) ||
                            it.baseUrl.contains(subquery, ignoreCase = true) ||
                            it.id == subquery.toLongOrNull()
                    }

                    else -> false
                }
            }
        }
    }

    fun search(query: String?) {
        searchQuery.update { query }
    }

    fun updateAllExtensions() {
        viewModelScope.launch(Dispatchers.IO) {
            state.value.items.values.flatten()
                .map { it.extension }
                .filterIsInstance<Extension.Installed>()
                .filter { it.hasUpdate }
                .forEach(::updateExtension)
        }
    }

    fun installExtension(extension: Extension.Available) {
        viewModelScope.launch(Dispatchers.IO) {
            extensionManager.installExtension(extension).collectToInstallUpdate(extension)
        }
    }

    /**
     * Installs [extensions] a few at a time, so a long list doesn't download every apk at once. An extension with
     * sources in several languages is listed once per language but installed once.
     */
    fun setSkippedInBulkInstall(pkgName: String, skipped: Boolean) {
        preferences.extensionsSkippedInBulkInstall.getAndSet { skippedPkgNames ->
            if (skipped) skippedPkgNames + pkgName else skippedPkgNames - pkgName
        }
    }

    fun installExtensions(extensions: List<Extension.Available>) {
        extensions
            .distinctBy { it.apkUrl }
            .filter { it.pkgName !in currentDownloads.value }
            .forEach { extension ->
                addDownloadState(extension, InstallStep.Pending)
                val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                    try {
                        queuedInstallPermits.withPermit { installQueued(extension) }
                    } finally {
                        queuedInstalls.remove(extension.pkgName)
                    }
                }
                queuedInstalls[extension.pkgName] = job
                job.start()
            }
    }

    private suspend fun installQueued(extension: Extension.Available) {
        // An error doesn't end the install's flow, so stop at either outcome to free the permit
        val lastStep = extensionManager.installExtension(extension)
            .onEach { installStep -> addDownloadState(extension, installStep) }
            .first { it == InstallStep.Installed || it == InstallStep.Error }
        if (lastStep == InstallStep.Installed) removeDownloadState(extension)
    }

    fun updateExtension(extension: Extension.Installed) {
        viewModelScope.launch(Dispatchers.IO) {
            extensionManager.updateExtension(extension).collectToInstallUpdate(extension)
        }
    }

    fun cancelInstallUpdateExtension(extension: Extension) {
        queuedInstalls.remove(extension.pkgName)?.cancel()
        extensionManager.cancelInstallUpdateExtension(extension)
        removeDownloadState(extension)
    }

    private fun addDownloadState(extension: Extension, installStep: InstallStep) {
        currentDownloads.update { it + Pair(extension.pkgName, installStep) }
    }

    private fun removeDownloadState(extension: Extension) {
        currentDownloads.update { it - extension.pkgName }
    }

    private suspend fun Flow<InstallStep>.collectToInstallUpdate(extension: Extension) =
        this
            .onEach { installStep -> addDownloadState(extension, installStep) }
            .takeWhile { installStep -> installStep != InstallStep.Installed }
            .onCompletion { removeDownloadState(extension) }
            .collect()

    fun uninstallExtension(extension: Extension.Installed) {
        extensionManager.uninstallExtension(extension)
    }

    fun uninstallExtensions(extensions: List<Extension.Installed>) {
        extensions.forEach(extensionManager::uninstallExtension)
    }

    /**
     * Asks a source of each installed extension for its popular entries, and lists those that fail along with the
     * extensions that didn't load.
     */
    fun testInstalledExtensions() {
        extensionTestJob?.cancel()
        extensionTestJob = viewModelScope.launch(Dispatchers.IO) {
            val loaded = extensionManager.getLoadedExtensions()
            val notLoaded = extensionManager.getNotLoadedExtensions().map {
                ExtensionTest.Failure(it, context.stringResource(MR.strings.ext_test_not_loaded))
            }
            extensionTest.value = ExtensionTest(total = loaded.size, failures = notLoaded)

            val enabledLanguages = preferences.enabledLanguages.get()
            val permits = Semaphore(MAX_PARALLEL_TESTS)
            coroutineScope {
                loaded.forEach { extension ->
                    launch {
                        val reason = permits.withPermit { findFailure(extension, enabledLanguages) }
                        extensionTest.update { test ->
                            test?.copy(
                                tested = test.tested + 1,
                                failures = test.failures + listOfNotNull(
                                    reason?.let { ExtensionTest.Failure(extension, it) },
                                ),
                            )
                        }
                    }
                }
            }
            extensionTest.update { it?.copy(isDone = true) }
        }
    }

    fun dismissExtensionTest() {
        extensionTestJob?.cancel()
        extensionTest.value = null
    }

    /** Why [extension] doesn't work, or null when it does. */
    private suspend fun findFailure(extension: Extension.Loaded, enabledLanguages: Set<String>): String? {
        // An extension's sources share a site, so one source in a language the user reads is enough
        val source = extension.sources.firstOrNull { it.lang in enabledLanguages }
            ?: extension.sources.firstOrNull()
            ?: return null
        val popularFailure = testListing(source) { getPopularManga(1) } ?: return null
        // Some sources only have the latest updates
        if (source.supportsLatest && testListing(source) { getLatestUpdates(1) } == null) return null
        return popularFailure
    }

    private suspend fun testListing(source: Source, listing: suspend Source.() -> MangasPage): String? {
        return try {
            val page = withTimeoutOrNull(TEST_TIMEOUT) { source.listing() }
            when {
                page == null -> context.stringResource(MR.strings.ext_test_timeout)
                page.mangas.isEmpty() -> context.stringResource(MR.strings.ext_test_no_results)
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Extensions built for other versions of the app can throw errors such as NoSuchMethodError
            e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()
        }
    }

    fun findAvailableExtensions() {
        viewModelScope.launch(Dispatchers.IO) {
            isRefreshing.update { true }

            extensionManager.findAvailableExtensions()

            // Fake slower refresh so it doesn't seem like it's not doing anything
            delay(1.seconds)

            isRefreshing.update { false }
        }
    }

    fun trustExtension(extension: Extension.NotLoaded) {
        extensionManager.trust(extension)
    }

    private companion object {
        const val MAX_PARALLEL_QUEUED_INSTALLS = 3
        const val MAX_PARALLEL_TESTS = 5
        val TEST_TIMEOUT = 30.seconds
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val isRefreshing: Boolean = false,
        val items: ItemGroups = mutableMapOf(),
        val updates: Int = 0,
        val installer: BasePreferences.ExtensionInstaller? = null,
        val searchQuery: String? = null,
    ) {
        val isEmpty = items.isEmpty()
    }
}

@Immutable
data class ExtensionTest(
    val total: Int,
    val tested: Int = 0,
    val failures: List<Failure> = emptyList(),
    val isDone: Boolean = false,
) {
    data class Failure(val extension: Extension.Installed, val reason: String)
}

typealias ItemGroups = Map<ExtensionUiModel.Header, List<ExtensionUiModel.Item>>

object ExtensionUiModel {
    sealed interface Header {
        val key: String

        data class Resource(val textRes: StringResource) : Header {
            override val key: String get() = "extensionHeader-${textRes.resourceId}"
        }

        data class Text(val lang: String, val text: String) : Header {
            override val key: String get() = "extensionHeader-$lang"
        }
    }

    data class Item(
        val extension: Extension,
        val installStep: InstallStep,
    ) {
        val key: String
            get() = when (extension) {
                is Extension.NotLoaded -> "extension-not-loaded-${extension.pkgName}"
                is Extension.Loaded -> "extension-loaded-${extension.pkgName}"
                is Extension.Available -> "extension-available-${extension.store.indexUrl}-${extension.pkgName}"
            }
    }
}
