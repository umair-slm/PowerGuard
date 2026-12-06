package com.pixel.powerguard.ui.onboarding

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pixel.powerguard.R
import com.pixel.powerguard.data.SettingsRepository
import com.pixel.powerguard.service.GuardState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Onboarding: explains the accessibility permission, shows the Play-policy
 * prominent disclosure dialog, and deep-links to system settings.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    guardState: GuardState,
) : ViewModel() {

    val settings = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val serviceRunning = guardState.state

    fun acceptDisclosure() {
        viewModelScope.launch { settingsRepository.setDisclosureAccepted(true) }
    }

    fun markBatteryDismissed() {
        viewModelScope.launch { settingsRepository.setBatterySkipDismissed(true) }
    }
}

@Composable
fun OnboardingScreen(onFinished: () -> Unit, viewModel: OnboardingViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val serviceState by viewModel.serviceRunning.collectAsStateWithLifecycle()

    val accepted = settings?.disclosureAccepted == true
    val a11yGranted = serviceState.serviceRunning

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            stringResource(R.string.onboarding_step_counter, 1, 2),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.onboarding_intro), style = MaterialTheme.typography.bodyMedium)

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.onboarding_how_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.onboarding_step1), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.onboarding_step2), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.onboarding_step3), style = MaterialTheme.typography.bodyMedium)
            }
        }

        HorizontalDivider()
        Text(stringResource(R.string.onboarding_permission_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.onboarding_permission_body), style = MaterialTheme.typography.bodyMedium)

        // Prominent disclosure (Play policy): must be shown before the
        // service is enabled; "agree" is remembered.
        if (!accepted) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.onboarding_disclosure_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.onboarding_disclosure_body_1), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.onboarding_disclosure_body_2), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.onboarding_disclosure_body_3), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.acceptDisclosure() }) {
                            Text(stringResource(R.string.onboarding_disclosure_agree))
                        }
                        OutlinedButton(onClick = onFinished) {
                            Text(stringResource(R.string.onboarding_disclosure_disagree))
                        }
                    }
                }
            }
        }

        Button(
            onClick = { openAccessibilitySettings(context) },
            enabled = accepted,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (a11yGranted) "✓ " + stringResource(R.string.dashboard_service_running)
                else stringResource(R.string.onboarding_grant_accessibility)
            )
        }

        HorizontalDivider()
        Text(stringResource(R.string.onboarding_battery_body), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { requestIgnoreBatteryOptimizations(context) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.onboarding_grant_battery))
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onFinished,
            enabled = accepted,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.onboarding_next))
        }
    }
}

/** Deep link to the accessibility settings screen where the service is toggled. */
fun openAccessibilitySettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Requests exclusion from battery optimizations (Pixel/Android 14-15 friendly). */
fun requestIgnoreBatteryOptimizations(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
