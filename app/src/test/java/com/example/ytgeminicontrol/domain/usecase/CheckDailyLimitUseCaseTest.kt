package com.example.ytgeminicontrol.domain.usecase

import com.example.ytgeminicontrol.data.local.AppDao
import com.example.ytgeminicontrol.data.local.DailyWatchStatsEntity
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.ContentClassification
import com.example.ytgeminicontrol.domain.model.WatchStats
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CheckDailyLimitUseCaseTest {

    private lateinit var appDao: AppDao
    private lateinit var useCase: CheckDailyLimitUseCase

    @Before
    fun setUp() {
        appDao = mockk(relaxed = true)
        useCase = CheckDailyLimitUseCase(appDao)
    }

    @Test
    fun `allows education content even when entertainment limit is exceeded`() {
        val classification = ContentClassification(
            allow = true,
            category = ContentCategory.EDUCATION,
            reason = "Наукова лекція"
        )
        val stats = WatchStats(
            date = "2026-12-21",
            entertainmentSeconds = 7200L,
            dailyLimitMinutes = 60
        )
        val settings = AppSettings(dailyLimitMinutes = 60, blockShorts = true)

        val decision = useCase.evaluate(classification, stats, settings)
        assertEquals(LimitDecision.Allow, decision)
    }

    @Test
    fun `blocks entertainment when daily limit is reached`() {
        val classification = ContentClassification(
            allow = true,
            category = ContentCategory.ENTERTAINMENT,
            reason = "Влог"
        )
        val stats = WatchStats(
            date = "2026-12-21",
            entertainmentSeconds = 3600L,
            dailyLimitMinutes = 60
        )
        val settings = AppSettings(dailyLimitMinutes = 60)

        val decision = useCase.evaluate(classification, stats, settings)
        assertTrue(decision is LimitDecision.Block)
        assertEquals(BlockReasonType.DAILY_LIMIT_EXCEEDED, (decision as LimitDecision.Block).type)
    }

    @Test
    fun `allows entertainment when under daily limit`() {
        val classification = ContentClassification(
            allow = true,
            category = ContentCategory.ENTERTAINMENT,
            reason = "Подкаст"
        )
        val stats = WatchStats(
            date = "2026-12-21",
            entertainmentSeconds = 1800L,
            dailyLimitMinutes = 90
        )
        val settings = AppSettings(dailyLimitMinutes = 90)

        val decision = useCase.evaluate(classification, stats, settings)
        assertEquals(LimitDecision.Allow, decision)
    }

    @Test
    fun `blocks shorts immediately when shorts blocking is enabled`() {
        val classification = ContentClassification(
            allow = true,
            category = ContentCategory.SHORTS,
            reason = "Short clip"
        )
        val stats = WatchStats(date = "2026-12-21", entertainmentSeconds = 0L, dailyLimitMinutes = 90)
        val settings = AppSettings(dailyLimitMinutes = 90, blockShorts = true)

        val decision = useCase.evaluate(classification, stats, settings)
        assertTrue(decision is LimitDecision.Block)
        assertEquals(BlockReasonType.SHORTS_BLOCKED, (decision as LimitDecision.Block).type)
    }

    @Test
    fun `allows blacklisted entertainment while daily limit has remaining time`() {
        val classification = ContentClassification(
            allow = false,
            category = ContentCategory.ENTERTAINMENT,
            reason = "Канал у чорному списку",
            source = ClassificationSource.BLACKLIST
        )
        val stats = WatchStats(date = "2026-12-21", entertainmentSeconds = 0L, dailyLimitMinutes = 120)
        val settings = AppSettings(dailyLimitMinutes = 120)

        val decision = useCase.evaluate(classification, stats, settings)
        assertEquals(LimitDecision.Allow, decision)
    }

    @Test
    fun `blocks blacklisted entertainment once daily limit is exhausted`() {
        val classification = ContentClassification(
            allow = false,
            category = ContentCategory.ENTERTAINMENT,
            reason = "Канал у чорному списку",
            source = ClassificationSource.BLACKLIST
        )
        val stats = WatchStats(date = "2026-12-21", entertainmentSeconds = 3600L, dailyLimitMinutes = 60)
        val settings = AppSettings(dailyLimitMinutes = 60)

        val decision = useCase.evaluate(classification, stats, settings)
        assertTrue(decision is LimitDecision.Block)
        assertEquals(BlockReasonType.DAILY_LIMIT_EXCEEDED, (decision as LimitDecision.Block).type)
    }

    @Test
    fun `allows ai and local ml entertainment with allow false while under daily limit`() {
        val stats = WatchStats(date = "2026-12-21", entertainmentSeconds = 600L, dailyLimitMinutes = 60)
        val settings = AppSettings(dailyLimitMinutes = 60)

        val sources = listOf(
            ClassificationSource.GEMINI_API,
            ClassificationSource.LOCAL_ML,
            ClassificationSource.DB_CACHE,
            ClassificationSource.MEMORY_CACHE
        )
        sources.forEach { source ->
            val decision = useCase.evaluate(
                classification = ContentClassification(
                    allow = false,
                    category = ContentCategory.ENTERTAINMENT,
                    reason = "Розваги",
                    source = source
                ),
                stats = stats,
                settings = settings
            )
            assertEquals("Expected Allow for $source while under limit", LimitDecision.Allow, decision)
        }
    }

    @Test
    fun `blocks ai and local ml entertainment with allow false once daily limit is exceeded`() {
        val stats = WatchStats(date = "2026-12-21", entertainmentSeconds = 3600L, dailyLimitMinutes = 60)
        val settings = AppSettings(dailyLimitMinutes = 60)

        val sources = listOf(
            ClassificationSource.GEMINI_API,
            ClassificationSource.LOCAL_ML,
            ClassificationSource.DB_CACHE,
            ClassificationSource.MEMORY_CACHE
        )
        sources.forEach { source ->
            val decision = useCase.evaluate(
                classification = ContentClassification(
                    allow = false,
                    category = ContentCategory.ENTERTAINMENT,
                    reason = "Розваги",
                    source = source
                ),
                stats = stats,
                settings = settings
            )
            assertTrue("Expected Block for $source when limit exceeded", decision is LimitDecision.Block)
            assertEquals(BlockReasonType.DAILY_LIMIT_EXCEEDED, (decision as LimitDecision.Block).type)
        }
    }

    @Test
    fun `blocks entertainment with allow false immediately in 0s mode while allowing education`() {
        val stats = WatchStats(date = "2026-12-21", entertainmentSeconds = 0L, dailyLimitMinutes = 0)
        val settings = AppSettings(dailyLimitMinutes = 0, blockShorts = true)

        val entertainmentDecision = useCase.evaluate(
            classification = ContentClassification(
                allow = false,
                category = ContentCategory.ENTERTAINMENT,
                reason = "Мем",
                source = ClassificationSource.GEMINI_API
            ),
            stats = stats,
            settings = settings
        )
        assertTrue(entertainmentDecision is LimitDecision.Block)
        assertEquals(BlockReasonType.DAILY_LIMIT_EXCEEDED, (entertainmentDecision as LimitDecision.Block).type)

        val educationDecision = useCase.evaluate(
            classification = ContentClassification(
                allow = true,
                category = ContentCategory.EDUCATION,
                reason = "Лекція",
                source = ClassificationSource.GEMINI_API
            ),
            stats = stats,
            settings = settings
        )
        assertEquals(LimitDecision.Allow, educationDecision)
    }

    @Test
    fun `records education watch duration with isEducation true so it never counts toward entertainment limit`() = runTest {
        useCase.recordWatchDuration(
            category = ContentCategory.EDUCATION,
            rawDeltaSeconds = 45L,
            date = "2026-12-21"
        )

        coVerify(exactly = 1) {
            appDao.addWatchSeconds(
                date = "2026-12-21",
                isEducation = true,
                deltaSeconds = 45L
            )
        }
    }

    @Test
    fun `watch stats ignores education seconds when computing entertainment limit and progress`() {
        val stats = WatchStats(
            date = "2026-12-21",
            educationSeconds = 7200L,
            entertainmentSeconds = 900L,
            dailyLimitMinutes = 60
        )

        assertEquals(3600L, stats.dailyLimitSeconds)
        assertEquals(2700L, stats.remainingEntertainmentSeconds)
        assertFalse(stats.isLimitExceeded)
        assertEquals(0.25f, stats.progressFraction, 0.001f)
    }

    @Test
    fun `clamps excessive watch tick delta to prevent background inflation`() = runTest {
        useCase.recordWatchDuration(
            category = ContentCategory.ENTERTAINMENT,
            rawDeltaSeconds = 999L,
            date = "2026-12-21"
        )

        coVerify(exactly = 1) {
            appDao.addWatchSeconds(
                date = "2026-12-21",
                isEducation = false,
                deltaSeconds = CheckDailyLimitUseCase.MAX_SINGLE_TICK_SECONDS
            )
        }
    }

    @Test
    fun `blocks entertainment immediately in 0s mode while allowing education`() {
        val settings = AppSettings(dailyLimitMinutes = 0, blockShorts = true)
        val stats = WatchStats(
            date = "2026-12-21",
            entertainmentSeconds = 0L,
            dailyLimitMinutes = 0
        )

        val entertainmentDecision = useCase.evaluate(
            classification = ContentClassification(
                allow = true,
                category = ContentCategory.ENTERTAINMENT,
                reason = "Розважальне відео"
            ),
            stats = stats,
            settings = settings
        )
        assertTrue(entertainmentDecision is LimitDecision.Block)
        assertEquals(
            BlockReasonType.DAILY_LIMIT_EXCEEDED,
            (entertainmentDecision as LimitDecision.Block).type
        )

        val educationDecision = useCase.evaluate(
            classification = ContentClassification(
                allow = true,
                category = ContentCategory.EDUCATION,
                reason = "Лекція"
            ),
            stats = stats,
            settings = settings
        )
        assertEquals(LimitDecision.Allow, educationDecision)
    }

    @Test
    fun `allows fail-open FALLBACK classification even in 0s daily limit mode`() {
        val settings = AppSettings(dailyLimitMinutes = 0, blockShorts = false)
        val stats = WatchStats(
            date = "2026-12-21",
            entertainmentSeconds = 0L,
            dailyLimitMinutes = 0
        )

        val fallbackDecision = useCase.evaluate(
            classification = ContentClassification(
                allow = true,
                category = ContentCategory.ENTERTAINMENT,
                reason = "Мережева помилка (503)",
                source = ClassificationSource.FALLBACK
            ),
            stats = stats,
            settings = settings
        )
        assertEquals(LimitDecision.Allow, fallbackDecision)
    }

    @Test
    fun `clamps excessive short-form tick delta and records to dao`() = runTest {
        useCase.recordShortFormDuration(
            rawDeltaSeconds = 500L,
            date = "2026-12-21"
        )

        coVerify(exactly = 1) {
            appDao.addShortFormSeconds(
                date = "2026-12-21",
                deltaSeconds = CheckDailyLimitUseCase.MAX_SINGLE_TICK_SECONDS
            )
        }
    }

    @Test
    fun `getTodayStats populates short-form seconds and limit`() = runTest {
        coEvery { appDao.getDailyStats("2026-12-21") } returns DailyWatchStatsEntity(
            date = "2026-12-21",
            educationSeconds = 120L,
            entertainmentSeconds = 300L,
            blockedCount = 2,
            shortFormSeconds = 900L
        )

        val stats = useCase.getTodayStats(
            dailyLimitMinutes = 60,
            date = "2026-12-21",
            shortFormDailyLimitMinutes = 30
        )

        assertEquals(900L, stats.shortFormSeconds)
        assertEquals(30, stats.shortFormDailyLimitMinutes)
        assertEquals(1800L, stats.shortFormDailyLimitSeconds)
        assertEquals(900L, stats.remainingShortFormSeconds)
        assertFalse(stats.isShortFormLimitExceeded)
        assertEquals(0.5f, stats.shortFormProgressFraction, 0.001f)
    }

    @Test
    fun `watch stats treats zero short-form limit as immediately exceeded`() {
        val stats = WatchStats(
            date = "2026-12-21",
            shortFormSeconds = 0L,
            shortFormDailyLimitMinutes = 0
        )

        assertEquals(0L, stats.shortFormDailyLimitSeconds)
        assertEquals(0L, stats.remainingShortFormSeconds)
        assertTrue(stats.isShortFormLimitExceeded)
        assertEquals(1f, stats.shortFormProgressFraction, 0.001f)
    }
}
