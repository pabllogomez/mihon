package mihon.feature.anilistbrowse

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.RelatedWork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.graphql.anilist.type.MediaFormat
import mihon.graphql.anilist.type.MediaSort
import mihon.graphql.anilist.type.MediaStatus
import tachiyomi.core.common.util.system.logcat

/** Browses the manga AniList lists, by what's popular, by year, genre, country and status. */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class AniListBrowseViewModel(
    private val trackerManager: TrackerManager,
) : ViewModel() {

    val state: StateFlow<State>
        field = MutableStateFlow(State())

    private var loadJob: Job? = null

    init {
        loadNextPage()
    }

    fun setFilters(filters: AniListBrowseFilters) {
        if (filters == state.value.filters) return
        loadJob?.cancel()
        state.update { State(filters = filters) }
        loadNextPage()
    }

    /** Loads the next page, unless one is loading or there's none. */
    fun loadNextPage() {
        val current = state.value
        if (current.isLoading || !current.hasNextPage) return
        state.update { it.copy(isLoading = true, failed = false) }
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            val filters = current.filters
            try {
                val page = trackerManager.aniList.browse(
                    page = current.nextPage,
                    sort = filters.sort.mediaSort,
                    genre = filters.genre?.apiName,
                    year = filters.year,
                    countriesOfOrigin = filters.kind?.countries,
                    format = filters.kind?.format,
                    // A work has to have every tag given
                    tags = listOfNotNull(filters.kind?.tag, filters.tag?.apiName).ifEmpty { null },
                    status = filters.status?.mediaStatus,
                )
                state.update {
                    it.copy(
                        works = (it.works + page.works).distinctBy { work -> work.id },
                        nextPage = it.nextPage + 1,
                        hasNextPage = page.hasNextPage,
                        isLoading = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e) { "Couldn't browse AniList" }
                state.update { it.copy(isLoading = false, failed = true) }
            }
        }
    }

    @Immutable
    data class State(
        val filters: AniListBrowseFilters = AniListBrowseFilters(),
        val works: List<RelatedWork> = emptyList(),
        val nextPage: Int = 1,
        val hasNextPage: Boolean = true,
        val isLoading: Boolean = false,
        val failed: Boolean = false,
    )
}

@Immutable
data class AniListBrowseFilters(
    val sort: AniListSort = AniListSort.TRENDING,
    val year: Int? = null,
    val genre: AniListGenre? = null,
    val tag: AniListTag? = null,
    val kind: AniListKind? = null,
    val status: AniListStatus? = null,
)

enum class AniListSort(val mediaSort: MediaSort) {
    TRENDING(MediaSort.TRENDING_DESC),
    POPULAR(MediaSort.POPULARITY_DESC),
    TOP_RATED(MediaSort.SCORE_DESC),
    NEWEST(MediaSort.START_DATE_DESC),
}

/**
 * A kind of work, told apart by where it comes from, as manga, manhwa and manhua are, by its format, or by a tag,
 * as AniList marks webcomics read by scrolling down and four-panel strips.
 */
enum class AniListKind(
    val countries: List<String>? = null,
    val format: MediaFormat? = null,
    val tag: String? = null,
) {
    MANGA(countries = listOf("JP")),
    MANHWA(countries = listOf("KR")),
    MANHUA(countries = listOf("CN", "TW")),
    WEBCOMIC(tag = "Long Strip"),
    ONE_SHOT(format = MediaFormat.ONE_SHOT),
    YONKOMA(tag = "4-koma"),
}

enum class AniListStatus(val mediaStatus: MediaStatus) {
    RELEASING(MediaStatus.RELEASING),
    FINISHED(MediaStatus.FINISHED),
    HIATUS(MediaStatus.HIATUS),
    CANCELLED(MediaStatus.CANCELLED),
    NOT_YET_RELEASED(MediaStatus.NOT_YET_RELEASED),
}

/**
 * The most used of AniList's tags, which describe works more closely than genres do. Harems, isekai and the like are
 * tags there, not genres.
 */
enum class AniListTag(val apiName: String) {
    SHOUNEN("Shounen"),
    SEINEN("Seinen"),
    SHOUJO("Shoujo"),
    JOSEI("Josei"),
    FEMALE_HAREM("Female Harem"),
    MALE_HAREM("Male Harem"),
    BOYS_LOVE("Boys' Love"),
    YURI("Yuri"),
    LOVE_TRIANGLE("Love Triangle"),
    ARRANGED_MARRIAGE("Arranged Marriage"),
    ISEKAI("Isekai"),
    REINCARNATION("Reincarnation"),
    TIME_LOOP("Time Loop"),
    MAGIC("Magic"),
    CULTIVATION("Cultivation"),
    WUXIA("Wuxia"),
    MARTIAL_ARTS("Martial Arts"),
    SWORDPLAY("Swordplay"),
    SUPER_POWER("Super Power"),
    MYTHOLOGY("Mythology"),
    GODS("Gods"),
    DEMONS("Demons"),
    VAMPIRE("Vampire"),
    DRAGONS("Dragons"),
    MONSTER_GIRL("Monster Girl"),
    VILLAINESS("Villainess"),
    ROYAL_AFFAIRS("Royal Affairs"),
    KINGDOM_MANAGEMENT("Kingdom Management"),
    DUNGEON("Dungeon"),
    VIDEO_GAMES("Video Games"),
    VIRTUAL_WORLD("Virtual World"),
    SURVIVAL("Survival"),
    DEATH_GAME("Death Game"),
    BATTLE_ROYALE("Battle Royale"),
    POST_APOCALYPTIC("Post-Apocalyptic"),
    ZOMBIE("Zombie"),
    GORE("Gore"),
    REVENGE("Revenge"),
    TRAGEDY("Tragedy"),
    ANTI_HERO("Anti-Hero"),
    FEMALE_PROTAGONIST("Female Protagonist"),
    GENDER_BENDING("Gender Bending"),
    CRIME("Crime"),
    DETECTIVE("Detective"),
    MAFIA("Mafia"),
    MILITARY("Military"),
    HISTORICAL("Historical"),
    SCHOOL("School"),
    DELINQUENTS("Delinquents"),
    OFFICE("Office"),
    FOOD("Food"),
    FAMILY_LIFE("Family Life"),
    SPACE("Space"),
    CYBERPUNK("Cyberpunk"),
    NINJA("Ninja"),
    SAMURAI("Samurai"),
}

/** AniList's genres, a fixed list, without the adult one, as adult works are left out. */
enum class AniListGenre(val apiName: String) {
    ACTION("Action"),
    ADVENTURE("Adventure"),
    COMEDY("Comedy"),
    DRAMA("Drama"),
    ECCHI("Ecchi"),
    FANTASY("Fantasy"),
    HORROR("Horror"),
    MAHOU_SHOUJO("Mahou Shoujo"),
    MECHA("Mecha"),
    MUSIC("Music"),
    MYSTERY("Mystery"),
    PSYCHOLOGICAL("Psychological"),
    ROMANCE("Romance"),
    SCI_FI("Sci-Fi"),
    SLICE_OF_LIFE("Slice of Life"),
    SPORTS("Sports"),
    SUPERNATURAL("Supernatural"),
    THRILLER("Thriller"),
}
