package com.example.ytgeminicontrol.domain.model

data class WatchStats(
    val date: String,
    val educationSeconds: Long = 0L,
    val entertainmentSeconds: Long = 0L,
    val blockedCount: Int = 0,
    val dailyLimitMinutes: Int = AppSettings.DEFAULT_DAILY_LIMIT_MINUTES,
    val shortFormSeconds: Long = 0L,
    val shortFormDailyLimitMinutes: Int = AppSettings.DEFAULT_SHORT_FORM_DAILY_LIMIT_MINUTES
) {
    val dailyLimitSeconds: Long
        get() = dailyLimitMinutes.coerceAtLeast(0) * 60L

    val remainingEntertainmentSeconds: Long
        get() = (dailyLimitSeconds - entertainmentSeconds).coerceAtLeast(0L)

    val isLimitExceeded: Boolean
        get() = entertainmentSeconds >= dailyLimitSeconds

    val progressFraction: Float
        get() = if (dailyLimitSeconds <= 0L) {
            1f
        } else {
            (entertainmentSeconds.toFloat() / dailyLimitSeconds.toFloat()).coerceIn(0f, 1f)
        }

    val shortFormDailyLimitSeconds: Long
        get() = shortFormDailyLimitMinutes.coerceAtLeast(0) * 60L

    val remainingShortFormSeconds: Long
        get() = (shortFormDailyLimitSeconds - shortFormSeconds).coerceAtLeast(0L)

    val isShortFormLimitExceeded: Boolean
        get() = shortFormSeconds >= shortFormDailyLimitSeconds

    val shortFormProgressFraction: Float
        get() = if (shortFormDailyLimitSeconds <= 0L) {
            1f
        } else {
            (shortFormSeconds.toFloat() / shortFormDailyLimitSeconds.toFloat()).coerceIn(0f, 1f)
        }
}
