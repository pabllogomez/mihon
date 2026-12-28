package eu.kanade.presentation.browse.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.AuthorSearch
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SourceFilter
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.Label
import mihon.icons.materialsymbols.rounded.DoneAll
import mihon.icons.materialsymbols.rounded.Explore
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.Keep
import mihon.icons.materialsymbols.rounded.TravelExplore
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

@Composable
fun GlobalSearchToolbar(
    searchQuery: String?,
    progress: Int,
    total: Int,
    navigateUp: () -> Unit,
    onChangeSearchQuery: (String?) -> Unit,
    onSearch: (String) -> Unit,
    hideSourceFilter: Boolean,
    sourceFilter: SourceFilter,
    onChangeSearchFilter: (SourceFilter) -> Unit,
    onlyShowHasResults: Boolean,
    onToggleResults: () -> Unit,
    searchAlternativeTitles: Boolean,
    onToggleAlternativeTitles: () -> Unit,
    isLookingUpTitles: Boolean,
    searchTitles: List<String>,
    scrollBehavior: TopAppBarScrollBehavior,
    genres: List<String> = emptyList(),
    onClickGenres: (() -> Unit)? = null,
    author: AuthorSearch? = null,
    onClickAniList: (() -> Unit)? = null,
    onClickFavoriteScanGroups: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
        Box {
            SearchToolbar(
                searchQuery = searchQuery,
                onChangeSearchQuery = onChangeSearchQuery,
                onSearch = onSearch,
                onClickCloseSearch = navigateUp,
                navigateUp = navigateUp,
                scrollBehavior = scrollBehavior,
            )
            if (isLookingUpTitles) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(),
                )
            } else if (progress in 1..<total) {
                val fraction = progress / total.toFloat()
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(fraction * 100).toInt()}%",
                        modifier = Modifier.padding(end = MaterialTheme.padding.small),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = MaterialTheme.padding.small),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onClickAniList != null) {
                FilterChip(
                    selected = false,
                    onClick = onClickAniList,
                    leadingIcon = {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Explore,
                            contentDescription = null,
                            modifier = Modifier
                                .size(FilterChipDefaults.IconSize),
                        )
                    },
                    label = {
                        Text(text = stringResource(MR.strings.anilist_browse_button))
                    },
                )
            }
            if (onClickFavoriteScanGroups != null) {
                FilterChip(
                    selected = false,
                    onClick = onClickFavoriteScanGroups,
                    leadingIcon = {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Favorite,
                            contentDescription = null,
                            modifier = Modifier
                                .size(FilterChipDefaults.IconSize),
                        )
                    },
                    label = {
                        Text(text = stringResource(MR.strings.favorite_scan_groups))
                    },
                )
            }
            if (onClickAniList != null || onClickFavoriteScanGroups != null) {
                VerticalDivider(modifier = Modifier.height(FilterChipDefaults.Height))
            }

            // TODO: make this UX better; it only applies when triggering a new search
            if (!hideSourceFilter) {
                FilterChip(
                    selected = sourceFilter == SourceFilter.PinnedOnly,
                    onClick = { onChangeSearchFilter(SourceFilter.PinnedOnly) },
                    leadingIcon = {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Keep,
                            contentDescription = null,
                            modifier = Modifier
                                .size(FilterChipDefaults.IconSize),
                        )
                    },
                    label = {
                        Text(text = stringResource(MR.strings.pinned_sources))
                    },
                )
                FilterChip(
                    selected = sourceFilter == SourceFilter.All,
                    onClick = { onChangeSearchFilter(SourceFilter.All) },
                    leadingIcon = {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.DoneAll,
                            contentDescription = null,
                            modifier = Modifier
                                .size(FilterChipDefaults.IconSize),
                        )
                    },
                    label = {
                        Text(text = stringResource(MR.strings.all))
                    },
                )

                VerticalDivider(modifier = Modifier.height(FilterChipDefaults.Height))
            }

            FilterChip(
                selected = onlyShowHasResults,
                onClick = { onToggleResults() },
                leadingIcon = {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.FilterList,
                        contentDescription = null,
                        modifier = Modifier
                            .size(FilterChipDefaults.IconSize),
                    )
                },
                label = {
                    Text(text = stringResource(MR.strings.has_results))
                },
            )

            FilterChip(
                selected = searchAlternativeTitles,
                onClick = onToggleAlternativeTitles,
                leadingIcon = {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.TravelExplore,
                        contentDescription = null,
                        modifier = Modifier
                            .size(FilterChipDefaults.IconSize),
                    )
                },
                label = {
                    Text(text = stringResource(MR.strings.alternative_titles))
                },
            )

            if (onClickGenres != null) {
                FilterChip(
                    selected = genres.isNotEmpty(),
                    onClick = onClickGenres,
                    leadingIcon = {
                        Icon(
                            imageVector = MaterialSymbols.AutoMirroredRounded.Label,
                            contentDescription = null,
                            modifier = Modifier
                                .size(FilterChipDefaults.IconSize),
                        )
                    },
                    label = {
                        Text(text = stringResource(MR.strings.genre_search_chip))
                    },
                )
            }
        }

        if (genres.isNotEmpty()) {
            Text(
                text = stringResource(MR.strings.genre_search_searching, genres.joinToString(" · ")),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = MaterialTheme.padding.medium)
                    .padding(bottom = MaterialTheme.padding.small)
                    .secondaryItemAlpha(),
            )
        }

        if (author != null) {
            Text(
                text = when (author.sourceCount) {
                    null -> stringResource(MR.strings.author_search_checking, author.name)
                    0 -> stringResource(MR.strings.author_search_no_sources)
                    else -> pluralStringResource(
                        MR.plurals.author_search_searching,
                        author.sourceCount,
                        author.name,
                        author.sourceCount,
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = MaterialTheme.padding.medium)
                    .padding(bottom = MaterialTheme.padding.small)
                    .secondaryItemAlpha(),
            )
        }

        val otherTitles = searchTitles.drop(1)
        if (isLookingUpTitles || otherTitles.isNotEmpty()) {
            Text(
                text = if (isLookingUpTitles) {
                    stringResource(MR.strings.looking_up_alternative_titles)
                } else {
                    stringResource(MR.strings.also_searching_titles, otherTitles.joinToString(" · "))
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = MaterialTheme.padding.medium)
                    .padding(bottom = MaterialTheme.padding.small)
                    .secondaryItemAlpha(),
            )
        }

        HorizontalDivider()
    }
}
