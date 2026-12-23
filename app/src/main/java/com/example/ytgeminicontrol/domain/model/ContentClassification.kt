package com.example.ytgeminicontrol.domain.model

enum class ContentCategory {
    EDUCATION,
    ENTERTAINMENT,
    SHORTS;

    companion object {
        fun fromRaw(value: String?): ContentCategory {
            return when (value?.trim()?.uppercase()) {
                "EDUCATION", "EDUCATIONAL", "LEARNING", "SELF_DEVELOPMENT" -> EDUCATION
                "SHORTS", "SHORT" -> SHORTS
                else -> ENTERTAINMENT
            }
        }
    }
}

enum class ClassificationSource {
    LOCAL_SHORTS_RULE,
    WHITELIST,
    BLACKLIST,
    MEMORY_CACHE,
    DB_CACHE,
    LOCAL_ML,
    GEMINI_API,
    FALLBACK
}

data class ContentClassification(
    val allow: Boolean,
    val category: ContentCategory,
    val reason: String,
    val source: ClassificationSource = ClassificationSource.GEMINI_API
)
