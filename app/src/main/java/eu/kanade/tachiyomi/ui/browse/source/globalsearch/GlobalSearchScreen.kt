package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.GlobalSearchScreen
import mihon.core.navigation.AniListBrowseRoute
import mihon.core.navigation.BrowseSourceRoute
import mihon.core.navigation.FavoriteScanGroupsRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun GlobalSearchScreen(
    searchQuery: String,
    extensionFilter: String?,
    searchTitles: List<String>,
    byAuthor: Boolean,
) {
    val navigator = LocalNavigator.current

    val viewModel =
        assistedMetroViewModel<GlobalSearchViewModel, GlobalSearchViewModel.Factory> {
            create(
                initialQuery = searchQuery,
                initialExtensionFilter = extensionFilter,
                searchTitles = searchTitles,
                byAuthor = byAuthor,
            )
        }
    val state by viewModel.state.collectAsState()
    var showSingleLoadingScreen by remember {
        mutableStateOf(searchQuery.isNotEmpty() && !extensionFilter.isNullOrEmpty() && state.total == 1)
    }

    if (showSingleLoadingScreen) {
        LoadingScreen()

        LaunchedEffect(state.items) {
            when (val result = state.items.values.singleOrNull()) {
                SearchItemResult.Loading -> return@LaunchedEffect
                is SearchItemResult.Success -> {
                    val manga = result.result.singleOrNull()
                    if (manga != null) {
                        navigator.replace(MangaRoute(manga.id, true))
                    } else {
                        // Backoff to result screen
                        showSingleLoadingScreen = false
                    }
                }
                else -> showSingleLoadingScreen = false
            }
        }
    } else {
        GlobalSearchScreen(
            state = state,
            navigateUp = navigator::pop,
            onChangeSearchQuery = viewModel::updateSearchQuery,
            onSearch = { viewModel.search() },
            getManga = { viewModel.getManga(it) },
            onChangeSearchFilter = viewModel::setSourceFilter,
            onToggleResults = viewModel::toggleFilterResults,
            onToggleAlternativeTitles = viewModel::toggleAlternativeTitles,
            onChooseSeries = viewModel::onSeriesChosen,
            onClickGenres = viewModel::openGenresDialog,
            onClickAniList = { navigator.push(AniListBrowseRoute) },
            onClickFavoriteScanGroups = { navigator.push(FavoriteScanGroupsRoute) },
            onSearchGenres = viewModel::searchGenres,
            onDismissDialog = viewModel::clearDialog,
            onClickSource = {
                // The source can't be opened with several genres or an author, so those open its main listing
                val query = state.searchQuery.takeIf { state.genres.isEmpty() && state.author == null }
                navigator.push(BrowseSourceRoute(it.id, query))
            },
            onClickItem = { navigator.push(MangaRoute(it.id, true)) },
            onLongClickItem = { navigator.push(MangaRoute(it.id, true)) },
        )
    }
}
