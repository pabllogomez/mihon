package mihon.feature.secretarea

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.GetLinkedManga
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Entries and categories marked secret, hidden from the library, updates and history until the secret area is
 * unlocked with its own PIN. It locks again whenever the app leaves the screen.
 */
@Inject
@SingleIn(AppScope::class)
class SecretArea(
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val preferences: SecurityPreferences,
    private val getLibraryManga: GetLibraryManga,
    private val getLinkedManga: GetLinkedManga,
) {

    private val unlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = unlocked.asStateFlow()

    private val lockEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Emits each time the secret area locks, even if it was locked already, so screens showing a secret entry can
     * close however they were reached.
     */
    val locks: Flow<Unit> = lockEvents.asSharedFlow()

    val isSetUp: Flow<Boolean> = preferences.secretAreaPin.changes().map { it.isNotEmpty() }

    private var failedAttempts = 0
    private var blockedUntil: TimeSource.Monotonic.ValueTimeMark? = null

    /** Whether secret content is hidden right now. */
    val isHiding: Flow<Boolean> = combine(isSetUp, unlocked) { isSetUp, isUnlocked -> isSetUp && !isUnlocked }
        .distinctUntilChanged()

    val secretMangaIds: Flow<Set<Long>> = preferences.secretMangaIds.changes().map { it.toIds() }

    val secretCategoryIds: Flow<Set<Long>> = preferences.secretCategoryIds.changes().map { it.toIds() }

    /** The categories to hide right now. */
    val hiddenCategoryIds: Flow<Set<Long>> = isHiding.flatMapLatest { isHiding ->
        if (isHiding) secretCategoryIds else flowOf(emptySet())
    }

    /** [categories] without the secret ones while they're hidden. */
    fun withoutHiddenCategories(categories: Flow<List<Category>>): Flow<List<Category>> {
        return combine(categories, hiddenCategoryIds) { all, hiddenIds -> all.filter { it.id !in hiddenIds } }
    }

    suspend fun withoutHiddenCategories(categories: List<Category>): List<Category> {
        val hiddenIds = hiddenCategoryIds.first()
        return categories.filter { it.id !in hiddenIds }
    }

    /** The entries to hide right now: those marked secret and those in a secret category. */
    val hiddenMangaIds: Flow<Set<Long>> = isHiding.flatMapLatest { isHiding ->
        if (!isHiding) return@flatMapLatest flowOf(emptySet())
        combine(
            secretMangaIds,
            secretCategoryIds,
            getLibraryManga.subscribe(),
            getLinkedManga.subscribeAllLinks(),
            ::secretIds,
        )
    }

    /**
     * Every secret entry, whether or not the secret area is unlocked, kept at hand for code that can't wait for the
     * database, such as notifications.
     */
    val allSecretMangaIds: StateFlow<Set<Long>> by lazy {
        combine(
            isSetUp,
            secretMangaIds,
            secretCategoryIds,
            getLibraryManga.subscribe(),
            getLinkedManga.subscribeAllLinks(),
        ) { isSetUp, mangaIds, categoryIds, library, links ->
            if (isSetUp) secretIds(mangaIds, categoryIds, library, links) else emptySet()
        }
            .stateIn(appScope, SharingStarted.Eagerly, emptySet())
    }

    /** Every secret entry, whether or not the secret area is unlocked. */
    suspend fun awaitSecretMangaIds(): Set<Long> {
        if (preferences.secretAreaPin.get().isEmpty()) return emptySet()
        return secretIds(
            preferences.secretMangaIds.get().toIds(),
            preferences.secretCategoryIds.get().toIds(),
            getLibraryManga.await(),
            getLinkedManga.awaitAllLinks(),
        )
    }

    private fun secretIds(
        mangaIds: Set<Long>,
        categoryIds: Set<Long>,
        library: List<LibraryManga>,
        links: List<Pair<Long, Long>>,
    ): Set<Long> {
        val inSecretCategories = library
            .filter { libraryManga -> libraryManga.categories.any { it in categoryIds } }
            .map { it.id }
        val secretEntries = mangaIds + inSecretCategories
        // An entry and the same series linked from other sources are one series, so they're secret together
        val linkedToSecretEntries = links
            .filter { (mangaId, _) -> mangaId in secretEntries }
            .map { (_, linkedMangaId) -> linkedMangaId }
        return secretEntries + linkedToSecretEntries
    }

    sealed interface PinResult {
        data object Accepted : PinResult
        data object Wrong : PinResult
        data class Blocked(val remaining: Duration) : PinResult
    }

    suspend fun verifyPin(pin: String): PinResult {
        val remaining = blockedUntil?.let { -it.elapsedNow() }
        if (remaining != null && remaining.isPositive()) return PinResult.Blocked(remaining)

        val stored = preferences.secretAreaPin.get()
        val matches = withContext(Dispatchers.Default) { SecretPin.matches(pin, stored) }
        if (matches) {
            failedAttempts = 0
            return PinResult.Accepted
        }
        failedAttempts++
        // Slows down trying every PIN by hand
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            failedAttempts = 0
            blockedUntil = TimeSource.Monotonic.markNow() + BLOCK_DURATION
            return PinResult.Blocked(BLOCK_DURATION)
        }
        return PinResult.Wrong
    }

    fun unlock() {
        unlocked.value = true
    }

    private val secureScreenHolds = MutableStateFlow(0)

    /** Whether a screen showing a secret entry is open, so screenshots and the recent apps preview are blocked. */
    val isShowingSecretEntry: Flow<Boolean> = secureScreenHolds.map { it > 0 }.distinctUntilChanged()

    /** Blocks screenshots until the returned function is called, for a screen showing a secret entry. */
    fun holdSecureScreen(): () -> Unit {
        secureScreenHolds.update { it + 1 }
        var released = false
        return {
            if (!released) {
                released = true
                secureScreenHolds.update { it - 1 }
            }
        }
    }

    fun lock() {
        unlocked.value = false
        lockEvents.tryEmit(Unit)
    }

    suspend fun setPin(pin: String) {
        val stored = withContext(Dispatchers.Default) { SecretPin.hash(pin) }
        preferences.secretAreaPin.set(stored)
    }

    /** Turns the secret area off, and with it every secret mark. */
    fun remove() {
        preferences.secretAreaPin.delete()
        preferences.secretMangaIds.delete()
        preferences.secretCategoryIds.delete()
        unlocked.value = false
    }

    fun setMangaSecret(mangaId: Long, secret: Boolean) {
        preferences.secretMangaIds.toggle(mangaId, secret)
    }

    fun setCategorySecret(categoryId: Long, secret: Boolean) {
        preferences.secretCategoryIds.toggle(categoryId, secret)
    }

    private fun Preference<Set<String>>.toggle(id: Long, add: Boolean) {
        val current = get()
        set(if (add) current + id.toString() else current - id.toString())
    }

    private fun Set<String>.toIds(): Set<Long> = mapNotNullTo(HashSet()) { it.toLongOrNull() }

    private companion object {
        const val MAX_FAILED_ATTEMPTS = 5
        val BLOCK_DURATION = 30.seconds
    }
}
