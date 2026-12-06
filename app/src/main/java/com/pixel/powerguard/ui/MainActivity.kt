package com.pixel.powerguard.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pixel.powerguard.R
import com.pixel.powerguard.data.GuardSettings
import com.pixel.powerguard.data.SettingsRepository
import com.pixel.powerguard.ui.help.HelpScreen
import com.pixel.powerguard.ui.onboarding.OnboardingScreen
import com.pixel.powerguard.ui.screens.DashboardScreen
import com.pixel.powerguard.ui.screens.SetupScreen
import com.pixel.powerguard.ui.settings.SettingsScreen
import com.pixel.powerguard.ui.theme.PowerGuardTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Single-activity host for onboarding, setup, dashboard, settings, help. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PowerGuardTheme {
                PowerGuardApp()
            }
        }
    }
}

object Routes {
    const val ONBOARDING = "onboarding"
    const val SETUP = "setup"
    const val DASHBOARD = "dashboard"
    const val SETTINGS = "settings"
    const val HELP = "help"
}

/** Exposes the setup state once so PowerGuardApp can pick a start route. */
@HiltViewModel
class MainViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {
    val bootState = settingsRepository.settings
        .map { GuardSettings(disclosureAccepted = it.disclosureAccepted, pinSetupComplete = it.pinSetupComplete) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowerGuardApp() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    // First-launch routing: onboarding (disclosure) → PIN setup → dashboard.
    // Observed once from the start destination; afterwards the user navigates
    // freely and back never re-enters onboarding.
    val viewModel: MainViewModel = hiltViewModel()
    val bootState by viewModel.bootState.collectAsStateWithLifecycle()
    var routed by remember { mutableStateOf(false) }
    LaunchedEffect(bootState) {
        if (!routed && bootState != null) {
            routed = true
            val s = bootState!!
            when {
                !s.disclosureAccepted -> navController.navigate(Routes.ONBOARDING) {
                    popUpTo(Routes.DASHBOARD) { inclusive = true }
                }
                !s.pinSetupComplete -> navController.navigate(Routes.SETUP) {
                    popUpTo(Routes.DASHBOARD) { inclusive = true }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            if (currentRoute != Routes.ONBOARDING && currentRoute != Routes.SETUP) {
                TopAppBar(
                    title = {
                        Text(
                            when (currentRoute) {
                                Routes.SETTINGS -> stringResource(R.string.settings_title)
                                Routes.HELP -> stringResource(R.string.help_title)
                                else -> stringResource(R.string.dashboard_title)
                            }
                        )
                    },
                    navigationIcon = {
                        if (currentRoute != Routes.DASHBOARD) {
                            IconButton(onClick = { navController.popBackStack() }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.nav_back),
                                )
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.ONBOARDING) { OnboardingScreen(onFinished = { navController.navigate(Routes.SETUP) { popUpTo(Routes.ONBOARDING) { inclusive = true } } }) }
            composable(Routes.SETUP) { SetupScreen(onDone = { navController.navigate(Routes.DASHBOARD) { popUpTo(Routes.SETUP) { inclusive = true } } }) }
            composable(Routes.DASHBOARD) { DashboardScreen(onSettings = { navController.navigate(Routes.SETTINGS) }, onHelp = { navController.navigate(Routes.HELP) }) }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(Routes.HELP) { HelpScreen() }
        }
    }
}
