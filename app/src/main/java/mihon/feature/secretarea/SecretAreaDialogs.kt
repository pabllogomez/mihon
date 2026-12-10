package mihon.feature.secretarea

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Asks for the secret area's PIN.
 *
 * @param onSubmit Checks the PIN, returning the error to show or null when it's accepted, which closes the dialog.
 */
@Composable
fun EnterSecretPinDialog(
    title: String,
    onSubmit: suspend (pin: String) -> String?,
    onDismissRequest: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isChecking by remember { mutableStateOf(false) }

    val submit = {
        if (!isChecking && pin.isNotEmpty()) {
            isChecking = true
            scope.launch {
                val submitError = onSubmit(pin)
                isChecking = false
                if (submitError == null) {
                    onDismissRequest()
                } else {
                    error = submitError
                    pin = ""
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = title) },
        text = {
            PinField(
                value = pin,
                onValueChange = {
                    pin = it
                    error = null
                },
                label = stringResource(MR.strings.secret_area_pin),
                error = error,
                onDone = { submit() },
                requestFocus = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = pin.isNotEmpty() && !isChecking) {
                Text(text = stringResource(MR.strings.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

/** Asks for a new PIN twice, so a typo doesn't lock the user out. */
@Composable
fun CreateSecretPinDialog(
    title: String,
    onCreate: (pin: String) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var repeatedPin by remember { mutableStateOf("") }
    var showErrors by remember { mutableStateOf(false) }

    val pinError = stringResource(MR.strings.secret_area_pin_rules).takeIf { showErrors && !SecretPin.isValid(pin) }
    val repeatedPinError = stringResource(MR.strings.secret_area_pins_differ)
        .takeIf { showErrors && pinError == null && repeatedPin != pin }

    val submit = {
        if (SecretPin.isValid(pin) && repeatedPin == pin) {
            onCreate(pin)
            onDismissRequest()
        } else {
            showErrors = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                PinField(
                    value = pin,
                    onValueChange = {
                        pin = it
                        showErrors = false
                    },
                    label = stringResource(MR.strings.secret_area_new_pin),
                    error = pinError,
                    supportingText = stringResource(MR.strings.secret_area_pin_rules),
                    imeAction = ImeAction.Next,
                    requestFocus = true,
                )
                PinField(
                    value = repeatedPin,
                    onValueChange = {
                        repeatedPin = it
                        showErrors = false
                    },
                    label = stringResource(MR.strings.secret_area_repeat_pin),
                    error = repeatedPinError,
                    onDone = { submit() },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = pin.isNotEmpty() && repeatedPin.isNotEmpty()) {
                Text(text = stringResource(MR.strings.action_ok))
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
private fun PinField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    supportingText: String? = null,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
    requestFocus: Boolean = false,
) {
    val focusRequester = remember { FocusRequester() }
    if (requestFocus) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            onValueChange(input.filter { it in '0'..'9' }.take(SecretPin.MAX_LENGTH))
        },
        label = { Text(text = label) },
        isError = error != null,
        supportingText = (error ?: supportingText)?.let { text -> { Text(text = text) } },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = imeAction),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.focusRequester(focusRequester),
    )
}

/**
 * Asks for the secret area's PIN, with [onAccepted] run once it's right. Wrong guesses count towards the secret
 * area's limit wherever they're made.
 */
@Composable
fun VerifySecretPinDialog(
    title: String,
    secretArea: SecretArea,
    onAccepted: suspend () -> Unit,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    EnterSecretPinDialog(
        title = title,
        onSubmit = { pin ->
            when (val result = secretArea.verifyPin(pin)) {
                SecretArea.PinResult.Accepted -> {
                    onAccepted()
                    null
                }
                SecretArea.PinResult.Wrong -> context.stringResource(MR.strings.secret_area_wrong_pin)
                is SecretArea.PinResult.Blocked -> context.stringResource(
                    MR.strings.secret_area_blocked,
                    result.remaining.inWholeSeconds.coerceAtLeast(1),
                )
            }
        },
        onDismissRequest = onDismissRequest,
    )
}

/** Blocks screenshots and the recent apps preview while [mangaIds] has a secret entry. */
@Composable
fun SecureScreenForSecretEntries(secretArea: SecretArea, mangaIds: List<Long>) {
    val secretMangaIds by secretArea.allSecretMangaIds.collectAsState()
    val showsSecretEntry = mangaIds.any { it in secretMangaIds }
    DisposableEffect(showsSecretEntry) {
        val release = if (showsSecretEntry) secretArea.holdSecureScreen() else null
        onDispose { release?.invoke() }
    }
}
