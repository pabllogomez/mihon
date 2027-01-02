package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import mihon.icons.materialsymbols.rounded.KeyboardArrowUp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.TextButton
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

private val ALL_TABS: List<TopLevelRoute> = listOf(
    TopLevelRoute.Library,
    TopLevelRoute.Updates,
    TopLevelRoute.History,
    TopLevelRoute.Browse,
    TopLevelRoute.ReadingStats,
    TopLevelRoute.More,
)

/** What each tab is saved as in [eu.kanade.domain.ui.UiPreferences.homeTabOrder], which outlives renaming them. */
private val TopLevelRoute.orderKey: String
    get() = when (this) {
        TopLevelRoute.Library -> "library"
        TopLevelRoute.Updates -> "updates"
        TopLevelRoute.History -> "history"
        TopLevelRoute.Browse -> "browse"
        TopLevelRoute.ReadingStats -> "reading_stats"
        TopLevelRoute.More -> "more"
    }

/** The home screen's tabs in [order], with those it doesn't name after them in their default order. */
fun homeTabs(order: String, showReadingStats: Boolean): List<TopLevelRoute> {
    val keys = order.split(',')
    return ALL_TABS
        .filter { showReadingStats || it != TopLevelRoute.ReadingStats }
        .sortedBy { tab -> keys.indexOf(tab.orderKey).takeIf { it >= 0 } ?: Int.MAX_VALUE }
}

@Composable
fun HomeTabOrderDialog(
    order: String,
    showReadingStats: Boolean,
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var tabs by remember { mutableStateOf(homeTabs(order, showReadingStats)) }

    fun move(index: Int, offset: Int) {
        tabs = tabs.toMutableList().apply { add(index + offset, removeAt(index)) }
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.pref_home_tab_order)) },
        text = {
            Column {
                tabs.forEachIndexed { index, tab ->
                    val options = tab.options(isSelected = false)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painter = options.icon, contentDescription = null)
                        Text(
                            text = options.title,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = MaterialTheme.padding.medium),
                        )
                        IconButton(onClick = { move(index, -1) }, enabled = index > 0) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.KeyboardArrowUp,
                                contentDescription = stringResource(MR.strings.action_move_up),
                            )
                        }
                        IconButton(onClick = { move(index, 1) }, enabled = index < tabs.lastIndex) {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(MR.strings.action_move_down),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(orderOf(tabs)) }) {
                Text(text = stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = { tabs = homeTabs("", showReadingStats) }) {
                Text(text = stringResource(MR.strings.action_reset))
            }
        },
    )
}

// The hidden statistics tab keeps its place among the others, so turning it back on puts it where it was
internal fun orderOf(shownTabs: List<TopLevelRoute>): String {
    val hidden = ALL_TABS.filter { it !in shownTabs }
    val ordered = shownTabs.toMutableList()
    hidden.forEach { tab -> ordered.add(ALL_TABS.indexOf(tab).coerceAtMost(ordered.size), tab) }
    return ordered.joinToString(",") { it.orderKey }
}
