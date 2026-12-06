package com.pixel.powerguard.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "powerguard_settings")

/**
 * User settings repository backed by Preferences DataStore.
 * Nothing here is secret except the (already salted+hashed) recovery answer.
 */
@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val PROTECTION_ENABLED = booleanPreferencesKey("protection_enabled")
        val GRACE_PERIOD = intPreferencesKey("grace_period_seconds")
        val BIOMETRIC = booleanPreferencesKey("biometric_enabled")
        val MAX_ATTEMPTS = intPreferencesKey("max_attempts")
        val PIN_SETUP_COMPLETE = booleanPreferencesKey("pin_setup_complete")
        val USES_PASSWORD = booleanPreferencesKey("uses_password")
        val DISCLOSURE_ACCEPTED = booleanPreferencesKey("disclosure_accepted")
        val BATTERY_SKIP = booleanPreferencesKey("battery_skip_dismissed")
        val RECOVERY_QUESTION = stringPreferencesKey("recovery_question")
        val RECOVERY_ANSWER_HASH = stringPreferencesKey("recovery_answer_hash")
    }

    val settings: Flow<GuardSettings> = context.dataStore.data.map { p ->
        GuardSettings(
            protectionEnabled = p[Keys.PROTECTION_ENABLED] ?: true,
            gracePeriodSeconds = p[Keys.GRACE_PERIOD] ?: 15,
            biometricEnabled = p[Keys.BIOMETRIC] ?: false,
            maxAttempts = p[Keys.MAX_ATTEMPTS] ?: 3,
            pinSetupComplete = p[Keys.PIN_SETUP_COMPLETE] ?: false,
            usesPassword = p[Keys.USES_PASSWORD] ?: false,
            disclosureAccepted = p[Keys.DISCLOSURE_ACCEPTED] ?: false,
            batterySkipDismissed = p[Keys.BATTERY_SKIP] ?: false,
            recoveryQuestion = p[Keys.RECOVERY_QUESTION] ?: "",
            recoveryAnswerHash = p[Keys.RECOVERY_ANSWER_HASH] ?: "",
        )
    }

    /** Synchronous snapshot for the accessibility service, which runs before any UI. */
    suspend fun current(): GuardSettings = settings.firstOrNull() ?: GuardSettings()

    suspend fun setProtectionEnabled(value: Boolean) = context.dataStore.edit { it[Keys.PROTECTION_ENABLED] = value }
    suspend fun setGracePeriod(seconds: Int) = context.dataStore.edit { it[Keys.GRACE_PERIOD] = seconds.coerceIn(5, 120) }
    suspend fun setBiometricEnabled(value: Boolean) = context.dataStore.edit { it[Keys.BIOMETRIC] = value }
    suspend fun setMaxAttempts(value: Int) = context.dataStore.edit { it[Keys.MAX_ATTEMPTS] = value.coerceIn(2, 6) }
    suspend fun setPinSetupComplete(value: Boolean) = context.dataStore.edit { it[Keys.PIN_SETUP_COMPLETE] = value }
    suspend fun setUsesPassword(value: Boolean) = context.dataStore.edit { it[Keys.USES_PASSWORD] = value }
    suspend fun setDisclosureAccepted(value: Boolean) = context.dataStore.edit { it[Keys.DISCLOSURE_ACCEPTED] = value }
    suspend fun setBatterySkipDismissed(value: Boolean) = context.dataStore.edit { it[Keys.BATTERY_SKIP] = value }
    suspend fun setRecovery(question: String, answerHash: String) = context.dataStore.edit {
        it[Keys.RECOVERY_QUESTION] = question
        it[Keys.RECOVERY_ANSWER_HASH] = answerHash
    }
}
