package eu.kanade.presentation.browse.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.components.TabbedDialogPaddings
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.data.track.model.TitleSearchResult
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

/**
 * Asks which series [query] refers to, so sources can be searched with all of its names.
 * Choosing nothing ([onChoose] with null) searches with [query] alone.
 */
@Composable
fun ChooseSeriesDialog(
    query: String,
    series: List<TitleSearchResult>,
    onChoose: (TitleSearchResult?) -> Unit,
) {
    AdaptiveSheet(onDismissRequest = { onChoose(null) }) {
        Column(
            modifier = Modifier.padding(vertical = TabbedDialogPaddings.Vertical),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text(
                text = stringResource(MR.strings.choose_series_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal),
            )
            Text(
                text = stringResource(MR.strings.choose_series_summary),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = TabbedDialogPaddings.Horizontal),
            )

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(vertical = MaterialTheme.padding.small),
            ) {
                items(series) { item ->
                    SeriesItem(series = item, onClick = { onChoose(item) })
                }
            }

            OutlinedButton(
                onClick = { onChoose(null) },
                modifier = Modifier
                    .padding(horizontal = TabbedDialogPaddings.Horizontal)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(MR.strings.choose_series_only_query, query),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SeriesItem(
    series: TitleSearchResult,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = TabbedDialogPaddings.Horizontal, vertical = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        MangaCover.Book(
            data = series.coverUrl,
            modifier = Modifier.height(96.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
            Text(
                text = series.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (series.year != null) {
                Text(
                    text = series.year.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.secondaryItemAlpha(),
                )
            }
            val otherTitles = series.titles.filter { it != series.title }
            if (otherTitles.isNotEmpty()) {
                Text(
                    text = otherTitles.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.secondaryItemAlpha(),
                )
            }
        }
    }
}
