package com.example.ytgeminicontrol.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.ytgeminicontrol.data.local.DataStorePreferences
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.ContentClassification
import com.example.ytgeminicontrol.domain.model.VideoInfo
import com.example.ytgeminicontrol.domain.usecase.AnalyzeVideoUseCase
import com.example.ytgeminicontrol.domain.usecase.CheckDailyLimitUseCase
import com.example.ytgeminicontrol.domain.usecase.LimitDecision
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

private data class ActiveSession(
    val videoKey: String,
    val classification: ContentClassification,
    val lastTickMs: Long,
    val pendingFlushSeconds: Long = 0L
)

@AndroidEntryPoint
class YouTubeAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var nodeFinder: NodeFinder

    @Inject
    lateinit var analyzeVideoUseCase: AnalyzeVideoUseCase

    @Inject
    lateinit var checkDailyLimitUseCase: CheckDailyLimitUseCase

    @Inject
    lateinit var preferences: DataStorePreferences

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionMutex = Mutex()
    private val lastBlockActionMs = AtomicLong(0L)

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    @Volatile
    private var inFlightVideoKey: String? = null

    private var activeSession: ActiveSession? = null
    private var settingsJob: Job? = null
    private var debounceJob: Job? = null
    private var analysisJob: Job? = null
    private var watchTickerJob: Job? = null
    private var screenOffReceiverRegistered = false

    private val powerManager: PowerManager? by lazy {
        getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                serviceScope.launch {
                    clearActiveSession(flushPending = true)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        settingsJob?.cancel()
        settingsJob = serviceScope.launch {
            preferences.settingsFlow.collect { settings ->
                currentSettings = settings
            }
        }
        registerScreenOffReceiver()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.packageName?.toString() != YOUTUBE_PACKAGE) return

        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val debounceDelayMs = currentSettings.debounceMs
        debounceJob?.cancel()
        debounceJob = serviceScope.launch {
            delay(debounceDelayMs)
            inspectCurrentWindow()
        }
    }

    override fun onInterrupt() {
        debounceJob?.cancel()
        analysisJob?.cancel()
        serviceScope.launch {
            clearActiveSession(flushPending = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterScreenOffReceiver()
        debounceJob?.cancel()
        analysisJob?.cancel()
        watchTickerJob?.cancel()
        settingsJob?.cancel()
        serviceScope.cancel()
    }

    private suspend fun inspectCurrentWindow() {
        if (!isScreenInteractive()) {
            clearActiveSession(flushPending = true)
            return
        }

        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val videoInfo: VideoInfo? = try {
            if (root.packageName?.toString() != YOUTUBE_PACKAGE) {
                null
            } else {
                nodeFinder.extractVideoInfo(root)
            }
        } catch (_: Exception) {
            null
        } finally {
            nodeFinder.safeRecycle(root)
        }

        if (videoInfo == null) {
            clearActiveSession(flushPending = true)
            return
        }

        val currentKey = videoInfo.cacheKey

        // If the same video is already being analyzed, let the in-flight analysis finish
        if (currentKey == inFlightVideoKey && analysisJob?.isActive == true) {
            return
        }

        val existingSession = sessionMutex.withLock { activeSession }
        if (existingSession != null && existingSession.videoKey == currentKey) {
            val settings = currentSettings
            val stats = checkDailyLimitUseCase.getTodayStats(settings.dailyLimitMinutes)
            val decision = checkDailyLimitUseCase.evaluate(existingSession.classification, stats, settings)
            if (decision is LimitDecision.Block) {
                enforceBlock(decision.message)
                clearActiveSession(flushPending = true)
            }
            return
        }

        // New video detected: cancel any stale analysis for a previous video and start fresh
        analysisJob?.cancel()
        inFlightVideoKey = currentKey
        analysisJob = serviceScope.launch {
            try {
                analyzeAndEnforce(videoInfo)
            } finally {
                if (inFlightVideoKey == currentKey) {
                    inFlightVideoKey = null
                }
            }
        }
    }

    private suspend fun analyzeAndEnforce(videoInfo: VideoInfo) {
        val settings = currentSettings
        val preStats = checkDailyLimitUseCase.getTodayStats(settings.dailyLimitMinutes)
        val classification = analyzeVideoUseCase(
            video = videoInfo,
            settingsOverride = settings,
            isDailyLimitExceeded = preStats.isLimitExceeded,
            recordLog = true
        )

        // Re-verify YouTube is still in the foreground after async network/DB work
        if (!isYouTubeForeground() || !isScreenInteractive()) {
            clearActiveSession(flushPending = true)
            return
        }

        val latestSettings = currentSettings
        val stats = checkDailyLimitUseCase.getTodayStats(latestSettings.dailyLimitMinutes)
        when (val decision = checkDailyLimitUseCase.evaluate(classification, stats, latestSettings)) {
            is LimitDecision.Block -> {
                enforceBlock(decision.message)
                clearActiveSession(flushPending = true)
            }
            is LimitDecision.Allow -> {
                switchActiveSession(videoInfo.cacheKey, classification)
            }
        }
    }

    private suspend fun switchActiveSession(
        videoKey: String,
        classification: ContentClassification
    ) {
        val now = System.currentTimeMillis()
        var secondsToFlush = 0L
        var previousCategory: ContentCategory? = null

        sessionMutex.withLock {
            val prev = activeSession
            if (prev != null) {
                val delta = ((now - prev.lastTickMs) / 1000L).coerceAtLeast(0L)
                secondsToFlush = prev.pendingFlushSeconds + checkDailyLimitUseCase.clampWatchDelta(delta)
                previousCategory = prev.classification.category
            }
            activeSession = ActiveSession(
                videoKey = videoKey,
                classification = classification,
                lastTickMs = now,
                pendingFlushSeconds = 0L
            )
        }

        if (secondsToFlush > 0L && previousCategory != null) {
            flushWatchSecondsSafe(previousCategory!!, secondsToFlush)
        }

        ensureWatchTickerRunning()
    }

    private suspend fun ensureWatchTickerRunning() {
        sessionMutex.withLock {
            if (watchTickerJob?.isActive == true) return
            watchTickerJob = serviceScope.launch {
                while (isActive) {
                    delay(WATCH_TICK_INTERVAL_MS)

                    if (!isScreenInteractive() || !isYouTubeForeground()) {
                        clearActiveSession(flushPending = true)
                        break
                    }

                    val now = System.currentTimeMillis()
                    var flushCategory: ContentCategory? = null
                    var flushSeconds = 0L
                    var currentClassification: ContentClassification? = null
                    var pendingAfterTick = 0L

                    sessionMutex.withLock {
                        val session = activeSession ?: return@withLock
                        val elapsed = checkDailyLimitUseCase.clampWatchDelta(
                            ((now - session.lastTickMs) / 1000L).coerceAtLeast(0L)
                        )
                        val accumulated = session.pendingFlushSeconds + elapsed
                        currentClassification = session.classification

                        if (accumulated >= WATCH_FLUSH_THRESHOLD_SECONDS) {
                            flushCategory = session.classification.category
                            flushSeconds = accumulated
                            activeSession = session.copy(lastTickMs = now, pendingFlushSeconds = 0L)
                            pendingAfterTick = 0L
                        } else {
                            activeSession = session.copy(lastTickMs = now, pendingFlushSeconds = accumulated)
                            pendingAfterTick = accumulated
                        }
                    }

                    val activeClass = currentClassification ?: break

                    if (flushSeconds > 0L && flushCategory != null) {
                        flushWatchSecondsSafe(flushCategory!!, flushSeconds)
                    }

                    // Educational content has no daily limit — skip DB stats polling
                    if (activeClass.category == ContentCategory.EDUCATION) continue

                    val settings = currentSettings
                    val stats = checkDailyLimitUseCase.getTodayStats(settings.dailyLimitMinutes)
                    val effectiveStats = stats.copy(
                        entertainmentSeconds = stats.entertainmentSeconds + pendingAfterTick
                    )

                    // Flush eagerly when close to the daily limit so UI & DB stay exact
                    if (effectiveStats.remainingEntertainmentSeconds <= WATCH_TICK_INTERVAL_MS / 1000L &&
                        pendingAfterTick > 0L
                    ) {
                        val eagerFlush = sessionMutex.withLock {
                            val s = activeSession
                            if (s != null && s.pendingFlushSeconds > 0L) {
                                val sec = s.pendingFlushSeconds
                                activeSession = s.copy(pendingFlushSeconds = 0L)
                                sec
                            } else {
                                0L
                            }
                        }
                        if (eagerFlush > 0L) {
                            flushWatchSecondsSafe(activeClass.category, eagerFlush)
                        }
                    }

                    val decision = checkDailyLimitUseCase.evaluate(activeClass, effectiveStats, settings)
                    if (decision is LimitDecision.Block) {
                        enforceBlock(decision.message)
                        clearActiveSession(flushPending = true)
                        break
                    }
                }
            }
        }
    }

    private suspend fun clearActiveSession(flushPending: Boolean) {
        val now = System.currentTimeMillis()
        var categoryToFlush: ContentCategory? = null
        var secondsToFlush = 0L
        var jobToCancel: Job? = null

        sessionMutex.withLock {
            val prev = activeSession
            activeSession = null
            jobToCancel = watchTickerJob
            watchTickerJob = null
            if (flushPending && prev != null) {
                val delta = checkDailyLimitUseCase.clampWatchDelta(
                    ((now - prev.lastTickMs) / 1000L).coerceAtLeast(0L)
                )
                secondsToFlush = prev.pendingFlushSeconds + delta
                categoryToFlush = prev.classification.category
            }
        }

        if (secondsToFlush > 0L && categoryToFlush != null) {
            withContext(NonCancellable) {
                flushWatchSecondsSafe(categoryToFlush!!, secondsToFlush)
            }
        }

        val currentJob = currentCoroutineContext()[Job]
        if (jobToCancel != null && jobToCancel !== currentJob) {
            jobToCancel?.cancel()
        }
    }

    private suspend fun flushWatchSecondsSafe(category: ContentCategory, totalSeconds: Long) {
        var remaining = totalSeconds
        while (remaining > 0L) {
            val chunk = remaining.coerceAtMost(CheckDailyLimitUseCase.MAX_SINGLE_TICK_SECONDS)
            try {
                checkDailyLimitUseCase.recordWatchDuration(
                    category = category,
                    rawDeltaSeconds = chunk
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                break
            }
            remaining -= chunk
        }
    }

    private suspend fun enforceBlock(message: String) {
        val now = System.currentTimeMillis()
        while (true) {
            val prev = lastBlockActionMs.get()
            if (now - prev < BLOCK_COOLDOWN_MS) return
            if (lastBlockActionMs.compareAndSet(prev, now)) break
        }

        try {
            checkDailyLimitUseCase.recordBlockedEvent()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best effort stats update
        }

        mainHandler.post {
            performGlobalAction(GLOBAL_ACTION_BACK)
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun isYouTubeForeground(): Boolean {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return false
        return try {
            root.packageName?.toString() == YOUTUBE_PACKAGE
        } finally {
            nodeFinder.safeRecycle(root)
        }
    }

    private fun isScreenInteractive(): Boolean =
        powerManager?.isInteractive ?: true

    private fun registerScreenOffReceiver() {
        if (screenOffReceiverRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenOffReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenOffReceiverRegistered = true
        }
    }

    private fun unregisterScreenOffReceiver() {
        if (!screenOffReceiverRegistered) return
        runCatching {
            unregisterReceiver(screenOffReceiver)
            screenOffReceiverRegistered = false
        }
    }

    companion object {
        const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        private const val WATCH_TICK_INTERVAL_MS = 10_000L
        private const val WATCH_FLUSH_THRESHOLD_SECONDS = 30L
        private const val BLOCK_COOLDOWN_MS = 2_500L

        fun isEnabled(context: Context): Boolean {
            val expectedComponent = ComponentName(context, YouTubeAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            return enabledServices
                .split(':')
                .mapNotNull { ComponentName.unflattenFromString(it) }
                .any { it == expectedComponent }
        }
    }
}
