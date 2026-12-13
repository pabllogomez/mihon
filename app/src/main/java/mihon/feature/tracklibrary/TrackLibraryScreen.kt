package mihon.feature.tracklibrary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.more.settings.screen.SettingsTrackingScreen
import eu.kanade.presentation.more.settings.screen.openSettings
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.feature.tracklibrary.TrackLibraryViewModel.Entry
import mihon.feature.tracklibrary.TrackLibraryViewModel.Progress
import mihon.feature.tracklibrary.TrackLibraryViewModel.Result
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Deselect
import mihon.icons.materialsymbols.rounded.SelectAll
import mihon.icons.materialsymbols.rounded.Sync
import mihon.presentation.core.util.isTabletUi
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.secondaryItemAlpha

@Composable
fun TrackLibraryScreen() {
    val navigator = LocalNavigator.current
    val isTabletUi = isTabletUi()
    val viewModel = metroViewModel<TrackLibraryViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.track_library_title),
                navigateUp = navigator::pop,
                actions = {
                    if (state.shownEntries.isNotEmpty()) {
                        IconButton(onClick = { viewModel.selectAll(true) }) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.SelectAll,
                                contentDescription = stringResource(MR.strings.action_select_all),
                            )
                        }
                        IconButton(onClick = { viewModel.selectAll(false) }) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Deselect,
                                contentDescription = stringResource(MR.strings.migrationConfigScreen_selectNoneLabel),
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            if (state.shownEntries.isNotEmpty()) {
                BottomBar(
                    state = state,
                    onSearch = viewModel::searchTrackers,
                    onTrack = viewModel::trackFound,
                )
            }
        },
    ) { paddingValues ->
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(paddingValues))
            state.trackers.isEmpty() -> EmptyScreen(
                stringRes = MR.strings.tracker_import_no_trackers,
                modifier = Modifier.padding(paddingValues),
                actions = listOf(
                    EmptyScreenAction(
                        stringRes = MR.strings.tracker_import_log_in,
                        icon = MaterialSymbols.Rounded.Sync,
                        onClick = { navigator.openSettings(SettingsTrackingScreen, isTabletUi) },
                    ),
                ),
            )
            else -> LazyColumn(contentPadding = paddingValues) {
                item(key = "header") {
                    Header(
                        state = state,
                        onToggleTracker = viewModel::toggleTracker,
                    )
                }
                if (state.shownEntries.isEmpty()) {
                    item(key = "nothing") {
                        Text(
                            text = stringResource(MR.strings.track_library_nothing),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(MaterialTheme.padding.medium),
                        )
                    }
                }
                items(state.shownEntries, key = { it.manga.id }) { entry ->
                    EntryItem(
                        entry = entry,
                        trackers = state.trackers.filter { it.id in state.selectedTrackerIds },
                        onToggle = { viewModel.toggleEntry(entry.manga.id) },
                        onClick = { navigator.push(MangaRoute(entry.manga.id)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(
    state: TrackLibraryViewModel.State,
    onToggleTracker: (Long) -> Unit,
) {
    Column(
        modifier = Modifier.padding(MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Text(
            text = stringResource(MR.strings.track_library_summary),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.secondaryItemAlpha(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
            state.trackers.forEach { tracker ->
                FilterChip(
                    selected = tracker.id in state.selectedTrackerIds,
                    onClick = { onToggleTracker(tracker.id) },
                    label = { Text(text = tracker.name) },
                )
            }
        }
    }
}

@Composable
private fun EntryItem(
    entry: Entry,
    trackers: List<TrackLibraryViewModel.TrackerOption>,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = MaterialTheme.padding.small, vertical = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = entry.selected,
            onCheckedChange = { onToggle() },
        )
        MangaCover.Book(
            data = entry.manga.asMangaCover(),
            modifier = Modifier.height(80.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = entry.manga.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            trackers
                .filter { it.id in entry.untrackedTrackerIds }
                .forEach { tracker -> ResultLine(tracker.name, entry.results[tracker.id]) }
        }
    }
}

@Composable
private fun ResultLine(trackerName: String, result: Result?) {
    val resultText = when (result) {
        null -> null
        Result.Searching -> stringResource(MR.strings.track_library_looking)
        is Result.Found -> result.match.title
        Result.NotFound -> stringResource(MR.strings.track_library_not_found)
        Result.Tracking -> stringResource(MR.strings.track_library_tracking_one)
        Result.Tracked -> stringResource(MR.strings.track_library_tracked)
    }
    val color = when (result) {
        null -> MaterialTheme.colorScheme.onSurfaceVariant
        Result.NotFound -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    Text(
        text = if (resultText ==
            null
        ) {
            trackerName
        } else {
            stringResource(MR.strings.track_library_result, trackerName, resultText)
        },
        style = MaterialTheme.typography.bodySmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BottomBar(
    state: TrackLibraryViewModel.State,
    onSearch: () -> Unit,
    onTrack: () -> Unit,
) {
    val selectedEntries = state.shownEntries.filter { it.selected }
    val canSearch = selectedEntries.any { it.pendingTrackerIds(state.selectedTrackerIds).isNotEmpty() }
    val foundCount = selectedEntries.sumOf { entry ->
        entry.results.count { (trackerId, result) -> trackerId in state.selectedTrackerIds && result is Result.Found }
    }
    val progress = state.progress

    Surface(tonalElevation = 3.dp) {
        Column(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            if (progress != null) {
                val label = when (progress.kind) {
                    Progress.Kind.SEARCHING -> MR.strings.track_library_searching
                    Progress.Kind.TRACKING -> MR.strings.track_library_tracking
                }
                Text(
                    text = stringResource(label, progress.done + 1, progress.total),
                    style = MaterialTheme.typography.bodySmall,
                )
                LinearProgressIndicator(
                    progress = { progress.done.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                OutlinedButton(
                    onClick = onSearch,
                    enabled = progress == null && canSearch,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(MR.strings.track_library_search))
                }
                Button(
                    onClick = onTrack,
                    enabled = progress == null && foundCount > 0,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(MR.strings.track_library_track, foundCount))
                }
            }
        }
    }
}
