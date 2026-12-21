package com.example.ytgeminicontrol.domain.usecase

import com.example.ytgeminicontrol.data.gemini.GeminiApiService
import com.example.ytgeminicontrol.data.gemini.GeminiCandidate
import com.example.ytgeminicontrol.data.gemini.GeminiResponse
import com.example.ytgeminicontrol.data.gemini.GeminiResponseContent
import com.example.ytgeminicontrol.data.gemini.GeminiResponsePart
import com.example.ytgeminicontrol.data.local.AppDao
import com.example.ytgeminicontrol.data.local.ChannelRuleEntity
import com.example.ytgeminicontrol.data.local.DataStorePreferences
import com.example.ytgeminicontrol.data.local.VideoCacheEntity
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.RuleType
import com.example.ytgeminicontrol.domain.model.VideoInfo
import com.example.ytgeminicontrol.domain.parser.ActionParser
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class AnalyzeVideoUseCaseTest {

    private lateinit var appDao: AppDao
    private lateinit var preferences: DataStorePreferences
    private lateinit var geminiApiService: GeminiApiService
    private lateinit var useCase: AnalyzeVideoUseCase

    @Before
    fun setUp() {
        appDao = mockk(relaxed = true)
        coEvery { appDao.getChannelRule(any()) } returns null
        coEvery { appDao.getCachedClassification(any()) } returns null
        preferences = mockk()
        geminiApiService = mockk()
        val parser = ActionParser(Json { ignoreUnknownKeys = true; isLenient = true })
        useCase = AnalyzeVideoUseCase(appDao, preferences, geminiApiService, parser)
    }

    @Test
    fun `blocks shorts locally without calling gemini api`() = runTest {
        coEvery { preferences.getSettingsSnapshot() } returns AppSettings(
            apiKey = "test-key",
            blockShorts = true
        )

        val result = useCase(
            video = VideoInfo(title = "Funny cat", channel = "@cats", isShorts = true),
            nowMs = 1_000L
        )

        assertFalse(result.allow)
        assertEquals(ContentCategory.SHORTS, result.category)
        assertEquals(ClassificationSource.LOCAL_SHORTS_RULE, result.source)
        coVerify(exactly = 0) { geminiApiService.generateContent(any(), any(), any()) }
    }

    @Test
    fun `blocks shorts locally without calling gemini api when daily limit is exceeded`() = runTest {
        val result = useCase(
            video = VideoInfo(title = "Random clip", channel = "@random", isShorts = true),
            settingsOverride = AppSettings(apiKey = "test-key", blockShorts = false),
            isDailyLimitExceeded = true,
            nowMs = 1_000L
        )

        assertFalse(result.allow)
        assertEquals(ContentCategory.SHORTS, result.category)
        assertEquals(ClassificationSource.LOCAL_SHORTS_RULE, result.source)
        coVerify(exactly = 0) { geminiApiService.generateContent(any(), any(), any()) }
    }

    @Test
    fun `uses channel whitelist locally without calling gemini api`() = runTest {
        coEvery { preferences.getSettingsSnapshot() } returns AppSettings(apiKey = "test-key")
        coEvery { appDao.getChannelRule("3blue1brown") } returns ChannelRuleEntity(
            channelNormalized = "3blue1brown",
            displayName = "3Blue1Brown",
            ruleType = RuleType.WHITELIST.name,
            createdAtMs = 100L
        )

        val result = useCase(
            video = VideoInfo(title = "Linear algebra", channel = "3Blue1Brown", isShorts = false),
            nowMs = 1_000L
        )

        assertTrue(result.allow)
        assertEquals(ContentCategory.EDUCATION, result.category)
        assertEquals(ClassificationSource.WHITELIST, result.source)
        coVerify(exactly = 0) { geminiApiService.generateContent(any(), any(), any()) }
    }

    @Test
    fun `uses room cache hit without calling gemini api`() = runTest {
        val video = VideoInfo(title = "Quantum Mechanics 101", channel = "MIT OCW", isShorts = false)
        coEvery { preferences.getSettingsSnapshot() } returns AppSettings(apiKey = "test-key")
        coEvery { appDao.getChannelRule(any()) } returns null
        coEvery { appDao.getCachedClassification(video.cacheKey) } returns VideoCacheEntity(
            cacheKey = video.cacheKey,
            title = video.title,
            channel = video.channel,
            allow = true,
            category = ContentCategory.EDUCATION.name,
            reason = "Університетська лекція",
            cachedAtMs = 500L
        )

        val result = useCase(video = video, nowMs = 1_000L)

        assertTrue(result.allow)
        assertEquals(ContentCategory.EDUCATION, result.category)
        assertEquals(ClassificationSource.DB_CACHE, result.source)
        coVerify(exactly = 0) { geminiApiService.generateContent(any(), any(), any()) }
    }

    @Test
    fun `calls gemini on cache miss and persists result to room`() = runTest {
        val video = VideoInfo(title = "Stoicism Explained", channel = "Philosophy Tube", isShorts = false)
        coEvery { preferences.getSettingsSnapshot() } returns AppSettings(apiKey = "test-key")
        coEvery { appDao.getChannelRule(any()) } returns null
        coEvery { appDao.getCachedClassification(video.cacheKey) } returns null
        coEvery { geminiApiService.generateContent(any(), eq("test-key"), any()) } returns GeminiResponse(
            candidates = listOf(
                GeminiCandidate(
                    content = GeminiResponseContent(
                        parts = listOf(
                            GeminiResponsePart(
                                text = """{"allow":true,"category":"EDUCATION","reason":"Філософія та саморозвиток"}"""
                            )
                        )
                    )
                )
            )
        )

        val result = useCase(video = video, nowMs = 2_000L)

        assertTrue(result.allow)
        assertEquals(ContentCategory.EDUCATION, result.category)
        assertEquals(ClassificationSource.GEMINI_API, result.source)
        coVerify(exactly = 1) { appDao.upsertCachedClassification(any()) }
    }

    @Test
    fun `maps http 429 to informative fallback reason`() = runTest {
        val video = VideoInfo(title = "Gaming stream", channel = "GamerX", isShorts = false)
        coEvery { appDao.getChannelRule(any()) } returns null
        coEvery { appDao.getCachedClassification(video.cacheKey) } returns null
        val errorResponse = Response.error<GeminiResponse>(
            429,
            "{}".toResponseBody("application/json".toMediaType())
        )
        coEvery { geminiApiService.generateContent(any(), any(), any()) } throws HttpException(errorResponse)

        val result = useCase(
            video = video,
            settingsOverride = AppSettings(apiKey = "test-key"),
            nowMs = 3_000L
        )

        assertEquals(ClassificationSource.FALLBACK, result.source)
        assertTrue(result.reason.contains("429"))
    }

    @Test(expected = CancellationException::class)
    fun `propagates cancellation exception without swallowing`() = runTest {
        val video = VideoInfo(title = "Cancelled Video", channel = "TestChannel", isShorts = false)
        coEvery { appDao.getChannelRule(any()) } returns null
        coEvery { appDao.getCachedClassification(video.cacheKey) } returns null
        coEvery { geminiApiService.generateContent(any(), any(), any()) } throws CancellationException("cancelled")

        useCase(
            video = video,
            settingsOverride = AppSettings(apiKey = "test-key"),
            nowMs = 4_000L
        )
    }
}
