package com.example.ytgeminicontrol.domain.usecase

import com.example.ytgeminicontrol.data.local.AppDao
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.ContentClassification
import com.example.ytgeminicontrol.domain.model.WatchStats
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
    fun `blocks blacklisted content regardless of remaining time`() {
        val classification = ContentClassification(
            allow = false,
            category = ContentCategory.ENTERTAINMENT,
            reason = "Канал у чорному списку",
            source = ClassificationSource.BLACKLIST
        )
        val stats = WatchStats(date = "2026-12-21", entertainmentSeconds = 0L, dailyLimitMinutes = 120)
        val settings = AppSettings(dailyLimitMinutes = 120)

        val decision = useCase.evaluate(classification, stats, settings)
        assertTrue(decision is LimitDecision.Block)
        assertEquals(BlockReasonType.CONTENT_BLOCKED, (decision as LimitDecision.Block).type)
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
}
