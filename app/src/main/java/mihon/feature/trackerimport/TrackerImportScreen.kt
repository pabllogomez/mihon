package mihon.feature.trackerimport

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
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.more.settings.screen.SettingsTrackingScreen
import eu.kanade.presentation.more.settings.screen.openSettings
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.core.navigation.GlobalSearchRoute
import mihon.core.navigation.LocalNavigator
import mihon.feature.trackerimport.TrackerImportViewModel.Progress
import mihon.feature.trackerimport.TrackerImportViewModel.Result
import mihon.feature.trackerimport.TrackerImportViewModel.Work
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Deselect
import mihon.icons.materialsymbols.rounded.SelectAll
import mihon.icons.materialsymbols.rounded.Sync
import mihon.presentation.core.util.isTabletUi
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.secondaryItemAlpha

@Composable
fun TrackerImportScreen() {
    val navigator = LocalNavigator.current
    val isTabletUi = isTabletUi()
    val viewModel = metroViewModel<TrackerImportViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.tracker_import_title),
                navigateUp = navigator::pop,
                actions = {
                    if (state.shownWorks.isNotEmpty()) {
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
            if (state.shownWorks.isNotEmpty()) {
                BottomBar(
                    state = state,
                    onSearch = viewModel::searchSources,
                    onAdd = viewModel::addFound,
                )
            }
        },
    ) { paddingValues ->
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(paddingValues))
            !state.hasListingTrackers -> EmptyScreen(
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
                        onToggleStatus = viewModel::toggleStatus,
                    )
                }
                if (state.shownWorks.isEmpty()) {
                    item(key = "nothing") {
                        Text(
                            text = stringResource(MR.strings.tracker_import_nothing),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(MaterialTheme.padding.medium),
                        )
                    }
                }
                items(state.shownWorks, key = { it.key }) { work ->
                    WorkItem(
                        work = work,
                        onToggle = { viewModel.toggleWork(work.key) },
                        onClick = {
                            navigator.push(GlobalSearchRoute(searchQuery = work.title, searchTitles = work.titles))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(
    state: TrackerImportViewModel.State,
    onToggleStatus: (StringResource) -> Unit,
) {
    Column(
        modifier = Modifier.padding(MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Text(
            text = stringResource(MR.strings.tracker_import_summary),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.secondaryItemAlpha(),
        )
        state.failedTrackers.forEach { trackerName ->
            Text(
                text = stringResource(MR.strings.tracker_import_failed, trackerName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
            state.statuses.forEach { status ->
                FilterChip(
                    selected = status in state.selectedStatuses,
                    onClick = { onToggleStatus(status) },
                    label = { Text(text = stringResource(status)) },
                )
            }
        }
    }
}

@Composable
private fun WorkItem(
    work: Work,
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
            checked = work.selected,
            onCheckedChange = { onToggle() },
            enabled = work.result != Result.Added,
        )
        MangaCover.Book(
            data = work.coverUrl,
            modifier = Modifier.height(80.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = work.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val statusNames = work.statuses.map { stringResource(it) }
            Text(
                text = (work.trackEntries.map { it.trackerName } + statusNames).distinct().joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.secondaryItemAlpha(),
            )
            if (work.lastChapterRead > 0) {
                Text(
                    text = stringResource(MR.strings.tracker_import_progress, formatChapter(work.lastChapterRead)),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.secondaryItemAlpha(),
                )
            }
            ResultLine(work.result)
        }
    }
}

@Composable
private fun ResultLine(result: Result) {
    val text = when (result) {
        Result.NotSearched -> return
        Result.Searching -> stringResource(MR.strings.tracker_import_looking)
        Result.NotFound -> stringResource(MR.strings.tracker_import_not_found)
        Result.Adding -> stringResource(MR.strings.tracker_import_add_progress)
        Result.Added -> stringResource(MR.strings.tracker_import_added)
        is Result.Found -> {
            val match = result.match
            val sourceName = stringResource(
                MR.strings.tracker_import_found,
                match.source.name,
                LocaleHelper.getLocalizedDisplayName(match.source.lang),
            )
            val chapters = pluralStringResource(MR.plurals.manga_num_chapters, match.chapterCount, match.chapterCount)
            "$sourceName · $chapters"
        }
    }
    val color = when (result) {
        Result.NotFound -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BottomBar(
    state: TrackerImportViewModel.State,
    onSearch: () -> Unit,
    onAdd: () -> Unit,
) {
    val selectedWorks = state.shownWorks.filter { it.selected }
    val canSearch = selectedWorks.any { it.result.canSearch }
    val foundCount = selectedWorks.count { it.result is Result.Found }
    val progress = state.progress

    Surface(tonalElevation = 3.dp) {
        Column(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            if (progress != null) {
                val label = when (progress.kind) {
                    Progress.Kind.SEARCHING -> MR.strings.tracker_import_searching
                    Progress.Kind.ADDING -> MR.strings.tracker_import_adding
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
                    Text(text = stringResource(MR.strings.tracker_import_search))
                }
                Button(
                    onClick = onAdd,
                    enabled = progress == null && foundCount > 0,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = stringResource(MR.strings.tracker_import_add, foundCount))
                }
            }
        }
    }
}

private fun formatChapter(chapter: Double): String {
    val wholeChapter = chapter.toLong()
    return if (chapter == wholeChapter.toDouble()) wholeChapter.toString() else chapter.toString()
}
