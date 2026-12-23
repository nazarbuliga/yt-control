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
import com.example.ytgeminicontrol.domain.model.AiProvider
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.AppThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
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
    private val legacyMigrationChecked = AtomicBoolean(false)
    private val decryptedKeyCache = HashMap<String, String>(8)
    @Volatile
    private var cachedSecretKey: SecretKey? = null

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
            val provider = AiProvider.fromRaw(prefs[KEY_AI_PROVIDER])
            val keysMap = AiProvider.entries.associateWith { p ->
                readApiKey(prefs[providerApiKeyPref(p)])
            }
            val modelsMap = AiProvider.entries.associateWith { p ->
                prefs[providerModelPref(p)].orEmpty().trim()
            }
            AppSettings(
                apiKey = keysMap[provider].orEmpty(),
                aiProvider = provider,
                apiKeys = keysMap,
                customModels = modelsMap,
                dailyLimitMinutes = (prefs[KEY_DAILY_LIMIT_MINUTES]
                    ?: AppSettings.DEFAULT_DAILY_LIMIT_MINUTES)
                    .coerceIn(AppSettings.MIN_DAILY_LIMIT_MINUTES, AppSettings.MAX_DAILY_LIMIT_MINUTES),
                blockShorts = prefs[KEY_BLOCK_SHORTS] ?: true,
                isPinEnabled = !prefs[KEY_PIN_HASH].isNullOrBlank(),
                debounceMs = (prefs[KEY_DEBOUNCE_MS] ?: AppSettings.DEFAULT_DEBOUNCE_MS)
                    .coerceIn(1000L, 2500L),
                themeMode = AppThemeMode.fromRaw(prefs[KEY_THEME_MODE]),
                languageTag = prefs[KEY_LANGUAGE_TAG].orEmpty(),
                limitLockedUntilMs = prefs[KEY_LIMIT_LOCKED_UNTIL_MS] ?: 0L,
                useLocalMlClassifier = prefs[KEY_USE_LOCAL_ML] ?: false,
                shortFormDailyLimitMinutes = (prefs[KEY_SHORT_FORM_DAILY_LIMIT_MINUTES]
                    ?: AppSettings.DEFAULT_SHORT_FORM_DAILY_LIMIT_MINUTES)
                    .coerceIn(
                        AppSettings.MIN_SHORT_FORM_DAILY_LIMIT_MINUTES,
                        AppSettings.MAX_SHORT_FORM_DAILY_LIMIT_MINUTES
                    ),
                shortFormLimitLockedUntilMs = prefs[KEY_SHORT_FORM_LIMIT_LOCKED_UNTIL_MS] ?: 0L,
                allowTikTokDmVideos = prefs[KEY_ALLOW_TIKTOK_DM_VIDEOS] ?: true
            )
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    suspend fun getSettingsSnapshot(): AppSettings = settingsFlow.first()

    suspend fun saveAiProvider(provider: AiProvider) {
        dataStore.edit { prefs ->
            prefs[KEY_AI_PROVIDER] = provider.name
        }
    }

    suspend fun saveApiKey(apiKey: String, provider: AiProvider? = null) {
        val trimmed = apiKey.trim()
        dataStore.edit { prefs ->
            val targetProvider = provider ?: AiProvider.fromRaw(prefs[KEY_AI_PROVIDER])
            val prefKey = providerApiKeyPref(targetProvider)
            if (trimmed.isEmpty()) {
                prefs.remove(prefKey)
            } else {
                prefs[prefKey] = encryptApiKey(trimmed)
            }
        }
    }

    suspend fun saveCustomModel(provider: AiProvider, modelName: String) {
        val trimmed = modelName.trim()
        dataStore.edit { prefs ->
            val prefKey = providerModelPref(provider)
            if (trimmed.isEmpty()) {
                prefs.remove(prefKey)
            } else {
                prefs[prefKey] = trimmed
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

    /**
     * Saves the daily limit and locks any further changes for 24 hours.
     * Returns `true` if updated, or `false` if the setting is currently locked.
     */
    suspend fun saveDailyLimitWithLock(
        minutes: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val clamped = minutes.coerceIn(
            AppSettings.MIN_DAILY_LIMIT_MINUTES,
            AppSettings.MAX_DAILY_LIMIT_MINUTES
        )
        var updated = false
        dataStore.edit { prefs ->
            val currentLockUntil = prefs[KEY_LIMIT_LOCKED_UNTIL_MS] ?: 0L
            if (nowMs < currentLockUntil) {
                return@edit
            }
            prefs[KEY_DAILY_LIMIT_MINUTES] = clamped
            prefs[KEY_LIMIT_LOCKED_UNTIL_MS] = nowMs + AppSettings.LIMIT_LOCK_DURATION_MS
            updated = true
        }
        return updated
    }

    /**
     * Saves the short-form daily limit (0..60) and locks further changes for 24 hours.
     * Returns `true` if updated, or `false` if the setting is currently locked.
     */
    suspend fun saveShortFormLimitWithLock(
        minutes: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val clamped = minutes.coerceIn(
            AppSettings.MIN_SHORT_FORM_DAILY_LIMIT_MINUTES,
            AppSettings.MAX_SHORT_FORM_DAILY_LIMIT_MINUTES
        )
        var updated = false
        dataStore.edit { prefs ->
            val currentLockUntil = prefs[KEY_SHORT_FORM_LIMIT_LOCKED_UNTIL_MS] ?: 0L
            if (nowMs < currentLockUntil) {
                return@edit
            }
            prefs[KEY_SHORT_FORM_DAILY_LIMIT_MINUTES] = clamped
            prefs[KEY_SHORT_FORM_LIMIT_LOCKED_UNTIL_MS] = nowMs + AppSettings.LIMIT_LOCK_DURATION_MS
            updated = true
        }
        return updated
    }

    suspend fun shouldSendReminder(isShortForm: Boolean, date: String): Boolean {
        val prefs = safePreferencesFlow.first()
        val key = if (isShortForm) KEY_LAST_SHORT_FORM_REMINDER_DATE else KEY_LAST_MAIN_REMINDER_DATE
        return prefs[key] != date
    }

    suspend fun markReminderSent(isShortForm: Boolean, date: String) {
        val key = if (isShortForm) KEY_LAST_SHORT_FORM_REMINDER_DATE else KEY_LAST_MAIN_REMINDER_DATE
        dataStore.edit { prefs ->
            prefs[key] = date
        }
    }

    suspend fun setBlockShorts(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BLOCK_SHORTS] = enabled
        }
    }

    suspend fun setAllowTikTokDmVideos(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ALLOW_TIKTOK_DM_VIDEOS] = enabled
        }
    }

    suspend fun setUseLocalMlClassifier(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_USE_LOCAL_ML] = enabled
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
        if (!legacyMigrationChecked.compareAndSet(false, true)) return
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
        val encoded = "$ENCRYPTED_PREFIX$ivB64:$cipherB64"
        decryptedKeyCache[encoded] = plainText
        return encoded
    }

    private fun decryptApiKey(encoded: String): String = synchronized(cryptoLock) {
        decryptedKeyCache[encoded]?.let { return it }
        return try {
            val payload = encoded.removePrefix(ENCRYPTED_PREFIX)
            val parts = payload.split(':', limit = 2)
            if (parts.size != 2) return ""
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val secretKey = getExistingSecretKey() ?: return ""
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            val plainText = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            decryptedKeyCache[encoded] = plainText
            plainText
        } catch (_: Exception) {
            cachedSecretKey = null
            ""
        }
    }

    private fun getExistingSecretKey(): SecretKey? {
        cachedSecretKey?.let { return it }
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existingEntry = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.SecretKeyEntry
            ?: return null
        cachedSecretKey = existingEntry.secretKey
        return existingEntry.secretKey
    }

    private fun getOrCreateSecretKey(): SecretKey {
        getExistingSecretKey()?.let { return it }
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
        return keyGenerator.generateKey().also { cachedSecretKey = it }
    }

    private fun deleteSecretKey() {
        cachedSecretKey = null
        decryptedKeyCache.clear()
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
        val KEY_AI_PROVIDER = stringPreferencesKey("ai_provider")
        val KEY_DAILY_LIMIT_MINUTES = intPreferencesKey("daily_limit_minutes")

        fun providerApiKeyPref(provider: AiProvider): Preferences.Key<String> =
            if (provider == AiProvider.GEMINI) KEY_API_KEY
            else stringPreferencesKey("api_key_${provider.name.lowercase(Locale.ROOT)}")

        fun providerModelPref(provider: AiProvider): Preferences.Key<String> =
            stringPreferencesKey("model_${provider.name.lowercase(Locale.ROOT)}")
        val KEY_BLOCK_SHORTS = booleanPreferencesKey("block_shorts")
        val KEY_PIN_HASH = stringPreferencesKey("pin_hash")
        val KEY_PIN_SALT = stringPreferencesKey("pin_salt")
        val KEY_DEBOUNCE_MS = longPreferencesKey("debounce_ms")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val KEY_LIMIT_LOCKED_UNTIL_MS = longPreferencesKey("limit_locked_until_ms")
        val KEY_USE_LOCAL_ML = booleanPreferencesKey("use_local_ml_classifier")
        val KEY_SHORT_FORM_DAILY_LIMIT_MINUTES = intPreferencesKey("short_form_daily_limit_minutes")
        val KEY_SHORT_FORM_LIMIT_LOCKED_UNTIL_MS = longPreferencesKey("short_form_limit_locked_until_ms")
        val KEY_LAST_MAIN_REMINDER_DATE = stringPreferencesKey("last_main_reminder_date")
        val KEY_LAST_SHORT_FORM_REMINDER_DATE = stringPreferencesKey("last_short_form_reminder_date")
        val KEY_ALLOW_TIKTOK_DM_VIDEOS = booleanPreferencesKey("allow_tiktok_dm_videos")
    }
}
