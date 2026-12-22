package com.example.ytgeminicontrol.domain.model

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK;

    companion object {
        fun fromRaw(raw: String?): AppThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

enum class AppLanguage(val tag: String, val nativeLabel: String) {
    UK("uk", "Українська"),
    EN("en", "English"),
    RU("ru", "Русский");

    companion object {
        fun fromTag(tag: String?): AppLanguage? =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) }
    }
}

data class AppSettings(
    val apiKey: String = "",
    val dailyLimitMinutes: Int = DEFAULT_DAILY_LIMIT_MINUTES,
    val blockShorts: Boolean = true,
    val isPinEnabled: Boolean = false,
    val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val languageTag: String = ""
) {
    val hasApiKey: Boolean
        get() = apiKey.isNotBlank()

    companion object {
        const val MIN_DAILY_LIMIT_MINUTES = 0
        const val MAX_DAILY_LIMIT_MINUTES = 120
        const val DEFAULT_DAILY_LIMIT_MINUTES = 90
        const val DEFAULT_DEBOUNCE_MS = 1500L
    }
}
