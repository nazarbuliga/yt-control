package com.example.ytgeminicontrol.domain.model

data class AppSettings(
    val apiKey: String = "",
    val dailyLimitMinutes: Int = DEFAULT_DAILY_LIMIT_MINUTES,
    val blockShorts: Boolean = true,
    val isPinEnabled: Boolean = false,
    val debounceMs: Long = DEFAULT_DEBOUNCE_MS
) {
    val hasApiKey: Boolean
        get() = apiKey.isNotBlank()

    companion object {
        const val MIN_DAILY_LIMIT_MINUTES = 60
        const val MAX_DAILY_LIMIT_MINUTES = 120
        const val DEFAULT_DAILY_LIMIT_MINUTES = 90
        const val DEFAULT_DEBOUNCE_MS = 1500L
    }
}
