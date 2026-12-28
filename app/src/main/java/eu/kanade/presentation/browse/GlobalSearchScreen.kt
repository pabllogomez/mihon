package eu.kanade.presentation.browse

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import eu.kanade.presentation.browse.components.ChooseGenresDialog
import eu.kanade.presentation.browse.components.ChooseSeriesDialog
import eu.kanade.presentation.browse.components.GlobalSearchCardRow
import eu.kanade.presentation.browse.components.GlobalSearchErrorResultItem
import eu.kanade.presentation.browse.components.GlobalSearchLoadingResultItem
import eu.kanade.presentation.browse.components.GlobalSearchResultItem
import eu.kanade.presentation.browse.components.GlobalSearchToolbar
import eu.kanade.tachiyomi.data.track.model.TitleSearchResult
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchItemResult
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SourceFilter
import eu.kanade.tachiyomi.util.system.LocaleHelper
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun GlobalSearchScreen(
    state: SearchViewModel.State,
    navigateUp: () -> Unit,
    onChangeSearchQuery: (String?) -> Unit,
    onSearch: (String) -> Unit,
    onChangeSearchFilter: (SourceFilter) -> Unit,
    onToggleResults: () -> Unit,
    onToggleAlternativeTitles: () -> Unit,
    onChooseSeries: (TitleSearchResult?) -> Unit,
    onClickGenres: () -> Unit,
    onClickAniList: () -> Unit,
    onClickFavoriteScanGroups: () -> Unit,
    onSearchGenres: (List<String>) -> Unit,
    onDismissDialog: () -> Unit,
    getManga: @Composable (Manga) -> State<Manga>,
    onClickSource: (Source) -> Unit,
    onClickItem: (Manga) -> Unit,
    onLongClickItem: (Manga) -> Unit,
) {
    Scaffold(
        topBar = { scrollBehavior ->
            GlobalSearchToolbar(
                searchQuery = state.searchQuery,
                progress = state.progress,
                total = state.total,
                navigateUp = navigateUp,
                onChangeSearchQuery = onChangeSearchQuery,
                onSearch = onSearch,
                hideSourceFilter = false,
                sourceFilter = state.sourceFilter,
                onChangeSearchFilter = onChangeSearchFilter,
                onlyShowHasResults = state.onlyShowHasResults,
                onToggleResults = onToggleResults,
                searchAlternativeTitles = state.searchAlternativeTitles,
                onToggleAlternativeTitles = onToggleAlternativeTitles,
                isLookingUpTitles = state.isLookingUpTitles,
                searchTitles = state.searchTitles,
                scrollBehavior = scrollBehavior,
                genres = state.genres,
                onClickGenres = onClickGenres,
                author = state.author,
                onClickAniList = onClickAniList,
                onClickFavoriteScanGroups = onClickFavoriteScanGroups,
            )
        },
    ) { paddingValues ->
        GlobalSearchContent(
            items = state.filteredItems,
            contentPadding = paddingValues,
            rankedByChapterCount = state.rankedByChapterCount,
            getManga = getManga,
            onClickSource = onClickSource,
            onClickItem = onClickItem,
            onLongClickItem = onLongClickItem,
        )
    }

    when (val dialog = state.dialog) {
        is SearchViewModel.Dialog.ChooseSeries -> {
            ChooseSeriesDialog(
                query = dialog.query,
                series = dialog.series,
                onChoose = onChooseSeries,
            )
        }
        is SearchViewModel.Dialog.ChooseGenres -> {
            ChooseGenresDialog(
                genres = dialog.genres,
                initialSelection = state.genres,
                onDismissRequest = onDismissDialog,
                onSearch = onSearchGenres,
            )
        }
        else -> {}
    }
}

@Composable
internal fun GlobalSearchContent(
    items: Map<Source, SearchItemResult>,
    contentPadding: PaddingValues,
    getManga: @Composable (Manga) -> State<Manga>,
    onClickSource: (Source) -> Unit,
    onClickItem: (Manga) -> Unit,
    onLongClickItem: (Manga) -> Unit,
    fromSourceId: Long? = null,
    rankedByChapterCount: Boolean = false,
) {
    val listState = rememberLazyListState()
    // Saved so coming back to the results doesn't scroll them again
    var wasRanked by rememberSaveable { mutableStateOf(rankedByChapterCount) }
    LaunchedEffect(rankedByChapterCount) {
        if (rankedByChapterCount && !wasRanked) {
            // A list keeps the item it shows on top when others move above it, which would hide the source with the
            // most chapters, now the first
            listState.scrollToItem(0)
        }
        wasRanked = rankedByChapterCount
    }
    val mostChapters = if (rankedByChapterCount) {
        items.values.maxOfOrNull { (it as? SearchItemResult.Success)?.chapterCount ?: 0 }?.takeIf { it > 0 }
    } else {
        null
    }
    val mostChaptersLabel = stringResource(MR.strings.global_search_most_chapters)
    val latestChapterAt = if (rankedByChapterCount) {
        items.values.mapNotNull { (it as? SearchItemResult.Success)?.latestChapterAt }.maxOrNull()
    } else {
        null
    }
    val latestChapterLabel = stringResource(MR.strings.global_search_latest_chapter)
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
    ) {
        items.forEach { (source, result) ->
            item(key = source.id) {
                GlobalSearchResultItem(
                    title = fromSourceId?.let {
                        "▶ ${source.name}".takeIf { source.id == fromSourceId }
                    } ?: source.name,
                    subtitle = listOfNotNull(
                        LocaleHelper.getLocalizedDisplayName(source.lang),
                        (result as? SearchItemResult.Success)?.chapterCount?.let {
                            pluralStringResource(MR.plurals.manga_num_chapters, it, it.toString())
                        },
                    ).joinToString(" • "),
                    onClick = { onClickSource(source) },
                    modifier = Modifier.animateItem(),
                    highlight = mostChaptersLabel.takeIf {
                        mostChapters != null && (result as? SearchItemResult.Success)?.chapterCount == mostChapters
                    },
                    tag = latestChapterLabel.takeIf {
                        latestChapterAt != null &&
                            (result as? SearchItemResult.Success)?.latestChapterAt == latestChapterAt
                    },
                ) {
                    when (result) {
                        SearchItemResult.Loading -> {
                            GlobalSearchLoadingResultItem()
                        }
                        is SearchItemResult.Success -> {
                            GlobalSearchCardRow(
                                titles = result.result,
                                getManga = getManga,
                                onClick = onClickItem,
                                onLongClick = onLongClickItem,
                            )
                        }
                        is SearchItemResult.Error -> {
                            GlobalSearchErrorResultItem(message = result.throwable.message)
                        }
                    }
                }
            }
        }
    }
}
