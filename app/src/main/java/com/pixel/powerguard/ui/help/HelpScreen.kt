package com.pixel.powerguard.ui.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pixel.powerguard.R

/**
 * Help & limitations: the honest-limits list required by the spec, the
 * privacy policy (in-app page) and testing instructions.
 */
@Composable
fun HelpScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.help_title), style = MaterialTheme.typography.headlineMedium)

        Text(stringResource(R.string.help_how_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.help_how_body), style = MaterialTheme.typography.bodyMedium)

        HorizontalDivider()

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.help_limits_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.help_limit_1), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.help_limit_2), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.help_limit_3), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.help_limit_4), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.help_limit_5), style = MaterialTheme.typography.bodySmall)
            }
        }

        HorizontalDivider()

        Text(stringResource(R.string.help_privacy_title), style = MaterialTheme.typography.titleMedium)
        Card {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.help_privacy_body), style = MaterialTheme.typography.bodySmall)
            }
        }

        HorizontalDivider()

        Text(stringResource(R.string.help_testing_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.help_testing_body), style = MaterialTheme.typography.bodyMedium)
    }
}
