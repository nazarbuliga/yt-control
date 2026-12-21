package com.example.ytgeminicontrol.domain.usecase

import com.example.ytgeminicontrol.data.gemini.GeminiApiService
import com.example.ytgeminicontrol.data.gemini.GeminiContent
import com.example.ytgeminicontrol.data.gemini.GeminiGenerationConfig
import com.example.ytgeminicontrol.data.gemini.GeminiPart
import com.example.ytgeminicontrol.data.gemini.GeminiRequest
import com.example.ytgeminicontrol.data.local.AppDao
import com.example.ytgeminicontrol.data.local.DataStorePreferences
import com.example.ytgeminicontrol.data.local.VideoCacheEntity
import com.example.ytgeminicontrol.data.local.WatchLogEntity
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.ContentClassification
import com.example.ytgeminicontrol.domain.model.RuleType
import com.example.ytgeminicontrol.domain.model.VideoInfo
import com.example.ytgeminicontrol.domain.parser.ActionParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import retrofit2.HttpException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnalyzeVideoUseCase @Inject constructor(
    private val appDao: AppDao,
    private val preferences: DataStorePreferences,
    private val geminiApiService: GeminiApiService,
    private val actionParser: ActionParser
) {
    private val memoryCache: MutableMap<String, CachedEntry> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedEntry>(MAX_MEMORY_CACHE_SIZE + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry>?): Boolean {
                return size > MAX_MEMORY_CACHE_SIZE
            }
        }
    )

    private val inFlightRequests = ConcurrentHashMap<String, CompletableDeferred<ContentClassification>>()
    private val writeCounter = AtomicInteger(0)

    @Volatile
    private var preferredModel: String = GeminiApiService.DEFAULT_MODEL

    suspend operator fun invoke(
        video: VideoInfo,
        settingsOverride: AppSettings? = null,
        isDailyLimitExceeded: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        recordLog: Boolean = true
    ): ContentClassification {
        val settings = settingsOverride ?: preferences.getSettingsSnapshot()
        val result = classifyInternal(
            video = video,
            settings = settings,
            isDailyLimitExceeded = isDailyLimitExceeded,
            nowMs = nowMs
        )

        if (recordLog) {
            try {
                appDao.insertWatchLog(
                    WatchLogEntity(
                        title = video.title.take(160),
                        channel = video.channel.take(100),
                        category = result.category.name,
                        allowed = result.allow,
                        reason = result.reason.take(140),
                        source = result.source.name,
                        timestampMs = nowMs
                    )
                )
                if (writeCounter.incrementAndGet() % PRUNE_INTERVAL == 0) {
                    appDao.pruneWatchLogToLimit(MAX_WATCH_LOG_ROWS)
                    appDao.deleteExpiredCache(nowMs - CACHE_TTL_MS)
                    appDao.pruneCacheToLimit(MAX_DB_CACHE_ROWS)
                    val statsCutoff = LocalDate.now()
                        .minusDays(STATS_RETENTION_DAYS)
                        .format(DateTimeFormatter.ISO_LOCAL_DATE)
                    appDao.deleteOldDailyStats(statsCutoff)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Non-fatal: logging/pruning failure must not break content classification
            }
        }

        return result
    }

    fun invalidateMemoryCache() {
        memoryCache.clear()
    }

    private suspend fun classifyInternal(
        video: VideoInfo,
        settings: AppSettings,
        isDailyLimitExceeded: Boolean,
        nowMs: Long
    ): ContentClassification {
        // Tier 1a: Instant local Shorts blocking (0 API tokens)
        if (video.isShorts && settings.blockShorts) {
            return ContentClassification(
                allow = false,
                category = ContentCategory.SHORTS,
                reason = "YouTube Shorts заблоковано в налаштуваннях",
                source = ClassificationSource.LOCAL_SHORTS_RULE
            )
        }

        // Tier 1b: Local channel whitelist / blacklist (0 API tokens)
        if (video.normalizedChannel.isNotBlank()) {
            val rule = try {
                appDao.getChannelRule(video.normalizedChannel)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (rule != null) {
                return when (rule.ruleType) {
                    RuleType.WHITELIST.name -> ContentClassification(
                        allow = true,
                        category = ContentCategory.EDUCATION,
                        reason = "Канал у білому списку",
                        source = ClassificationSource.WHITELIST
                    )
                    RuleType.BLACKLIST.name -> ContentClassification(
                        allow = false,
                        category = ContentCategory.ENTERTAINMENT,
                        reason = "Канал у чорному списку",
                        source = ClassificationSource.BLACKLIST
                    )
                    else -> classifyWithCacheOrApi(video, settings, isDailyLimitExceeded, nowMs)
                }
            }
        }

        // Tier 1c: Zero-token Shorts block when daily entertainment limit is already exceeded
        if (video.isShorts && isDailyLimitExceeded) {
            return ContentClassification(
                allow = false,
                category = ContentCategory.SHORTS,
                reason = "Денний ліміт розваг вичерпано",
                source = ClassificationSource.LOCAL_SHORTS_RULE
            )
        }

        return classifyWithCacheOrApi(video, settings, isDailyLimitExceeded, nowMs)
    }

    private suspend fun classifyWithCacheOrApi(
        video: VideoInfo,
        settings: AppSettings,
        isDailyLimitExceeded: Boolean,
        nowMs: Long
    ): ContentClassification {
        val cacheKey = video.cacheKey

        // Tier 1d: Bounded in-memory LRU cache (0 DB reads, 0 API tokens)
        val memHit = memoryCache[cacheKey]
        if (memHit != null && (nowMs - memHit.cachedAtMs) < CACHE_TTL_MS) {
            return memHit.classification.copy(source = ClassificationSource.MEMORY_CACHE)
        }

        // Tier 1e: Local Room DB cache (0 API tokens)
        val dbHit = try {
            appDao.getCachedClassification(cacheKey)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (dbHit != null && (nowMs - dbHit.cachedAtMs) < CACHE_TTL_MS) {
            val classification = ContentClassification(
                allow = dbHit.allow,
                category = ContentCategory.fromRaw(dbHit.category),
                reason = dbHit.reason,
                source = ClassificationSource.DB_CACHE
            )
            memoryCache[cacheKey] = CachedEntry(classification, dbHit.cachedAtMs)
            return classification
        }

        // Tier 2: Gemini 2.5 Flash API (single-flight deduplicated by cacheKey)
        if (!settings.hasApiKey) {
            return ContentClassification(
                allow = !(video.isShorts && isDailyLimitExceeded),
                category = if (video.isShorts) ContentCategory.SHORTS else ContentCategory.ENTERTAINMENT,
                reason = "API-ключ Gemini не задано (локальний режим)",
                source = ClassificationSource.FALLBACK
            )
        }

        val existingDeferred = inFlightRequests[cacheKey]
        if (existingDeferred != null) {
            return existingDeferred.await()
        }

        val deferred = CompletableDeferred<ContentClassification>()
        val previous = inFlightRequests.putIfAbsent(cacheKey, deferred)
        if (previous != null) {
            return previous.await()
        }

        return try {
            val apiResult = callGeminiApi(video = video, apiKey = settings.apiKey)

            if (apiResult.source == ClassificationSource.GEMINI_API) {
                memoryCache[cacheKey] = CachedEntry(apiResult, nowMs)
                try {
                    appDao.upsertCachedClassification(
                        VideoCacheEntity(
                            cacheKey = cacheKey,
                            title = video.title.take(160),
                            channel = video.channel.take(100),
                            allow = apiResult.allow,
                            category = apiResult.category.name,
                            reason = apiResult.reason.take(140),
                            cachedAtMs = nowMs
                        )
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Cache write error is non-fatal
                }
            }

            deferred.complete(apiResult)
            apiResult
        } catch (e: CancellationException) {
            deferred.cancel(e)
            throw e
        } catch (e: Throwable) {
            deferred.completeExceptionally(e)
            throw e
        } finally {
            inFlightRequests.remove(cacheKey, deferred)
        }
    }

    private suspend fun callGeminiApi(
        video: VideoInfo,
        apiKey: String
    ): ContentClassification {
        val prompt = buildCompactPrompt(video)
        val request = GeminiRequest(
            contents = listOf(
                GeminiContent(
                    role = "user",
                    parts = listOf(GeminiPart(text = prompt))
                )
            ),
            generationConfig = GeminiGenerationConfig(
                temperature = 0.0,
                maxOutputTokens = 64,
                responseMimeType = "application/json"
            )
        )

        val modelsToTry = buildList {
            add(preferredModel)
            GeminiApiService.FALLBACK_MODELS.forEach { if (it != preferredModel) add(it) }
        }

        var lastHttpException: HttpException? = null

        for (model in modelsToTry) {
            try {
                val response = geminiApiService.generateContent(
                    model = model,
                    apiKey = apiKey,
                    request = request
                )
                preferredModel = model
                return if (response.error != null) {
                    ContentClassification(
                        allow = true,
                        category = ContentCategory.ENTERTAINMENT,
                        reason = "Помилка Gemini API (${response.error.code ?: "error"})",
                        source = ClassificationSource.FALLBACK
                    )
                } else {
                    actionParser.parse(response.firstText())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                lastHttpException = e
                if (e.code() == 404) {
                    continue
                }
                break
            } catch (_: Exception) {
                return ContentClassification(
                    allow = true,
                    category = if (video.isShorts) ContentCategory.SHORTS else ContentCategory.ENTERTAINMENT,
                    reason = "Немає з'єднання з Gemini API",
                    source = ClassificationSource.FALLBACK
                )
            }
        }

        val httpCode = lastHttpException?.code()
        val reason = when (httpCode) {
            401, 403 -> "Невірний або заблокований API-ключ (HTTP $httpCode)"
            404 -> "Модель Gemini недоступна для цього ключа (HTTP 404)"
            429 -> "Перевищено ліміт запитів Gemini (HTTP 429)"
            else -> "Помилка Gemini API (HTTP ${httpCode ?: "unknown"})"
        }
        return ContentClassification(
            allow = true,
            category = if (video.isShorts) ContentCategory.SHORTS else ContentCategory.ENTERTAINMENT,
            reason = reason,
            source = ClassificationSource.FALLBACK
        )
    }

    private fun buildCompactPrompt(video: VideoInfo): String {
        val safeTitle = video.title.replace("\n", " ").trim().take(110)
        val safeChannel = video.channel.replace("\n", " ").trim().take(50)
        val typeTag = if (video.isShorts) "SHORTS" else "VIDEO"
        return buildString(200) {
            append("JSON only:{\"allow\":bool,\"category\":\"EDUCATION\"|\"ENTERTAINMENT\"|\"SHORTS\",\"reason\":\"<=4 uk words\"}.")
            append("EDU=science,philosophy,study(allow:true).ENT/SHORTS=fun,memes,games.")
            append("T:$typeTag|V:$safeTitle|C:$safeChannel")
        }
    }

    private data class CachedEntry(
        val classification: ContentClassification,
        val cachedAtMs: Long
    )

    companion object {
        private const val MAX_MEMORY_CACHE_SIZE = 200
        private const val MAX_DB_CACHE_ROWS = 4000
        private const val MAX_WATCH_LOG_ROWS = 200
        private const val PRUNE_INTERVAL = 25
        private const val CACHE_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        private const val STATS_RETENTION_DAYS = 365L
    }
}
