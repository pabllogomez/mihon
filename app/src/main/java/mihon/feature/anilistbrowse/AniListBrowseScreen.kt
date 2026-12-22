package mihon.feature.anilistbrowse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.data.track.model.RelatedWork
import eu.kanade.tachiyomi.data.track.model.TitleSearchResult
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.domain.track.interactor.SearchAlternativeTitles
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import java.time.Year

@Composable
fun AniListBrowseScreen() {
    val navigator = LocalNavigator.current
    val viewModel = metroViewModel<AniListBrowseViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.anilist_browse_title),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        Column(modifier = Modifier.padding(paddingValues)) {
            FilterRow(filters = state.filters, onChange = viewModel::setFilters)
            when {
                state.works.isEmpty() && state.failed -> EmptyScreen(
                    stringRes = MR.strings.anilist_browse_error,
                    modifier = Modifier.fillMaxSize(),
                )
                state.works.isEmpty() && !state.isLoading -> EmptyScreen(
                    stringRes = MR.strings.anilist_browse_empty,
                    modifier = Modifier.fillMaxSize(),
                )
                else -> WorkGrid(
                    state = state,
                    onLoadMore = viewModel::loadNextPage,
                    onWorkClick = { work ->
                        val titles = SearchAlternativeTitles.titlesToSearch(
                            work.title,
                            TitleSearchResult(work.title, work.coverUrl, work.year, work.titles),
                        )
                        navigator.push(GlobalSearchRoute(work.title, searchTitles = titles))
                    },
                )
            }
        }
    }
}

@Composable
private fun FilterRow(
    filters: AniListBrowseFilters,
    onChange: (AniListBrowseFilters) -> Unit,
) {
    val anyLabel = stringResource(MR.strings.anilist_browse_any)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        FilterMenu(
            label = stringResource(filters.sort.label),
            selected = true,
            options = AniListSort.entries.map { stringResource(it.label) to it },
            onSelect = { onChange(filters.copy(sort = it)) },
        )
        FilterMenu(
            label = filters.kind?.let { stringResource(it.label) } ?: stringResource(MR.strings.anilist_browse_type),
            selected = filters.kind != null,
            options = listOf(anyLabel to null) + AniListKind.entries.map { stringResource(it.label) to it },
            onSelect = { onChange(filters.copy(kind = it)) },
        )
        FilterMenu(
            label = filters.year?.toString() ?: stringResource(MR.strings.anilist_browse_year),
            selected = filters.year != null,
            options = listOf(anyLabel to null) + years().map { "$it" to it },
            onSelect = { onChange(filters.copy(year = it)) },
        )
        FilterMenu(
            label = filters.genre?.let { stringResource(it.label) } ?: stringResource(MR.strings.anilist_browse_genre),
            selected = filters.genre != null,
            options = listOf(anyLabel to null) + AniListGenre.entries.map { stringResource(it.label) to it },
            onSelect = { onChange(filters.copy(genre = it)) },
        )
        FilterMenu(
            label = filters.tag?.let { stringResource(it.label) } ?: stringResource(MR.strings.anilist_browse_tag),
            selected = filters.tag != null,
            // Too many to find in AniList's order
            options = listOf(anyLabel to null) +
                AniListTag.entries.map { stringResource(it.label) to it }.sortedBy { (label, _) -> label },
            onSelect = { onChange(filters.copy(tag = it)) },
        )
        FilterMenu(
            label = filters.status?.let {
                stringResource(it.label)
            } ?: stringResource(MR.strings.anilist_browse_status),
            selected = filters.status != null,
            options = listOf(anyLabel to null) + AniListStatus.entries.map { stringResource(it.label) to it },
            onSelect = { onChange(filters.copy(status = it)) },
        )
    }
}

@Composable
private fun <T> FilterMenu(
    label: String,
    selected: Boolean,
    options: List<Pair<String, T>>,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { expanded = true },
            label = { Text(text = label) },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (optionLabel, value) ->
                DropdownMenuItem(
                    text = { Text(text = optionLabel) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun WorkGrid(
    state: AniListBrowseViewModel.State,
    onLoadMore: () -> Unit,
    onWorkClick: (RelatedWork) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= gridState.layoutInfo.totalItemsCount - LOAD_AHEAD
        }
    }
    LaunchedEffect(nearEnd, state.works.size) {
        if (nearEnd) onLoadMore()
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 110.dp),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(MaterialTheme.padding.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        items(state.works, key = { it.id }) { work ->
            Column(modifier = Modifier.clickable { onWorkClick(work) }) {
                MangaCover.Book(data = work.coverUrl, modifier = Modifier.fillMaxWidth())
                Text(
                    text = work.title,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = MaterialTheme.padding.extraSmall),
                )
            }
        }
        if (state.isLoading || state.failed) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (state.isLoading) {
                        CircularProgressIndicator()
                    } else {
                        TextButton(onClick = onLoadMore) {
                            Text(text = stringResource(MR.strings.action_retry))
                        }
                    }
                }
            }
        }
    }
}

/** From this year back, as far as manga listed on AniList commonly go. */
private fun years(): List<Int> = (Year.now().value downTo FIRST_YEAR).toList()

private val AniListSort.label: StringResource
    get() = when (this) {
        AniListSort.TRENDING -> MR.strings.anilist_browse_trending
        AniListSort.POPULAR -> MR.strings.anilist_browse_popular
        AniListSort.TOP_RATED -> MR.strings.anilist_browse_top_rated
        AniListSort.NEWEST -> MR.strings.anilist_browse_newest
    }

private val AniListKind.label: StringResource
    get() = when (this) {
        AniListKind.MANGA -> MR.strings.anilist_browse_manga
        AniListKind.MANHWA -> MR.strings.anilist_browse_manhwa
        AniListKind.MANHUA -> MR.strings.anilist_browse_manhua
        AniListKind.WEBCOMIC -> MR.strings.anilist_browse_webcomic
        AniListKind.ONE_SHOT -> MR.strings.anilist_browse_one_shot
        AniListKind.YONKOMA -> MR.strings.anilist_browse_yonkoma
    }

private val AniListStatus.label: StringResource
    get() = when (this) {
        AniListStatus.RELEASING -> MR.strings.ongoing
        AniListStatus.FINISHED -> MR.strings.completed
        AniListStatus.HIATUS -> MR.strings.on_hiatus
        AniListStatus.CANCELLED -> MR.strings.cancelled
        AniListStatus.NOT_YET_RELEASED -> MR.strings.anilist_browse_not_yet_released
    }

private val AniListTag.label: StringResource
    get() = when (this) {
        AniListTag.SHOUNEN -> MR.strings.anilist_tag_shounen
        AniListTag.SEINEN -> MR.strings.anilist_tag_seinen
        AniListTag.SHOUJO -> MR.strings.anilist_tag_shoujo
        AniListTag.JOSEI -> MR.strings.anilist_tag_josei
        AniListTag.FEMALE_HAREM -> MR.strings.anilist_tag_female_harem
        AniListTag.MALE_HAREM -> MR.strings.anilist_tag_male_harem
        AniListTag.BOYS_LOVE -> MR.strings.anilist_tag_boys_love
        AniListTag.YURI -> MR.strings.anilist_tag_yuri
        AniListTag.LOVE_TRIANGLE -> MR.strings.anilist_tag_love_triangle
        AniListTag.ARRANGED_MARRIAGE -> MR.strings.anilist_tag_arranged_marriage
        AniListTag.ISEKAI -> MR.strings.anilist_tag_isekai
        AniListTag.REINCARNATION -> MR.strings.anilist_tag_reincarnation
        AniListTag.TIME_LOOP -> MR.strings.anilist_tag_time_loop
        AniListTag.MAGIC -> MR.strings.anilist_tag_magic
        AniListTag.CULTIVATION -> MR.strings.anilist_tag_cultivation
        AniListTag.WUXIA -> MR.strings.anilist_tag_wuxia
        AniListTag.MARTIAL_ARTS -> MR.strings.anilist_tag_martial_arts
        AniListTag.SWORDPLAY -> MR.strings.anilist_tag_swordplay
        AniListTag.SUPER_POWER -> MR.strings.anilist_tag_super_power
        AniListTag.MYTHOLOGY -> MR.strings.anilist_tag_mythology
        AniListTag.GODS -> MR.strings.anilist_tag_gods
        AniListTag.DEMONS -> MR.strings.anilist_tag_demons
        AniListTag.VAMPIRE -> MR.strings.anilist_tag_vampire
        AniListTag.DRAGONS -> MR.strings.anilist_tag_dragons
        AniListTag.MONSTER_GIRL -> MR.strings.anilist_tag_monster_girl
        AniListTag.VILLAINESS -> MR.strings.anilist_tag_villainess
        AniListTag.ROYAL_AFFAIRS -> MR.strings.anilist_tag_royal_affairs
        AniListTag.KINGDOM_MANAGEMENT -> MR.strings.anilist_tag_kingdom_management
        AniListTag.DUNGEON -> MR.strings.anilist_tag_dungeon
        AniListTag.VIDEO_GAMES -> MR.strings.anilist_tag_video_games
        AniListTag.VIRTUAL_WORLD -> MR.strings.anilist_tag_virtual_world
        AniListTag.SURVIVAL -> MR.strings.anilist_tag_survival
        AniListTag.DEATH_GAME -> MR.strings.anilist_tag_death_game
        AniListTag.BATTLE_ROYALE -> MR.strings.anilist_tag_battle_royale
        AniListTag.POST_APOCALYPTIC -> MR.strings.anilist_tag_post_apocalyptic
        AniListTag.ZOMBIE -> MR.strings.anilist_tag_zombie
        AniListTag.GORE -> MR.strings.anilist_tag_gore
        AniListTag.REVENGE -> MR.strings.anilist_tag_revenge
        AniListTag.TRAGEDY -> MR.strings.anilist_tag_tragedy
        AniListTag.ANTI_HERO -> MR.strings.anilist_tag_anti_hero
        AniListTag.FEMALE_PROTAGONIST -> MR.strings.anilist_tag_female_protagonist
        AniListTag.GENDER_BENDING -> MR.strings.anilist_tag_gender_bending
        AniListTag.CRIME -> MR.strings.anilist_tag_crime
        AniListTag.DETECTIVE -> MR.strings.anilist_tag_detective
        AniListTag.MAFIA -> MR.strings.anilist_tag_mafia
        AniListTag.MILITARY -> MR.strings.anilist_tag_military
        AniListTag.HISTORICAL -> MR.strings.anilist_tag_historical
        AniListTag.SCHOOL -> MR.strings.anilist_tag_school
        AniListTag.DELINQUENTS -> MR.strings.anilist_tag_delinquents
        AniListTag.OFFICE -> MR.strings.anilist_tag_office
        AniListTag.FOOD -> MR.strings.anilist_tag_food
        AniListTag.FAMILY_LIFE -> MR.strings.anilist_tag_family_life
        AniListTag.SPACE -> MR.strings.anilist_tag_space
        AniListTag.CYBERPUNK -> MR.strings.anilist_tag_cyberpunk
        AniListTag.NINJA -> MR.strings.anilist_tag_ninja
        AniListTag.SAMURAI -> MR.strings.anilist_tag_samurai
    }

private val AniListGenre.label: StringResource
    get() = when (this) {
        AniListGenre.ACTION -> MR.strings.anilist_genre_action
        AniListGenre.ADVENTURE -> MR.strings.anilist_genre_adventure
        AniListGenre.COMEDY -> MR.strings.anilist_genre_comedy
        AniListGenre.DRAMA -> MR.strings.anilist_genre_drama
        AniListGenre.ECCHI -> MR.strings.anilist_genre_ecchi
        AniListGenre.FANTASY -> MR.strings.anilist_genre_fantasy
        AniListGenre.HORROR -> MR.strings.anilist_genre_horror
        AniListGenre.MAHOU_SHOUJO -> MR.strings.anilist_genre_mahou_shoujo
        AniListGenre.MECHA -> MR.strings.anilist_genre_mecha
        AniListGenre.MUSIC -> MR.strings.anilist_genre_music
        AniListGenre.MYSTERY -> MR.strings.anilist_genre_mystery
        AniListGenre.PSYCHOLOGICAL -> MR.strings.anilist_genre_psychological
        AniListGenre.ROMANCE -> MR.strings.anilist_genre_romance
        AniListGenre.SCI_FI -> MR.strings.anilist_genre_sci_fi
        AniListGenre.SLICE_OF_LIFE -> MR.strings.anilist_genre_slice_of_life
        AniListGenre.SPORTS -> MR.strings.anilist_genre_sports
        AniListGenre.SUPERNATURAL -> MR.strings.anilist_genre_supernatural
        AniListGenre.THRILLER -> MR.strings.anilist_genre_thriller
    }

private const val FIRST_YEAR = 1950

// Pages are 30 works, so the next one starts loading about a screen before the end
private const val LOAD_AHEAD = 12
