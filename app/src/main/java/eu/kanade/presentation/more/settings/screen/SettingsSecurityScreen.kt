package eu.kanade.presentation.more.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.core.security.PrivacyPreferences
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil.authenticate
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil.isAuthenticationSupported
import eu.kanade.tachiyomi.util.system.telemetryIncluded
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import mihon.app.di.appGraph
import mihon.feature.secretarea.CreateSecretPinDialog
import mihon.feature.secretarea.VerifySecretPinDialog
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Serializable
data object SettingsSecurityScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.pref_category_security

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val securityPreferences = remember { context.appGraph.securityPreferences }
        val privacyPreferences = remember { context.appGraph.privacyPreferences }
        return buildList(3) {
            add(getSecurityGroup(securityPreferences))
            add(getSecretAreaGroup())
            if (!telemetryIncluded) return@buildList
            add(getFirebaseGroup(privacyPreferences))
        }
    }

    @Composable
    private fun getSecurityGroup(
        securityPreferences: SecurityPreferences,
    ): Preference.PreferenceGroup {
        val context = LocalContext.current
        val authSupported = remember { context.isAuthenticationSupported() }
        val useAuthPref = securityPreferences.useAuthenticator
        val useAuth by useAuthPref.collectAsState()

        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.pref_security),
            preferenceItems = listOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = useAuthPref,
                    title = stringResource(MR.strings.lock_with_biometrics),
                    visible = authSupported,
                    onValueChanged = {
                        (context as FragmentActivity).authenticate(
                            title = context.stringResource(MR.strings.lock_with_biometrics),
                        )
                    },
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = securityPreferences.lockAppAfter,
                    entries = LockAfterValues
                        .associateWith {
                            when (it) {
                                -1 -> stringResource(MR.strings.lock_never)
                                0 -> stringResource(MR.strings.lock_always)
                                else -> pluralStringResource(MR.plurals.lock_after_mins, count = it, it)
                            }
                        },
                    title = stringResource(MR.strings.lock_when_idle),
                    visible = authSupported && useAuth,
                    onValueChanged = {
                        (context as FragmentActivity).authenticate(
                            title = context.stringResource(MR.strings.lock_when_idle),
                        )
                    },
                ),

                Preference.PreferenceItem.SwitchPreference(
                    preference = securityPreferences.hideNotificationContent,
                    title = stringResource(MR.strings.hide_notification_content),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = securityPreferences.secureScreen,
                    entries = SecurityPreferences.SecureScreenMode.entries
                        .associateWith { stringResource(it.titleRes) },
                    title = stringResource(MR.strings.secure_screen),
                ),
                Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.secure_screen_summary)),
            ),
        )
    }

    @Composable
    private fun getSecretAreaGroup(): Preference.PreferenceGroup {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val secretArea = remember { context.appGraph.secretArea }
        val isSetUp by secretArea.isSetUp.collectAsState(initial = false)
        var dialog by remember { mutableStateOf<SecretAreaDialog?>(null) }

        when (dialog) {
            SecretAreaDialog.Create -> CreateSecretPinDialog(
                title = stringResource(MR.strings.secret_area_create_pin),
                onCreate = { pin ->
                    scope.launch {
                        secretArea.setPin(pin)
                        context.toast(MR.strings.secret_area_created)
                    }
                },
                onDismissRequest = { dialog = null },
            )
            SecretAreaDialog.VerifyToChange -> VerifySecretPinDialog(
                title = stringResource(MR.strings.secret_area_change_pin),
                secretArea = secretArea,
                // Opens on the next composition, after this dialog closes
                onAccepted = { dialog = SecretAreaDialog.Change },
                onDismissRequest = { if (dialog == SecretAreaDialog.VerifyToChange) dialog = null },
            )
            SecretAreaDialog.Change -> CreateSecretPinDialog(
                title = stringResource(MR.strings.secret_area_change_pin),
                onCreate = { pin -> scope.launch { secretArea.setPin(pin) } },
                onDismissRequest = { dialog = null },
            )
            SecretAreaDialog.VerifyToTurnOff -> VerifySecretPinDialog(
                title = stringResource(MR.strings.secret_area_turn_off),
                secretArea = secretArea,
                onAccepted = { secretArea.remove() },
                onDismissRequest = { dialog = null },
            )
            null -> {}
        }

        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.secret_area),
            preferenceItems = listOf(
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(MR.strings.secret_area_create_pin),
                    subtitle = stringResource(MR.strings.secret_area_summary),
                    visible = !isSetUp,
                    onClick = { dialog = SecretAreaDialog.Create },
                ),
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(MR.strings.secret_area_change_pin),
                    visible = isSetUp,
                    onClick = { dialog = SecretAreaDialog.VerifyToChange },
                ),
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(MR.strings.secret_area_turn_off),
                    subtitle = stringResource(MR.strings.secret_area_turn_off_summary),
                    visible = isSetUp,
                    onClick = { dialog = SecretAreaDialog.VerifyToTurnOff },
                ),
                Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.secret_area_how_to)),
            ),
        )
    }

    private enum class SecretAreaDialog { Create, VerifyToChange, Change, VerifyToTurnOff }

    @Composable
    private fun getFirebaseGroup(
        privacyPreferences: PrivacyPreferences,
    ): Preference.PreferenceGroup {
        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.pref_firebase),
            preferenceItems = listOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = privacyPreferences.crashlytics,
                    title = stringResource(MR.strings.onboarding_permission_crashlytics),
                    subtitle = stringResource(MR.strings.onboarding_permission_crashlytics_description),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = privacyPreferences.analytics,
                    title = stringResource(MR.strings.onboarding_permission_analytics),
                    subtitle = stringResource(MR.strings.onboarding_permission_analytics_description),
                ),
                Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.firebase_summary)),
            ),
        )
    }
}

private val LockAfterValues = listOf(
    0, // Always
    1,
    2,
    5,
    10,
    -1, // Never
)
