package eu.kanade.tachiyomi.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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

private val DEFAULT_HIDDEN_TABS = setOf(TopLevelRoute.ReadingStats)

/**
 * What each tab is saved as in [eu.kanade.domain.ui.UiPreferences.homeTabOrder] and
 * [eu.kanade.domain.ui.UiPreferences.hiddenHomeTabs], which outlives renaming them.
 */
private val TopLevelRoute.key: String
    get() = when (this) {
        TopLevelRoute.Library -> "library"
        TopLevelRoute.Updates -> "updates"
        TopLevelRoute.History -> "history"
        TopLevelRoute.Browse -> "browse"
        TopLevelRoute.ReadingStats -> "reading_stats"
        TopLevelRoute.More -> "more"
    }

// More holds the settings, so hiding it would leave no way to show the tabs again
private val TopLevelRoute.canHide: Boolean
    get() = this != TopLevelRoute.More

/** Every tab in [order], with those it doesn't name after them in their default order. */
private fun orderedTabs(order: String): List<TopLevelRoute> {
    val keys = order.split(',')
    return ALL_TABS.sortedBy { tab -> keys.indexOf(tab.key).takeIf { it >= 0 } ?: Int.MAX_VALUE }
}

/** The tabs the bottom bar shows, in [order] and without the [hidden] ones. */
fun homeTabs(order: String, hidden: Set<String>): List<TopLevelRoute> {
    return orderedTabs(order).filter { !it.canHide || it.key !in hidden }
}

@Composable
fun HomeTabOrderDialog(
    order: String,
    hidden: Set<String>,
    onDismissRequest: () -> Unit,
    onConfirm: (order: String, hidden: Set<String>) -> Unit,
) {
    var tabs by remember { mutableStateOf(orderedTabs(order)) }
    var hiddenTabs by remember { mutableStateOf(ALL_TABS.filter { it.key in hidden }.toSet()) }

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
                    val isShown = tab !in hiddenTabs
                    val toggle = {
                        hiddenTabs = if (isShown) hiddenTabs + tab else hiddenTabs - tab
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = tab.canHide, onClick = toggle),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = isShown, onCheckedChange = { toggle() }, enabled = tab.canHide)
                        Icon(painter = options.icon, contentDescription = null)
                        Text(
                            text = options.title,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = MaterialTheme.padding.small),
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
            TextButton(
                onClick = {
                    onConfirm(tabs.joinToString(",") { it.key }, hiddenTabs.mapTo(HashSet()) { it.key })
                },
            ) {
                Text(text = stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    tabs = ALL_TABS
                    hiddenTabs = DEFAULT_HIDDEN_TABS
                },
            ) {
                Text(text = stringResource(MR.strings.action_reset))
            }
        },
    )
}
