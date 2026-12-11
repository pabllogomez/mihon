package eu.kanade.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import eu.kanade.tachiyomi.ui.manga.MangaCoverViewModel.VolumeCoverPicker
import mihon.data.mangadex.MangaDex
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun VolumeCoverDialog(
    picker: VolumeCoverPicker,
    onSeriesClick: (MangaDex.Series) -> Unit,
    onCoverClick: (MangaDex.VolumeCover) -> Unit,
    onDismissRequest: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            val title = if (picker is VolumeCoverPicker.ChoosingSeries && picker.candidates.isNotEmpty()) {
                MR.strings.volume_covers_choose_series
            } else {
                MR.strings.action_volume_cover
            }
            Text(text = stringResource(title))
        },
        text = {
            when (picker) {
                VolumeCoverPicker.Loading -> {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is VolumeCoverPicker.ChoosingSeries -> {
                    if (picker.candidates.isEmpty()) {
                        Text(text = stringResource(MR.strings.volume_covers_not_found))
                    } else {
                        SeriesList(picker.candidates, onSeriesClick)
                    }
                }
                is VolumeCoverPicker.ChoosingCover -> {
                    if (picker.covers.isEmpty()) {
                        Text(text = stringResource(MR.strings.volume_covers_not_found))
                    } else {
                        CoverGrid(picker.covers, onCoverClick)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
private fun SeriesList(
    candidates: List<MangaDex.Series>,
    onSeriesClick: (MangaDex.Series) -> Unit,
) {
    LazyColumn(modifier = Modifier.heightIn(max = 480.dp)) {
        items(candidates, key = { it.id }) { series ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSeriesClick(series) }
                    .padding(vertical = MaterialTheme.padding.small),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MangaCover.Book(data = mangaDexImage(series.coverUrl), modifier = Modifier.width(48.dp))
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun mangaDexImage(url: String?): ImageRequest {
    val context = LocalContext.current
    return remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .httpHeaders(NetworkHeaders.Builder().set("User-Agent", MangaDex.USER_AGENT).build())
            .build()
    }
}

@Composable
private fun CoverGrid(
    covers: List<MangaDex.VolumeCover>,
    onCoverClick: (MangaDex.VolumeCover) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 96.dp),
        modifier = Modifier.heightIn(max = 480.dp),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        items(covers, key = { it.url }) { cover ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MangaCover.Book(
                    data = mangaDexImage(cover.thumbnailUrl),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onCoverClick(cover) },
                )
                Text(
                    text = listOfNotNull(
                        cover.volume?.let { stringResource(MR.strings.chapter_volume_short, it) },
                        cover.language,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}
