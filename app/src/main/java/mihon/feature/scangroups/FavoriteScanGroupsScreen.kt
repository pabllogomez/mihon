package mihon.feature.scangroups

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.ScanGroupList
import eu.kanade.presentation.manga.components.messageRes
import eu.kanade.tachiyomi.util.system.toast
import mihon.core.navigation.BrowseSourceRoute
import mihon.core.navigation.LocalNavigator
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen

@Composable
fun FavoriteScanGroupsScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val viewModel = metroViewModel<FavoriteScanGroupsViewModel>()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val opening by viewModel.opening.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()

    LaunchedEffect(result) {
        when (val current = result ?: return@LaunchedEffect) {
            is GroupWorksResult.Found -> {
                navigator.push(BrowseSourceRoute(current.works.sourceId, "grp:${current.works.groupId}"))
            }
            is GroupWorksResult.Failed -> context.toast(current.reason.messageRes)
        }
        viewModel.consumeResult()
    }

    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.favorite_scan_groups),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        val favorites = groups ?: return@Scaffold
        Column(modifier = Modifier.padding(paddingValues)) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (opening != null) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            if (favorites.isEmpty()) {
                EmptyScreen(
                    stringRes = MR.strings.favorite_scan_groups_empty,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                ScanGroupList(
                    groups = favorites,
                    // Every listed group is a favourite
                    favoriteKeys = favorites.mapTo(HashSet()) { it.key },
                    onGroupClick = viewModel::open,
                    onToggleFavorite = viewModel::toggleFavorite,
                    maxHeight = Dp.Infinity,
                    horizontalPadding = MaterialTheme.padding.medium,
                )
            }
        }
    }
}
