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

enum class AiProvider(
    val displayName: String,
    val defaultModel: String,
    val endpointUrl: String
) {
    GEMINI(
        displayName = "Gemini",
        defaultModel = "gemini-3.5-flash-lite",
        endpointUrl = "https://generativelanguage.googleapis.com/"
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultModel = "gpt-4.1-mini",
        endpointUrl = "https://api.openai.com/v1/chat/completions"
    ),
    GROQ(
        displayName = "Groq",
        defaultModel = "llama-3.1-8b-instant",
        endpointUrl = "https://api.groq.com/openai/v1/chat/completions"
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultModel = "google/gemini-2.5-flash-lite",
        endpointUrl = "https://openrouter.ai/api/v1/chat/completions"
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultModel = "deepseek-chat",
        endpointUrl = "https://api.deepseek.com/chat/completions"
    ),
    ANTHROPIC(
        displayName = "Claude",
        defaultModel = "claude-3-5-haiku-latest",
        endpointUrl = "https://api.anthropic.com/v1/messages"
    );

    companion object {
        fun fromRaw(raw: String?): AiProvider =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GEMINI
    }
}

data class AppSettings(
    val apiKey: String = "",
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val apiKeys: Map<AiProvider, String> = emptyMap(),
    val customModels: Map<AiProvider, String> = emptyMap(),
    val dailyLimitMinutes: Int = DEFAULT_DAILY_LIMIT_MINUTES,
    val blockShorts: Boolean = true,
    val isPinEnabled: Boolean = false,
    val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val languageTag: String = "",
    val limitLockedUntilMs: Long = 0L,
    val useLocalMlClassifier: Boolean = false,
    val shortFormDailyLimitMinutes: Int = DEFAULT_SHORT_FORM_DAILY_LIMIT_MINUTES,
    val shortFormLimitLockedUntilMs: Long = 0L,
    val allowTikTokDmVideos: Boolean = true
) {
    fun activeApiKey(): String = apiKeys[aiProvider]?.takeIf { it.isNotBlank() } ?: apiKey

    fun activeCustomModel(): String = customModels[aiProvider].orEmpty().trim()

    fun effectiveModel(): String = activeCustomModel().ifBlank { aiProvider.defaultModel }

    val hasApiKey: Boolean
        get() = activeApiKey().isNotBlank()

    fun isLimitLocked(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs < limitLockedUntilMs

    fun isShortFormLimitLocked(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs < shortFormLimitLockedUntilMs

    companion object {
        const val MIN_DAILY_LIMIT_MINUTES = 0
        const val MAX_DAILY_LIMIT_MINUTES = 120
        const val DEFAULT_DAILY_LIMIT_MINUTES = 90
        const val MIN_SHORT_FORM_DAILY_LIMIT_MINUTES = 0
        const val MAX_SHORT_FORM_DAILY_LIMIT_MINUTES = 60
        const val DEFAULT_SHORT_FORM_DAILY_LIMIT_MINUTES = 30
        val SHORT_FORM_LIMIT_OPTIONS = listOf(0, 15, 30, 45, 60)
        const val DEFAULT_DEBOUNCE_MS = 1500L
        const val LIMIT_LOCK_DURATION_MS = 24L * 60L * 60L * 1000L
    }
}
