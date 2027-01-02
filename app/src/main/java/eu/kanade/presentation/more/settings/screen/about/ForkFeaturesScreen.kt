package eu.kanade.presentation.more.settings.screen.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.data.updater.GITHUB_REPO
import mihon.core.navigation.LocalNavigator
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** The features this fork adds to Mihon and how to use them. */
@Composable
fun ForkFeaturesScreen() {
    val navigator = LocalNavigator.current
    val uriHandler = LocalUriHandler.current
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.fork_features),
                navigateUp = navigator::pop,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        ScrollbarLazyColumn(contentPadding = contentPadding) {
            item {
                Column(modifier = Modifier.padding(MaterialTheme.padding.medium)) {
                    Text(
                        text = stringResource(MR.strings.fork_features_summary),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { uriHandler.openUri("https://github.com/$GITHUB_REPO") }) {
                        Text(text = "github.com/$GITHUB_REPO")
                    }
                }
            }
            features.forEach { (title, howTo) ->
                item {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = MaterialTheme.padding.medium,
                            vertical = MaterialTheme.padding.small,
                        ),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
                    ) {
                        Text(
                            text = stringResource(title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(howTo),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

private val features: List<Pair<StringResource, StringResource>> = listOf(
    MR.strings.fork_feature_other_names_title to MR.strings.fork_feature_other_names_how,
    MR.strings.fork_feature_genre_search_title to MR.strings.fork_feature_genre_search_how,
    MR.strings.fork_feature_author_search_title to MR.strings.fork_feature_author_search_how,
    MR.strings.fork_feature_scanlator_groups_title to MR.strings.fork_feature_scanlator_groups_how,
    MR.strings.fork_feature_favorite_scan_groups_title to MR.strings.fork_feature_favorite_scan_groups_how,
    MR.strings.fork_feature_open_in_mangadex_title to MR.strings.fork_feature_open_in_mangadex_how,
    MR.strings.fork_feature_reading_stats_title to MR.strings.fork_feature_reading_stats_how,
    MR.strings.fork_feature_anilist_browse_title to MR.strings.fork_feature_anilist_browse_how,
    MR.strings.fork_feature_skip_extensions_title to MR.strings.fork_feature_skip_extensions_how,
    MR.strings.fork_feature_tracker_import_title to MR.strings.fork_feature_tracker_import_how,
    MR.strings.fork_feature_track_library_title to MR.strings.fork_feature_track_library_how,
    MR.strings.fork_feature_open_animation_title to MR.strings.fork_feature_open_animation_how,
    MR.strings.fork_feature_page_curl_title to MR.strings.fork_feature_page_curl_how,
    MR.strings.fork_feature_cloudflare_title to MR.strings.fork_feature_cloudflare_how,
    MR.strings.fork_feature_other_sources_title to MR.strings.fork_feature_other_sources_how,
    MR.strings.fork_feature_missing_badge_title to MR.strings.fork_feature_missing_badge_how,
    MR.strings.fork_feature_merge_title to MR.strings.fork_feature_merge_how,
    MR.strings.fork_feature_organize_title to MR.strings.fork_feature_organize_how,
    MR.strings.fork_feature_volume_cover_title to MR.strings.fork_feature_volume_cover_how,
    MR.strings.fork_feature_title_menu_title to MR.strings.fork_feature_title_menu_how,
    MR.strings.fork_feature_tracking_title to MR.strings.fork_feature_tracking_how,
    MR.strings.fork_feature_secret_title to MR.strings.fork_feature_secret_how,
    MR.strings.fork_feature_extensions_title to MR.strings.fork_feature_extensions_how,
)
