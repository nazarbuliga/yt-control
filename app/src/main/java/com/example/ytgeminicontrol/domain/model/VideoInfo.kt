package com.example.ytgeminicontrol.domain.model

data class VideoInfo(
    val title: String,
    val channel: String,
    val isShorts: Boolean
) {
    val normalizedTitle: String by lazy(LazyThreadSafetyMode.NONE) {
        normalizeText(title)
    }

    val normalizedChannel: String by lazy(LazyThreadSafetyMode.NONE) {
        normalizeText(channel)
    }

    val cacheKey: String by lazy(LazyThreadSafetyMode.NONE) {
        val prefix = if (isShorts) "shorts" else "video"
        "$prefix|$normalizedChannel|$normalizedTitle"
    }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")

        fun normalizeText(raw: String): String =
            raw.trim()
                .lowercase()
                .replace(WHITESPACE_REGEX, " ")
                .take(160)

        fun buildCacheKey(title: String, channel: String, isShorts: Boolean): String {
            val prefix = if (isShorts) "shorts" else "video"
            return "$prefix|${normalizeText(channel)}|${normalizeText(title)}"
        }
    }
}

enum class RuleType {
    WHITELIST,
    BLACKLIST
}

data class ChannelRule(
    val channelNormalized: String,
    val displayName: String,
    val ruleType: RuleType,
    val createdAtMs: Long
)

data class WatchLogItem(
    val id: Long,
    val title: String,
    val channel: String,
    val category: ContentCategory,
    val allowed: Boolean,
    val reason: String,
    val source: ClassificationSource,
    val timestampMs: Long
)
