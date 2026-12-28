package eu.kanade.presentation.manga.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.ui.manga.MangaViewModel.ScanlatorsError
import eu.kanade.tachiyomi.ui.manga.MangaViewModel.ScanlatorsStep
import mihon.data.mangadex.ScanGroup
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.TextButton
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ScanlatorsDialog(
    step: ScanlatorsStep,
    onGroupClick: (ScanGroup) -> Unit,
    onDismissRequest: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.scanlator_groups)) },
        text = {
            when (step) {
                ScanlatorsStep.Loading,
                is ScanlatorsStep.Resolving,
                -> Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                ScanlatorsStep.Empty -> Text(text = stringResource(MR.strings.no_scanlators_found))
                is ScanlatorsStep.Failed -> Text(text = stringResource(step.reason.messageRes))
                is ScanlatorsStep.Groups -> GroupList(step.groups, onGroupClick)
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
private fun GroupList(
    groups: List<ScanGroup>,
    onGroupClick: (ScanGroup) -> Unit,
) {
    LazyColumn(modifier = Modifier.heightIn(max = 480.dp)) {
        items(groups, key = { it.name.lowercase() }) { group ->
            Text(
                text = group.name,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onGroupClick(group) }
                    .padding(vertical = MaterialTheme.padding.small),
            )
        }
    }
}

private val ScanlatorsError.messageRes: StringResource
    get() = when (this) {
        ScanlatorsError.GROUP_NOT_FOUND -> MR.strings.scanlator_group_not_found
        ScanlatorsError.SOURCE_MISSING -> MR.strings.mangadex_extension_missing
        ScanlatorsError.LOAD_FAILED -> MR.strings.scanlator_groups_error
    }
