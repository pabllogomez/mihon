package eu.kanade.tachiyomi.ui.browse.extension

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.kanade.presentation.browse.ExtensionScreen
import eu.kanade.presentation.browse.PrivateExtensionUninstallDialog
import eu.kanade.presentation.browse.UnsupportedExtensionDialog
import eu.kanade.presentation.browse.components.InstallExtensionsDialog
import eu.kanade.presentation.browse.components.TestExtensionsDialog
import eu.kanade.presentation.browse.components.UninstallExtensionsDialog
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import eu.kanade.tachiyomi.util.system.isPackageInstalled
import mihon.core.navigation.ExtensionDetailsRoute
import mihon.core.navigation.ExtensionFilterRoute
import mihon.core.navigation.ExtensionStoresRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.WebViewRoute
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun extensionsTab(
    extensionsViewModel: ExtensionsViewModel,
): TabContent {
    val navigator = LocalNavigator.current
    val context = LocalContext.current

    val updatesCount by extensionsViewModel.updatesCount.collectAsStateWithLifecycle()
    var privateExtensionToUninstall by remember { mutableStateOf<Extension.Installed?>(null) }
    var showUnsupportedDialog by remember { mutableStateOf(false) }
    // The languages to preselect in the dialog that installs several extensions, while it's open
    var installManyLanguages by remember { mutableStateOf<Set<String>?>(null) }
    var showUninstallManyDialog by remember { mutableStateOf(false) }
    val installExtension = { extension: Extension.Available ->
        if (extension.libVersion in ExtensionLoader.SUPPORTED_LIB_VERSIONS) {
            extensionsViewModel.installExtension(extension)
        } else {
            showUnsupportedDialog = true
        }
    }

    return TabContent(
        titleRes = MR.strings.label_extensions,
        badgeNumber = updatesCount.takeIf { it > 0 },
        searchEnabled = true,
        actions = listOf(
            AppBar.OverflowAction(
                title = stringResource(MR.strings.ext_install_many),
                onClick = { installManyLanguages = emptySet() },
            ),
            AppBar.OverflowAction(
                title = stringResource(MR.strings.ext_test_installed),
                onClick = extensionsViewModel::testInstalledExtensions,
            ),
            AppBar.OverflowAction(
                title = stringResource(MR.strings.ext_uninstall_many),
                onClick = { showUninstallManyDialog = true },
            ),
            AppBar.OverflowAction(
                title = stringResource(MR.strings.action_filter),
                onClick = { navigator.push(ExtensionFilterRoute) },
            ),
            AppBar.OverflowAction(
                title = stringResource(MR.strings.extensionStores),
                onClick = { navigator.push(ExtensionStoresRoute) },
            ),
        ),
        content = { contentPadding, _ ->
            val state by extensionsViewModel.state.collectAsStateWithLifecycle()

            BackHandler(enabled = state.searchQuery != null) {
                extensionsViewModel.search(null)
            }

            ExtensionScreen(
                state = state,
                contentPadding = contentPadding,
                searchQuery = state.searchQuery,
                onLongClickItem = { extension ->
                    when (extension) {
                        is Extension.Available -> installExtension(extension)
                        is Extension.Installed -> {
                            if (context.isPackageInstalled(extension.pkgName)) {
                                extensionsViewModel.uninstallExtension(extension)
                            } else {
                                privateExtensionToUninstall = extension
                            }
                        }
                    }
                },
                onClickItemCancel = extensionsViewModel::cancelInstallUpdateExtension,
                onClickUpdateAll = extensionsViewModel::updateAllExtensions,
                onClickInstallAll = { lang -> installManyLanguages = setOf(lang) },
                onOpenWebView = { extension ->
                    extension.sources.getOrNull(0)?.let {
                        navigator.push(
                            WebViewRoute(
                                url = it.baseUrl,
                                initialTitle = it.name,
                                sourceId = it.id,
                            ),
                        )
                    }
                },
                onInstallExtension = installExtension,
                onOpenExtension = { navigator.push(ExtensionDetailsRoute(it.pkgName)) },
                onTrustExtension = { extensionsViewModel.trustExtension(it) },
                onUninstallExtension = { extensionsViewModel.uninstallExtension(it) },
                onUpdateExtension = extensionsViewModel::updateExtension,
                onRefresh = extensionsViewModel::findAvailableExtensions,
            )

            privateExtensionToUninstall?.let { extension ->
                PrivateExtensionUninstallDialog(
                    extension = extension,
                    onConfirm = {
                        extensionsViewModel.uninstallExtension(extension)
                    },
                    onDismissRequest = {
                        privateExtensionToUninstall = null
                    },
                )
            }

            installManyLanguages?.let { initialLanguages ->
                val skippedInBulkInstall by extensionsViewModel.skippedInBulkInstall.collectAsStateWithLifecycle()
                InstallExtensionsDialog(
                    extensionsByLanguage = state.installableByLanguage(),
                    initialLanguages = initialLanguages,
                    confirmsEachInstall = state.installer?.requiresSystemPermission == true,
                    skippedPkgNames = skippedInBulkInstall,
                    onSetSkipped = extensionsViewModel::setSkippedInBulkInstall,
                    onInstall = extensionsViewModel::installExtensions,
                    onDismissRequest = { installManyLanguages = null },
                )
            }

            val extensionTest by extensionsViewModel.extensionTest.collectAsStateWithLifecycle()
            extensionTest?.let { test ->
                TestExtensionsDialog(
                    test = test,
                    onUninstall = extensionsViewModel::uninstallExtensions,
                    onDismissRequest = extensionsViewModel::dismissExtensionTest,
                )
            }

            if (showUninstallManyDialog) {
                UninstallExtensionsDialog(
                    extensions = state.installed(),
                    onUninstall = extensionsViewModel::uninstallExtensions,
                    onDismissRequest = { showUninstallManyDialog = false },
                )
            }

            if (showUnsupportedDialog) {
                UnsupportedExtensionDialog(
                    onDismissRequest = { showUnsupportedDialog = false },
                )
            }
        },
    )
}

/** The extensions listed under each language that this version of the app can install. */
private fun ExtensionsViewModel.State.installableByLanguage():
    Map<ExtensionUiModel.Header.Text, List<Extension.Available>> {
    return items.entries
        .mapNotNull { (header, groupItems) ->
            if (header !is ExtensionUiModel.Header.Text) return@mapNotNull null
            val installable = groupItems
                .map { it.extension }
                .filterIsInstance<Extension.Available>()
                .filter { it.libVersion in ExtensionLoader.SUPPORTED_LIB_VERSIONS }
            header to installable
        }
        .filter { (_, installable) -> installable.isNotEmpty() }
        .toMap()
}

private fun ExtensionsViewModel.State.installed(): List<Extension.Installed> {
    return items.values
        .flatten()
        .map { it.extension }
        .filterIsInstance<Extension.Installed>()
        .distinctBy { it.pkgName }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}
