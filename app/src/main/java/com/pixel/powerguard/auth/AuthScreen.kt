package com.pixel.powerguard.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pixel.powerguard.R
import com.pixel.powerguard.auth.AuthViewModel.State
import com.pixel.powerguard.security.LockoutPolicy
import kotlinx.coroutines.delay

/**
 * The PIN challenge. Pure Compose, no Android imports beyond resources, so it
 * is fully drivable from androidTest (see AuthScreenTest).
 *
 * Test tags: auth_pin_field, auth_pin_dots, auth_key_0..9, auth_key_delete,
 * auth_key_ok, auth_key_cancel, auth_biometric, auth_lockout_text,
 * auth_success_text, auth_error_text.
 */
@Composable
fun AuthScreen(
    state: State,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    onBiometric: () -> Unit,
) {
    // Auto-submit as soon as 4+ digits are entered AND the user presses OK,
    // or automatically when the buffer reaches the expected length is NOT
    // done: the PIN length is secret, so we always wait for the OK key.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            state.outcome == State.Outcome.SUCCESS -> SuccessPanel(state)
            state.isLocked -> LockoutPanel(state)
            else -> PinEntryPanel(state, onDigit, onDelete, onDone, onCancel, onBiometric)
        }
    }
}

@Composable
private fun PinEntryPanel(
    state: State,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    onBiometric: () -> Unit,
) {
    Text(
        text = stringResource(if (state.usesPassword) R.string.auth_title_password else R.string.auth_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
        text = stringResource(R.string.auth_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
    )
    Spacer(Modifier.height(24.dp))

    if (state.usesPassword) {
        OutlinedTextField(
            value = state.entered,
            onValueChange = { raw ->
                // Diff against the current buffer: appended chars become entry
                // events, removed chars become delete events.
                val filtered = raw.filter { !it.isWhitespace() }.take(64)
                val old = state.entered
                when {
                    filtered.length > old.length -> filtered.drop(old.length).forEach { onDigit(it) }
                    filtered.length < old.length -> repeat(old.length - filtered.length) { onDelete() }
                }
            },
            label = { Text(stringResource(R.string.setup_password_label)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
            isError = state.wrongPinFlash,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("auth_pin_field"),
        )
        if (state.wrongPinFlash) {
            Text(
                text = stringResource(R.string.auth_wrong_pin, state.attemptsLeft),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .testTag("auth_error_text"),
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onDone, modifier = Modifier.testTag("auth_key_ok")) {
                Text(stringResource(R.string.common_ok))
            }
            OutlinedButton(onClick = onCancel, modifier = Modifier.testTag("auth_key_cancel")) {
                Text(stringResource(R.string.auth_cancel))
            }
        }
    } else {
        // Dots visualising the entered PIN length.
        val dots = remember(state.entered.length) {
            buildString { repeat(state.entered.length) { append("•") } }
        }
        Text(
            text = dots.ifEmpty { stringResource(R.string.pin_dots) },
            style = MaterialTheme.typography.displaySmall,
            color = if (state.wrongPinFlash) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .testTag("auth_pin_dots"),
        )
        if (state.wrongPinFlash) {
            Text(
                text = stringResource(R.string.auth_wrong_pin, state.attemptsLeft),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("auth_error_text"),
            )
            Spacer(Modifier.height(8.dp))
        }
        PinPad(
            enabled = !state.isLocked && state.outcome == null,
            onDigit = onDigit,
            onDelete = onDelete,
            onDone = onDone,
        )
    }

    Spacer(Modifier.height(20.dp))
    if (state.showBiometric) {
        OutlinedButton(
            onClick = onBiometric,
            modifier = Modifier.testTag("auth_biometric"),
        ) {
            Icon(Icons.Filled.Fingerprint, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.auth_biometric_button))
        }
    }
    if (state.cannotVerify) {
        Text(
            text = stringResource(R.string.auth_locked_title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** Dispatches nothing; kept for documentation of the diff approach used above. */

@Composable
private fun PinPad(
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('<', '0', 'O'), // '<' delete, 'O' OK/enter
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { key ->
                    when (key) {
                        '<' -> RoundKey(
                            label = { Icon(Icons.Filled.Backspace, contentDescription = stringResource(R.string.auth_delete)) },
                            onClick = onDelete,
                            enabled = enabled,
                            tag = "auth_key_delete",
                        )
                        'O' -> RoundKey(
                            label = { Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.common_ok)) },
                            onClick = onDone,
                            enabled = enabled,
                            tag = "auth_key_ok",
                        )
                        else -> RoundKey(
                            label = { Text(key.toString(), style = MaterialTheme.typography.headlineMedium) },
                            onClick = { onDigit(key) },
                            enabled = enabled,
                            tag = "auth_key_$key",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundKey(
    label: @Composable () -> Unit,
    onClick: () -> Unit,
    enabled: Boolean,
    tag: String,
) {
    androidx.compose.material3.FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        modifier = Modifier
            .size(72.dp)
            .testTag(tag),
        contentPadding = PaddingValues(0.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { label() }
    }
}

@Composable
private fun LockoutPanel(state: State) {
    // Local countdown copy (state only carries the initial value).
    var display by androidx.compose.runtime.remember(state.lockedRemainingMillis) {
        androidx.compose.runtime.mutableStateOf(state.lockedRemainingMillis)
    }
    LaunchedEffect(state.lockedRemainingMillis) {
        display = state.lockedRemainingMillis
        while (display > 0) {
            delay(1000)
            display = (display - 1000).coerceAtLeast(0)
        }
    }
    Text(
        text = stringResource(R.string.auth_locked_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.error,
    )
    Spacer(Modifier.height(12.dp))
    CircularProgressIndicator()
    Spacer(Modifier.height(12.dp))
    Text(
        text = stringResource(R.string.auth_locked_body, LockoutPolicy.formatDuration(display)),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag("auth_lockout_text"),
    )
    Spacer(Modifier.height(24.dp))
    Text(
        text = stringResource(R.string.auth_back_blocked),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun SuccessPanel(state: State) {
    Icon(
        Icons.Filled.Check,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(64.dp),
    )
    Spacer(Modifier.height(16.dp))
    Text(
        text = stringResource(R.string.auth_success),
        style = MaterialTheme.typography.headlineSmall,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag("auth_success_text"),
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.auth_success_body, state.graceSeconds),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
    )
}
