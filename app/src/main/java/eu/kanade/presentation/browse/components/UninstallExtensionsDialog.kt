package eu.kanade.presentation.browse.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.util.system.LocaleHelper
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

/** Lists the installed extensions with a checkbox each, to uninstall the ones picked at once. */
@Composable
fun UninstallExtensionsDialog(
    extensions: List<Extension.Installed>,
    onUninstall: (List<Extension.Installed>) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var selectedPkgNames by remember { mutableStateOf(emptySet<String>()) }
    val selected = extensions.filter { it.pkgName in selectedPkgNames }
    val allSelected = extensions.isNotEmpty() && selected.size == extensions.size

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.ext_uninstall_many)) },
        text = {
            Column {
                CheckboxRow(
                    checked = allSelected,
                    onCheckedChange = {
                        selectedPkgNames = if (allSelected) emptySet() else extensions.mapTo(HashSet()) { it.pkgName }
                    },
                ) {
                    Text(
                        text = stringResource(MR.strings.action_select_all),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                HorizontalDivider()
                Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    extensions.forEach { extension ->
                        CheckboxRow(
                            checked = extension.pkgName in selectedPkgNames,
                            onCheckedChange = {
                                selectedPkgNames = if (extension.pkgName in selectedPkgNames) {
                                    selectedPkgNames - extension.pkgName
                                } else {
                                    selectedPkgNames + extension.pkgName
                                }
                            },
                        ) {
                            ExtensionIcon(extension = extension, modifier = Modifier.size(32.dp))
                            ExtensionName(extension = extension)
                        }
                    }
                }
                if (selected.any { it.isShared }) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(MR.strings.ext_uninstall_many_confirm_each),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .padding(top = MaterialTheme.padding.small)
                            .secondaryItemAlpha(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onUninstall(selected)
                    onDismissRequest()
                },
                enabled = selected.isNotEmpty(),
            ) {
                Text(text = pluralStringResource(MR.plurals.ext_uninstall_many_count, selected.size, selected.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
internal fun CheckboxRow(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onCheckedChange() })
        content()
    }
}

@Composable
internal fun ExtensionName(extension: Extension.Installed, detail: String? = null) {
    val context = LocalContext.current
    Column {
        Text(
            text = extension.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = LocaleHelper.getSourceDisplayName(extension.lang, context),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            modifier = Modifier.secondaryItemAlpha(),
        )
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
