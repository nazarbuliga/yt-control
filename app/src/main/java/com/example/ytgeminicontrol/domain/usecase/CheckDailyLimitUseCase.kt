package com.example.ytgeminicontrol.domain.usecase

import com.example.ytgeminicontrol.data.local.AppDao
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.ContentClassification
import com.example.ytgeminicontrol.domain.model.WatchStats
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

enum class BlockReasonType {
    SHORTS_BLOCKED,
    CONTENT_BLOCKED,
    DAILY_LIMIT_EXCEEDED
}

sealed interface LimitDecision {
    data object Allow : LimitDecision
    data class Block(
        val type: BlockReasonType,
        val message: String
    ) : LimitDecision
}

@Singleton
class CheckDailyLimitUseCase @Inject constructor(
    private val appDao: AppDao
) {
    fun evaluate(
        classification: ContentClassification,
        stats: WatchStats,
        settings: AppSettings
    ): LimitDecision {
        // Shorts check (separate existing rules remain untouched)
        if (classification.category == ContentCategory.SHORTS &&
            (settings.blockShorts || !classification.allow)
        ) {
            return LimitDecision.Block(
                type = BlockReasonType.SHORTS_BLOCKED,
                message = "YouTube Shorts заблоковано"
            )
        }

        // Fail-open fallback (e.g. HTTP 503/network error): never block on transient errors
        if (classification.source == ClassificationSource.FALLBACK) {
            return LimitDecision.Allow
        }

        // All non-Shorts entertainment (from AI, local ML, cache, or even channel blacklist)
        // is allowed until the daily entertainment limit is exhausted.
        if (classification.category == ContentCategory.ENTERTAINMENT) {
            return evaluateDailyLimit(stats, settings)
        }

        // Explicitly disallowed non-entertainment content
        if (!classification.allow) {
            return LimitDecision.Block(
                type = BlockReasonType.CONTENT_BLOCKED,
                message = classification.reason.ifBlank { "Контент заблоковано правилами" }
            )
        }

        // Education / self-development has no daily time limit
        if (classification.category == ContentCategory.EDUCATION) {
            return LimitDecision.Allow
        }

        // Shorts (when shorts not outright blocked) consume daily limit
        return evaluateDailyLimit(stats, settings)
    }

    private fun evaluateDailyLimit(
        stats: WatchStats,
        settings: AppSettings
    ): LimitDecision {
        return if (stats.isLimitExceeded) {
            val message = if (settings.dailyLimitMinutes == 0) {
                "Режим 0 с: розважальний контент заблоковано"
            } else {
                "Денний ліміт розважального контенту (${settings.dailyLimitMinutes} хв) вичерпано"
            }
            LimitDecision.Block(
                type = BlockReasonType.DAILY_LIMIT_EXCEEDED,
                message = message
            )
        } else {
            LimitDecision.Allow
        }
    }

    suspend fun getTodayStats(
        dailyLimitMinutes: Int,
        date: String = todayDateKey(),
        shortFormDailyLimitMinutes: Int = AppSettings.DEFAULT_SHORT_FORM_DAILY_LIMIT_MINUTES
    ): WatchStats {
        val entity = appDao.getDailyStats(date)
        return WatchStats(
            date = date,
            educationSeconds = entity?.educationSeconds ?: 0L,
            entertainmentSeconds = entity?.entertainmentSeconds ?: 0L,
            blockedCount = entity?.blockedCount ?: 0,
            dailyLimitMinutes = dailyLimitMinutes,
            shortFormSeconds = entity?.shortFormSeconds ?: 0L,
            shortFormDailyLimitMinutes = shortFormDailyLimitMinutes
        )
    }

    suspend fun recordWatchDuration(
        category: ContentCategory,
        rawDeltaSeconds: Long,
        date: String = todayDateKey()
    ) {
        val clampedSeconds = clampWatchDelta(rawDeltaSeconds)
        if (clampedSeconds <= 0L) return
        val isEducation = category == ContentCategory.EDUCATION
        appDao.addWatchSeconds(
            date = date,
            isEducation = isEducation,
            deltaSeconds = clampedSeconds
        )
    }

    suspend fun recordShortFormDuration(
        rawDeltaSeconds: Long,
        date: String = todayDateKey()
    ) {
        val clampedSeconds = clampWatchDelta(rawDeltaSeconds)
        if (clampedSeconds <= 0L) return
        appDao.addShortFormSeconds(
            date = date,
            deltaSeconds = clampedSeconds
        )
    }

    suspend fun recordBlockedEvent(date: String = todayDateKey()) {
        appDao.recordBlock(date)
    }

    fun clampWatchDelta(rawDeltaSeconds: Long): Long =
        rawDeltaSeconds.coerceIn(0L, MAX_SINGLE_TICK_SECONDS)

    companion object {
        const val MAX_SINGLE_TICK_SECONDS = 60L
        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

        fun todayDateKey(): String = LocalDate.now().format(DATE_FORMATTER)
    }
}
