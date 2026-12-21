package com.example.ytgeminicontrol.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.ytgeminicontrol.domain.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataStorePreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private val safePreferencesFlow: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    val settingsFlow: Flow<AppSettings> = safePreferencesFlow.map { prefs ->
        AppSettings(
            apiKey = prefs[KEY_API_KEY].orEmpty(),
            dailyLimitMinutes = (prefs[KEY_DAILY_LIMIT_MINUTES]
                ?: AppSettings.DEFAULT_DAILY_LIMIT_MINUTES)
                .coerceIn(AppSettings.MIN_DAILY_LIMIT_MINUTES, AppSettings.MAX_DAILY_LIMIT_MINUTES),
            blockShorts = prefs[KEY_BLOCK_SHORTS] ?: true,
            isPinEnabled = !prefs[KEY_PIN_HASH].isNullOrBlank(),
            debounceMs = (prefs[KEY_DEBOUNCE_MS] ?: AppSettings.DEFAULT_DEBOUNCE_MS)
                .coerceIn(1000L, 2500L)
        )
    }

    suspend fun getSettingsSnapshot(): AppSettings = settingsFlow.first()

    suspend fun saveApiKey(apiKey: String) {
        dataStore.edit { prefs ->
            val trimmed = apiKey.trim()
            if (trimmed.isEmpty()) {
                prefs.remove(KEY_API_KEY)
            } else {
                prefs[KEY_API_KEY] = trimmed
            }
        }
    }

    suspend fun saveDailyLimitMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(
            AppSettings.MIN_DAILY_LIMIT_MINUTES,
            AppSettings.MAX_DAILY_LIMIT_MINUTES
        )
        dataStore.edit { prefs ->
            prefs[KEY_DAILY_LIMIT_MINUTES] = clamped
        }
    }

    suspend fun setBlockShorts(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BLOCK_SHORTS] = enabled
        }
    }

    suspend fun setPin(rawPin: String) {
        val saltBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltHex = saltBytes.toHexString()
        val hash = sha256("$saltHex:$rawPin")
        dataStore.edit { prefs ->
            prefs[KEY_PIN_SALT] = saltHex
            prefs[KEY_PIN_HASH] = hash
        }
    }

    suspend fun clearPin() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PIN_SALT)
            prefs.remove(KEY_PIN_HASH)
        }
    }

    suspend fun verifyPin(rawPin: String): Boolean {
        val prefs = safePreferencesFlow.first()
        val storedHash = prefs[KEY_PIN_HASH] ?: return true
        val salt = prefs[KEY_PIN_SALT] ?: return false
        val candidateHash = sha256("$salt:$rawPin")
        return MessageDigest.isEqual(
            storedHash.toByteArray(Charsets.UTF_8),
            candidateHash.toByteArray(Charsets.UTF_8)
        )
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        return digest.toHexString()
    }

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { "%02x".format(Locale.ROOT, it) }

    private companion object {
        val KEY_API_KEY = stringPreferencesKey("gemini_api_key")
        val KEY_DAILY_LIMIT_MINUTES = intPreferencesKey("daily_limit_minutes")
        val KEY_BLOCK_SHORTS = booleanPreferencesKey("block_shorts")
        val KEY_PIN_HASH = stringPreferencesKey("pin_hash")
        val KEY_PIN_SALT = stringPreferencesKey("pin_salt")
        val KEY_DEBOUNCE_MS = longPreferencesKey("debounce_ms")
    }
}
