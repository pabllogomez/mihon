package eu.kanade.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mihon.data.mangadex.ScanGroup
import mihon.feature.scangroups.key
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.roundedfilled.Favorite
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** Scanlation groups to open, each with a heart to favourite it. */
@Composable
fun ScanGroupList(
    groups: List<ScanGroup>,
    favoriteKeys: Set<String>,
    onGroupClick: (ScanGroup) -> Unit,
    onToggleFavorite: (ScanGroup) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 480.dp,
    horizontalPadding: Dp = 0.dp,
) {
    LazyColumn(modifier = modifier.heightIn(max = maxHeight)) {
        items(groups, key = { it.key }) { group ->
            val isFavorite = group.key in favoriteKeys
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onGroupClick(group) }
                    .padding(start = horizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onToggleFavorite(group) }) {
                    Icon(
                        imageVector = if (isFavorite) {
                            MaterialSymbols.RoundedFilled.Favorite
                        } else {
                            MaterialSymbols.Rounded.Favorite
                        },
                        contentDescription = stringResource(
                            if (isFavorite) MR.strings.scan_group_unfavorite else MR.strings.scan_group_favorite,
                        ),
                        tint = if (isFavorite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}
