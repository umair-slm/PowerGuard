package com.pixel.powerguard.auth

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.pixel.powerguard.R
import com.pixel.powerguard.data.SecurityRepository
import com.pixel.powerguard.data.SettingsRepository
import com.pixel.powerguard.service.GuardCoordinator
import com.pixel.powerguard.service.GuardState
import com.pixel.powerguard.ui.theme.PowerGuardTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Full-screen PIN challenge shown over (and instead of) the power menu.
 *
 * Window behaviour:
 *  - showWhenLocked + turnScreenOn (manifest + code): appears over the lock
 *    screen, keyguard included.
 *  - FLAG_SECURE: the PIN pad cannot be screenshotted or shown in Recents.
 *  - Back button is consumed: pressing back leaves the power menu dismissed
 *    and never re-opens it.
 *  - finishAndRemoveTask + excludeFromRecents: no trace in the overview.
 *
 * Outcomes are published to the [GuardCoordinator] (grace window on success,
 * event log entries otherwise). setResult is used for instrumented tests.
 */
@AndroidEntryPoint
class AuthActivity : FragmentActivity() {

    private val viewModel: AuthViewModel by viewModels()

    @Inject lateinit var guardState: GuardState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        viewModel.bindActivity(this)

        setContent {
            PowerGuardTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
                AuthScreen(
                    state = state,
                    onDigit = viewModel::appendDigit,
                    onDelete = viewModel::deleteLast,
                    onDone = viewModel::submit,
                    onCancel = viewModel::cancel,
                    onBiometric = viewModel::showBiometric,
                )
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Intentionally consumed: back must never reveal the power menu.
        viewModel.cancel()
    }

    override fun onDestroy() {
        viewModel.unbindActivity()
        guardState.challengeActive = false
        super.onDestroy()
    }
}

/** UI state + entry/verification logic for the challenge. */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val securityRepository: SecurityRepository,
    private val settingsRepository: SettingsRepository,
    private val coordinator: GuardCoordinator,
) : ViewModel() {

    data class State(
        /** Alphanumeric password mode (vs digit PIN pad). */
        val usesPassword: Boolean = false,
        val entered: String = "",
        val attemptsLeft: Int = 3,
        val lockedRemainingMillis: Long = 0L,
        val showBiometric: Boolean = false,
        val graceSeconds: Int = 15,
        val wrongPinFlash: Boolean = false,
        /** Non-null once finished; drives the success/cancelled end screen. */
        val outcome: Outcome? = null,
        /** Set when the stored PIN cannot be read (Keystore locked). */
        val cannotVerify: Boolean = false,
    ) {
        enum class Outcome { SUCCESS, CANCELLED }
        val isLocked: Boolean get() = lockedRemainingMillis > 0L
    }

    private val _state = MutableStateFlow(State())
    val state = _state

    /** Biometric prompt is an Android object; keep the activity via a weak ref. */
    private var activity: FragmentActivity? = null

    fun bindActivity(activity: FragmentActivity) {
        this.activity = activity
        if (_state.value.outcome == null) initOnce()
    }

    fun unbindActivity() {
        activity = null
    }

    private var initialized = false

    private fun initOnce() {
        if (initialized) return
        initialized = true
        viewModelScope.launch {
            val settings = settingsRepository.current()
            val lockout = securityRepository.currentLockout()
            val canBiometric = settings.biometricEnabled && canUseBiometric()
            val hashReadable = securityRepository.pinHash() != null
            _state.value = _state.value.copy(
                usesPassword = settings.usesPassword,
                attemptsLeft = (settings.maxAttempts - lockout.wrongAttempts).coerceAtLeast(1),
                lockedRemainingMillis = lockout.remainingMillis,
                showBiometric = canBiometric,
                graceSeconds = settings.gracePeriodSeconds,
                cannotVerify = !hashReadable,
            )
            if (canBiometric && hashReadable) promptBiometric()
        }
    }

    fun appendDigit(d: Char) {
        val s = _state.value
        if (s.isLocked || s.outcome != null) return
        if (s.entered.length >= 8) return
        _state.value = s.copy(entered = s.entered + d, wrongPinFlash = false)
    }

    fun onChar(c: Char) = appendDigit(c) // password mode reuses the same buffer

    fun deleteLast() {
        val s = _state.value
        if (s.entered.isNotEmpty()) _state.value = s.copy(entered = s.entered.dropLast(1))
    }

    fun submit() {
        val s = _state.value
        if (s.isLocked || s.outcome != null || s.entered.length < 4) return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) { securityRepository.verifyPin(s.entered) }
            if (ok) {
                val settings = settingsRepository.current()
                coordinator.onAuthSucceeded(this, settings.gracePeriodSeconds)
                _state.value = _state.value.copy(entered = "", outcome = State.Outcome.SUCCESS)
                finish(Activity.RESULT_OK)
            } else {
                val lockout = securityRepository.recordWrongAttempt()
                coordinator.onAuthFailed(this)
                val settings = settingsRepository.current()
                _state.value = _state.value.copy(
                    entered = "",
                    wrongPinFlash = true,
                    // Wrong-attempt counter resets when a lockout starts, so
                    // the display is either (max - wrong) or max after lockout.
                    attemptsLeft = if (lockout.isLocked) settings.maxAttempts
                    else (settings.maxAttempts - lockout.wrongAttempts).coerceAtLeast(0),
                    lockedRemainingMillis = lockout.remainingMillis,
                )
            }
        }
    }

    fun cancel() {
        if (_state.value.outcome != null) return
        viewModelScope.launch { coordinator.onAuthCancelled(this) }
        _state.value = _state.value.copy(outcome = State.Outcome.CANCELLED)
        finish(Activity.RESULT_CANCELED)
    }

    private fun finish(resultCode: Int) {
        val a = activity ?: return
        a.setResult(resultCode)
        a.finishAndRemoveTask()
    }

    // ---------------- Biometric (BIOMETRIC_STRONG only) ----------------

    private fun canUseBiometric(): Boolean {
        val a = activity ?: return false
        val manager = BiometricManager.from(a)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun showBiometric() {
        if (_state.value.showBiometric) promptBiometric()
    }

    private fun promptBiometric() {
        val a = activity ?: return
        val prompt = BiometricPrompt(
            a,
            ContextCompat.getMainExecutor(a),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModelScope.launch {
                        securityRepository.recordCorrectPin()
                        val settings = settingsRepository.current()
                        coordinator.onAuthSucceeded(this, settings.gracePeriodSeconds)
                        _state.value = _state.value.copy(outcome = State.Outcome.SUCCESS)
                        finish(Activity.RESULT_OK)
                    }
                }

                override fun onAuthenticationError(code: Int, message: CharSequence) {
                    // User cancelled or hardware error: fall back to PIN entry.
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(a.getString(R.string.auth_title))
            .setSubtitle(a.getString(R.string.auth_subtitle))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(info)
    }
}
