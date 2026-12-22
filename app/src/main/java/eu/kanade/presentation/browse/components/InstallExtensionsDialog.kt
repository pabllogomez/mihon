package eu.kanade.presentation.browse.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.ui.browse.extension.ExtensionUiModel
import mihon.domain.extension.model.ContentWarning
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

/**
 * Picks the languages and kinds of content whose extensions to install at once.
 *
 * @param extensionsByLanguage The extensions available to install, grouped under their language's header.
 * @param initialLanguages The languages selected when the dialog opens.
 * @param confirmsEachInstall Whether the installer asks the user to confirm every extension.
 * @param skippedPkgNames The extensions the user unchecked, which stay out of this and later installs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstallExtensionsDialog(
    extensionsByLanguage: Map<ExtensionUiModel.Header.Text, List<Extension.Available>>,
    initialLanguages: Set<String>,
    confirmsEachInstall: Boolean,
    skippedPkgNames: Set<String>,
    onSetSkipped: (pkgName: String, skipped: Boolean) -> Unit,
    onInstall: (List<Extension.Available>) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val languages = extensionsByLanguage.keys.map { it.lang }
    val contentWarnings = ContentWarning.entries.filter { contentWarning ->
        extensionsByLanguage.values.any { extensions -> extensions.any { it.contentWarning == contentWarning } }
    }
    var selectedLanguages by remember { mutableStateOf(initialLanguages) }
    var selectedContentWarnings by remember { mutableStateOf(contentWarnings.toSet()) }
    var showExtensions by remember { mutableStateOf(false) }

    val chosen = extensionsByLanguage
        .filterKeys { it.lang in selectedLanguages }
        .values
        .flatten()
        .filter { it.contentWarning in selectedContentWarnings }
        .distinctBy { it.apkUrl }
    val toInstall = chosen.filter { it.pkgName !in skippedPkgNames }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.ext_install_many)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                Text(
                    text = stringResource(MR.strings.ext_install_many_languages),
                    style = MaterialTheme.typography.titleSmall,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                    FilterChip(
                        selected = selectedLanguages.containsAll(languages),
                        onClick = {
                            selectedLanguages = if (selectedLanguages.containsAll(languages)) {
                                emptySet()
                            } else {
                                languages.toSet()
                            }
                        },
                        label = { Text(text = stringResource(MR.strings.ext_install_many_all_languages)) },
                    )
                    extensionsByLanguage.forEach { (header, extensions) ->
                        FilterChip(
                            selected = header.lang in selectedLanguages,
                            onClick = { selectedLanguages = selectedLanguages.toggle(header.lang) },
                            label = { Text(text = "${header.text} · ${extensions.size}") },
                        )
                    }
                }

                if (contentWarnings.size > 1) {
                    Text(
                        text = stringResource(MR.strings.ext_install_many_content),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                        contentWarnings.forEach { contentWarning ->
                            FilterChip(
                                selected = contentWarning in selectedContentWarnings,
                                onClick = {
                                    selectedContentWarnings = selectedContentWarnings.toggle(contentWarning)
                                },
                                label = { Text(text = stringResource(contentWarning.titleRes)) },
                            )
                        }
                    }
                }

                if (chosen.isNotEmpty()) {
                    TextButton(onClick = { showExtensions = !showExtensions }) {
                        val skippedCount = chosen.size - toInstall.size
                        Text(
                            text = if (skippedCount > 0) {
                                pluralStringResource(
                                    MR.plurals.ext_install_many_choose_skipped,
                                    skippedCount,
                                    skippedCount,
                                )
                            } else {
                                stringResource(MR.strings.ext_install_many_choose)
                            },
                        )
                    }
                    if (showExtensions) {
                        Text(
                            text = stringResource(MR.strings.ext_install_many_choose_summary),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.secondaryItemAlpha(),
                        )
                        chosen.sortedBy { it.name.lowercase() }.forEach { extension ->
                            val included = extension.pkgName !in skippedPkgNames
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSetSkipped(extension.pkgName, included) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = included,
                                    onCheckedChange = { onSetSkipped(extension.pkgName, !it) },
                                )
                                Text(
                                    text = extension.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }

                if (confirmsEachInstall) {
                    Text(
                        text = stringResource(MR.strings.ext_install_many_confirm_each),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.secondaryItemAlpha(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onInstall(toInstall)
                    onDismissRequest()
                },
                enabled = toInstall.isNotEmpty(),
            ) {
                Text(text = pluralStringResource(MR.plurals.ext_install_many_count, toInstall.size, toInstall.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

private val ContentWarning.titleRes
    get() = when (this) {
        ContentWarning.SAFE -> MR.strings.ext_content_warning_safe
        ContentWarning.MIXED -> MR.strings.ext_content_warning_mixed
        ContentWarning.NSFW -> MR.strings.ext_content_warning_nsfw
    }
