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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.manga.RelatedWorksKind
import eu.kanade.tachiyomi.data.track.model.RelatedWork
import eu.kanade.tachiyomi.ui.manga.MangaViewModel.RelatedWorksStep
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.SECONDARY_ALPHA
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun RelatedWorksDialog(
    kind: RelatedWorksKind,
    step: RelatedWorksStep,
    onSeriesClick: (RelatedWork) -> Unit,
    onWorkClick: (RelatedWork) -> Unit,
    onDismissRequest: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            val isChoosingSeries = step is RelatedWorksStep.ChoosingSeries && step.candidates.isNotEmpty()
            val title = when {
                isChoosingSeries -> MR.strings.which_series_is_entry
                kind == RelatedWorksKind.SIMILAR -> MR.strings.action_similar_works
                else -> MR.strings.action_same_author_works
            }
            Text(text = stringResource(title))
        },
        text = {
            when (step) {
                RelatedWorksStep.Loading -> {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                RelatedWorksStep.Failed -> Text(text = stringResource(MR.strings.related_works_error))
                is RelatedWorksStep.ChoosingSeries -> WorkList(step.candidates, onSeriesClick)
                is RelatedWorksStep.Works -> WorkList(step.works, onWorkClick)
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
private fun WorkList(
    works: List<RelatedWork>,
    onWorkClick: (RelatedWork) -> Unit,
) {
    if (works.isEmpty()) {
        Text(text = stringResource(MR.strings.related_works_not_found))
        return
    }
    LazyColumn(modifier = Modifier.heightIn(max = 480.dp)) {
        items(works, key = { it.id }) { work ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onWorkClick(work) }
                    .padding(vertical = MaterialTheme.padding.small),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MangaCover.Book(data = work.coverUrl, modifier = Modifier.width(48.dp))
                Column {
                    Text(
                        text = work.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    work.year?.let {
                        Text(
                            text = "$it",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = SECONDARY_ALPHA),
                        )
                    }
                }
            }
        }
    }
}
