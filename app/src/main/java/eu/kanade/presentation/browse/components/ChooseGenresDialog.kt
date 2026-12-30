package eu.kanade.presentation.browse.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.TabbedDialogPaddings
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GenreOption
import mihon.feature.genresearch.GenreKey
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

@Composable
fun ChooseGenresDialog(
    genres: List<GenreOption>?,
    initialSelection: List<String>,
    onDismissRequest: () -> Unit,
    onSearch: (List<String>) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(initialSelection) }
    var filterText by rememberSaveable { mutableStateOf("") }
    val shownGenres = remember(genres, filterText) {
        genres.orEmpty().filter { genre ->
            (listOf(genre.name) + genre.otherNames).any { it.contains(filterText.trim(), ignoreCase = true) }
        }
    }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier.padding(vertical = TabbedDialogPaddings.Vertical),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text(
                text = stringResource(MR.strings.genre_search_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal),
            )
            Text(
                text = stringResource(MR.strings.genre_search_summary),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal),
            )

            if (genres == null) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(MaterialTheme.padding.medium)
                        .align(Alignment.CenterHorizontally),
                )
            } else if (genres.isEmpty()) {
                Text(
                    text = stringResource(MR.strings.genre_search_none),
                    modifier = Modifier
                        .padding(horizontal = TabbedDialogPaddings.Horizontal)
                        .secondaryItemAlpha(),
                )
            } else {
                OutlinedTextField(
                    value = filterText,
                    onValueChange = { filterText = it },
                    label = { Text(text = stringResource(MR.strings.genre_search_filter)) },
                    singleLine = true,
                    modifier = Modifier
                        .padding(horizontal = TabbedDialogPaddings.Horizontal)
                        .fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    contentPadding = PaddingValues(vertical = MaterialTheme.padding.small),
                ) {
                    items(shownGenres, key = { it.key }) { genre ->
                        val isSelected = selected.any { GenreKey.of(it) == genre.key }
                        val toggle = {
                            selected = if (isSelected) {
                                selected.filterNot { GenreKey.of(it) == genre.key }
                            } else {
                                selected + genre.name
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = toggle)
                                .padding(horizontal = TabbedDialogPaddings.Horizontal),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = isSelected, onCheckedChange = { toggle() })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = genre.name)
                                if (genre.otherNames.isNotEmpty()) {
                                    Text(
                                        text = genre.otherNames.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.secondaryItemAlpha(),
                                    )
                                }
                            }
                            Text(
                                text = genre.sourceCount.toString(),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.secondaryItemAlpha(),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .padding(horizontal = TabbedDialogPaddings.Horizontal)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                OutlinedButton(onClick = onDismissRequest, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(MR.strings.action_cancel))
                }
                Button(
                    onClick = { onSearch(selected) },
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(MR.strings.action_search))
                }
            }
        }
    }
}
