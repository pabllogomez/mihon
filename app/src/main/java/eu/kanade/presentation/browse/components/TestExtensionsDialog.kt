package eu.kanade.presentation.browse.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.ui.browse.extension.ExtensionTest
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

/** Shows the progress of [test] and offers to uninstall the extensions that failed it, all ticked at first. */
@Composable
fun TestExtensionsDialog(
    test: ExtensionTest,
    onUninstall: (List<Extension.Installed>) -> Unit,
    onDismissRequest: () -> Unit,
) {
    // Failures keep arriving while the test runs, so the ones left out are tracked rather than the ones ticked
    var unselectedPkgNames by remember { mutableStateOf(emptySet<String>()) }
    val selected = test.failures
        .map { it.extension }
        .filter { it.pkgName !in unselectedPkgNames }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.ext_test_installed)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                if (!test.isDone) {
                    Text(text = stringResource(MR.strings.ext_test_progress, test.tested, test.total))
                    LinearProgressIndicator(
                        progress = { if (test.total == 0) 0f else test.tested / test.total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (test.failures.isEmpty()) {
                    Text(text = stringResource(MR.strings.ext_test_all_working))
                }

                if (test.failures.isNotEmpty()) {
                    Text(text = stringResource(MR.strings.ext_test_failed))
                    Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        test.failures.forEach { failure ->
                            val pkgName = failure.extension.pkgName
                            CheckboxRow(
                                checked = pkgName !in unselectedPkgNames,
                                onCheckedChange = {
                                    unselectedPkgNames = if (pkgName in unselectedPkgNames) {
                                        unselectedPkgNames - pkgName
                                    } else {
                                        unselectedPkgNames + pkgName
                                    }
                                },
                            ) {
                                ExtensionIcon(extension = failure.extension, modifier = Modifier.size(32.dp))
                                ExtensionName(extension = failure.extension, detail = failure.reason)
                            }
                        }
                    }
                    Text(
                        text = stringResource(MR.strings.ext_test_failures_may_pass),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.secondaryItemAlpha(),
                    )
                }
            }
        },
        confirmButton = {
            if (test.failures.isNotEmpty()) {
                TextButton(
                    onClick = {
                        onUninstall(selected)
                        onDismissRequest()
                    },
                    enabled = selected.isNotEmpty(),
                ) {
                    Text(
                        text = pluralStringResource(MR.plurals.ext_uninstall_many_count, selected.size, selected.size),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_close))
            }
        },
    )
}
