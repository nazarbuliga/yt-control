package com.example.ytgeminicontrol.data.local

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataStorePreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private val cryptoLock = Any()

    private val safePreferencesFlow: Flow<Preferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    val settingsFlow: Flow<AppSettings> = safePreferencesFlow
        .onStart { migrateLegacyApiKeyIfNeeded() }
        .map { prefs ->
            AppSettings(
                apiKey = readApiKey(prefs[KEY_API_KEY]),
                dailyLimitMinutes = (prefs[KEY_DAILY_LIMIT_MINUTES]
                    ?: AppSettings.DEFAULT_DAILY_LIMIT_MINUTES)
                    .coerceIn(AppSettings.MIN_DAILY_LIMIT_MINUTES, AppSettings.MAX_DAILY_LIMIT_MINUTES),
                blockShorts = prefs[KEY_BLOCK_SHORTS] ?: true,
                isPinEnabled = !prefs[KEY_PIN_HASH].isNullOrBlank(),
                debounceMs = (prefs[KEY_DEBOUNCE_MS] ?: AppSettings.DEFAULT_DEBOUNCE_MS)
                    .coerceIn(1000L, 2500L),
                themeMode = AppThemeMode.fromRaw(prefs[KEY_THEME_MODE]),
                languageTag = prefs[KEY_LANGUAGE_TAG].orEmpty()
            )
        }

    suspend fun getSettingsSnapshot(): AppSettings = settingsFlow.first()

    suspend fun saveApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        dataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(KEY_API_KEY)
            } else {
                prefs[KEY_API_KEY] = encryptApiKey(trimmed)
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

    suspend fun saveThemeMode(themeMode: AppThemeMode) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = themeMode.name
        }
    }

    suspend fun saveLanguageTag(languageTag: String) {
        dataStore.edit { prefs ->
            if (languageTag.isBlank()) {
                prefs.remove(KEY_LANGUAGE_TAG)
            } else {
                prefs[KEY_LANGUAGE_TAG] = languageTag.trim().lowercase(Locale.ROOT)
            }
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

    private suspend fun migrateLegacyApiKeyIfNeeded() {
        runCatching {
            val current = safePreferencesFlow.first()[KEY_API_KEY]?.trim().orEmpty()
            if (current.isNotEmpty() && !current.startsWith(ENCRYPTED_PREFIX)) {
                dataStore.edit { prefs ->
                    val latest = prefs[KEY_API_KEY]?.trim().orEmpty()
                    if (latest.isNotEmpty() && !latest.startsWith(ENCRYPTED_PREFIX)) {
                        prefs[KEY_API_KEY] = encryptApiKey(latest)
                    }
                }
            }
        }
    }

    private fun readApiKey(stored: String?): String {
        val raw = stored?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        if (!raw.startsWith(ENCRYPTED_PREFIX)) {
            return raw
        }
        return decryptApiKey(raw)
    }

    private fun encryptApiKey(plainText: String): String = synchronized(cryptoLock) {
        try {
            encryptWithKeystore(plainText)
        } catch (_: GeneralSecurityException) {
            // Recreate key if Keystore entry became invalidated (e.g., lock screen change)
            deleteSecretKey()
            encryptWithKeystore(plainText)
        }
    }

    private fun encryptWithKeystore(plainText: String): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val cipherB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        return "$ENCRYPTED_PREFIX$ivB64:$cipherB64"
    }

    private fun decryptApiKey(encoded: String): String = synchronized(cryptoLock) {
        return try {
            val payload = encoded.removePrefix(ENCRYPTED_PREFIX)
            val parts = payload.split(':', limit = 2)
            if (parts.size != 2) return ""
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val entry = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
                ?: return ""
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, entry.secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existingEntry = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existingEntry != null) {
            return existingEntry.secretKey
        }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_SIZE_BITS)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun deleteSecretKey() {
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEYSTORE_ALIAS)) {
                keyStore.deleteEntry(KEYSTORE_ALIAS)
            }
        }
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        return digest.toHexString()
    }

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { "%02x".format(Locale.ROOT, it) }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEYSTORE_ALIAS = "yt_gemini_api_key_aes"
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        const val AES_KEY_SIZE_BITS = 256
        const val GCM_TAG_LENGTH_BITS = 128
        const val ENCRYPTED_PREFIX = "enc:v1:"

        val KEY_API_KEY = stringPreferencesKey("gemini_api_key")
        val KEY_DAILY_LIMIT_MINUTES = intPreferencesKey("daily_limit_minutes")
        val KEY_BLOCK_SHORTS = booleanPreferencesKey("block_shorts")
        val KEY_PIN_HASH = stringPreferencesKey("pin_hash")
        val KEY_PIN_SALT = stringPreferencesKey("pin_salt")
        val KEY_DEBOUNCE_MS = longPreferencesKey("debounce_ms")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_LANGUAGE_TAG = stringPreferencesKey("language_tag")
    }
}
