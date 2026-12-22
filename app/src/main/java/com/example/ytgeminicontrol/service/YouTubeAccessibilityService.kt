package com.example.ytgeminicontrol.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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

    @Inject
    lateinit var mediaStateHolder: YouTubeMediaStateHolder

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionMutex = Mutex()
    private val lastBlockActionMs = AtomicLong(0L)
    private val lastBackActionMs = AtomicLong(0L)
    private val lastToastMs = AtomicLong(0L)
    private val lastStatsMs = AtomicLong(0L)

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    @Volatile
    private var inFlightVideoKey: String? = null

    @Volatile
    private var lastBlockedMessage: String? = null

    @Volatile
    private var lastBlockedVideoKey: String? = null

    @Volatile
    private var dismissedOverlayVideoKey: String? = null

    private var pendingEmptyChannelTitle: String? = null
    private var pendingEmptyChannelAtMs: Long = 0L

    private var activeSession: ActiveSession? = null
    private var settingsJob: Job? = null
    private var debounceJob: Job? = null
    private var analysisJob: Job? = null
    private var watchTickerJob: Job? = null
    private var blockedGuardJob: Job? = null
    private var screenOffReceiverRegistered = false
    private val lastInspectMs = AtomicLong(0L)

    private val audioManager: AudioManager? by lazy {
        getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    private val powerManager: PowerManager? by lazy {
        getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    private val blockOverlayManager: BlockOverlayManager by lazy {
        BlockOverlayManager(
            context = this,
            onDismiss = {
                dismissedOverlayVideoKey = lastBlockedVideoKey
                blockOverlayManager.hide()
                Log.d(TAG, "overlay dismissed by user for key=$dismissedOverlayVideoKey")
            }
        )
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
        val pkg = event.packageName?.toString()
        // Ignore events from our own package (including the overlay window itself)
        // and any events while the blocking overlay is actively covering YouTube.
        if (pkg == packageName || blockOverlayManager.isShowing) return
        if (pkg != YOUTUBE_PACKAGE) return

        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        // Use a non-starving throttle instead of cancelling debounce on every event:
        // YouTube continuously emits TYPE_WINDOW_CONTENT_CHANGED while a video plays,
        // which would otherwise cancel a classic debounce timer indefinitely.
        val isStateChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!isStateChange && debounceJob?.isActive == true) {
            return
        }

        val minIntervalMs = if (isStateChange) {
            STATE_CHANGE_INSPECT_DELAY_MS
        } else {
            currentSettings.debounceMs.coerceIn(MIN_THROTTLE_MS, MAX_THROTTLE_MS)
        }
        val now = SystemClock.elapsedRealtime()
        val last = lastInspectMs.get()
        val elapsedSinceLast = if (last == 0L) minIntervalMs else (now - last).coerceAtLeast(0L)
        val waitMs = (minIntervalMs - elapsedSinceLast).coerceAtLeast(
            if (isStateChange) STATE_CHANGE_INSPECT_DELAY_MS else 50L
        )

        if (isStateChange) {
            debounceJob?.cancel()
        }
        debounceJob = serviceScope.launch {
            delay(waitMs)
            lastInspectMs.set(SystemClock.elapsedRealtime())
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
        unregisterScreenOffReceiver()
        debounceJob?.cancel()
        analysisJob?.cancel()
        watchTickerJob?.cancel()
        blockedGuardJob?.cancel()
        settingsJob?.cancel()
        blockOverlayManager.hide()
        runCatching {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(DESTROY_FLUSH_TIMEOUT_MS) {
                    withContext(NonCancellable) {
                        clearActiveSession(flushPending = true)
                    }
                }
            }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun inspectCurrentWindow() {
        if (!isScreenInteractive()) {
            clearActiveSession(flushPending = true)
            return
        }

        // Never let window-change events triggered by our own overlay hide/flicker it.
        if (blockOverlayManager.isShowing) {
            return
        }

        val root = findYouTubeWindowRoot()
        if (root == null) {
            val windowCount = runCatching { windows?.size ?: -1 }.getOrDefault(-1)
            Log.d(TAG, "inspectCurrentWindow: no YouTube window root (windows=$windowCount)")
            clearBlockedState()
            clearActiveSession(flushPending = true)
            return
        }
        val windowState: WatchWindowState = try {
            nodeFinder.inspectWatchWindow(root)
        } catch (_: Exception) {
            WatchWindowState.NotWatching
        } finally {
            nodeFinder.safeRecycle(root)
        }

        val existingSession = sessionMutex.withLock { activeSession }
        val mediaState = mediaStateHolder.state.value
        val hasMediaTitle = mediaState != null && mediaState.title.isNotBlank()
        var videoSource = "NodeFinder"
        var hasHeaderAnchor = true
        var hasCommentsCue = false

        val videoInfo = when (windowState) {
            WatchWindowState.NotWatching -> {
                val playing = isYouTubePlaybackActive()
                Log.d(
                    TAG,
                    "inspectCurrentWindow: state=NotWatching (blocked=${lastBlockedMessage != null}, " +
                        "playing=$playing, mediaTitle=${hasMediaTitle})"
                )
                // Keep blocked guard running if user minimized a blocked video to miniplayer
                // while still inside YouTube; clear active session either way.
                if (lastBlockedMessage == null || !playing) {
                    clearBlockedState()
                }
                clearActiveSession(flushPending = true)
                return
            }
            WatchWindowState.AdPlaying -> {
                Log.d(TAG, "ad playing detected, skipping Gemini inspection")
                return
            }
            WatchWindowState.WatchingWithoutTitle -> {
                if (hasMediaTitle && mediaState != null) {
                    videoSource = "MediaSession"
                    VideoInfo(
                        title = mediaState.title,
                        channel = mediaState.channel,
                        isShorts = false
                    )
                } else {
                    Log.d(
                        TAG,
                        "inspectCurrentWindow: state=WatchingWithoutTitle " +
                            "(existingSession=${existingSession != null}, blocked=${lastBlockedMessage != null})"
                    )
                    val blockedMsg = lastBlockedMessage
                    if (existingSession == null && blockedMsg != null) {
                        enforceBlock(blockedMsg)
                    }
                    return
                }
            }
            is WatchWindowState.Watching -> {
                hasHeaderAnchor = windowState.hasHeaderAnchor
                hasCommentsCue = windowState.hasCommentsCue

                if (windowState.video.isShorts) {
                    windowState.video
                } else if (hasMediaTitle && mediaState != null) {
                    // Prefer exact title/channel from YouTube MediaSession (immune to Litho layout/subtitles/comments).
                    videoSource = "MediaSession"
                    VideoInfo(
                        title = mediaState.title,
                        channel = mediaState.channel.ifBlank { windowState.video.channel },
                        isShorts = false
                    )
                } else {
                    if (windowState.hasCommentsCue || !windowState.hasHeaderAnchor) {
                        if (existingSession != null) {
                            Log.d(
                                TAG,
                                "keeping active session (comments=${windowState.hasCommentsCue}, " +
                                    "anchor=${windowState.hasHeaderAnchor}, ignored='${windowState.video.title}')"
                            )
                            return
                        }
                        val blockedMsg = lastBlockedMessage
                        if (blockedMsg != null) {
                            enforceBlock(blockedMsg)
                            return
                        }
                        // Do not send scrolled cards/chapters without a real video header to Gemini
                        if (!windowState.hasHeaderAnchor) {
                            Log.d(
                                TAG,
                                "inspectCurrentWindow: skipped due to !hasHeaderAnchor " +
                                    "(title='${windowState.video.title}', ch='${windowState.video.channel}', comments=${windowState.hasCommentsCue})"
                            )
                            return
                        }
                    }
                    // Grace period for channel info on regular videos: avoids duplicate Gemini calls
                    // with empty channel while still checking videos whose channel truly has no @handle.
                    if (windowState.video.channel.isBlank()) {
                        val now = SystemClock.elapsedRealtime()
                        if (pendingEmptyChannelTitle != windowState.video.title) {
                            pendingEmptyChannelTitle = windowState.video.title
                            pendingEmptyChannelAtMs = now
                            return
                        }
                        if (now - pendingEmptyChannelAtMs < EMPTY_CHANNEL_GRACE_MS) {
                            return
                        }
                    } else {
                        pendingEmptyChannelTitle = null
                        pendingEmptyChannelAtMs = 0L
                    }
                    windowState.video
                }
            }
        }
        Log.d(
            TAG,
            "extracted [$videoSource] title='${videoInfo.title}' ch='${videoInfo.channel}' " +
                "shorts=${videoInfo.isShorts} anchor=$hasHeaderAnchor comments=$hasCommentsCue " +
                "playback=${mediaState?.playbackState ?: -1}"
        )

        val currentKey = videoInfo.cacheKey

        // If user already dismissed the blocking overlay for this exact video, do not
        // re-analyze, re-log, or re-increment blockedCount while staying on this video.
        if (currentKey == lastBlockedVideoKey && dismissedOverlayVideoKey == currentKey) {
            return
        }

        // If user switched to a different real video, release the previous video's blocked guard
        if (lastBlockedVideoKey != null && lastBlockedVideoKey != currentKey) {
            clearBlockedState()
        }
        if (dismissedOverlayVideoKey != null && dismissedOverlayVideoKey != currentKey) {
            dismissedOverlayVideoKey = null
        }

        // If the same video is already being analyzed, let the in-flight analysis finish
        if (currentKey == inFlightVideoKey && analysisJob?.isActive == true) {
            return
        }

        if (existingSession != null && existingSession.videoKey == currentKey) {
            val settings = currentSettings
            val stats = checkDailyLimitUseCase.getTodayStats(settings.dailyLimitMinutes)
            val decision = checkDailyLimitUseCase.evaluate(existingSession.classification, stats, settings)
            if (decision is LimitDecision.Block) {
                setBlockedState(currentKey, decision.message)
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
        val decision = checkDailyLimitUseCase.evaluate(classification, stats, latestSettings)
        Log.d(
            TAG,
            "video='${videoInfo.title}' ch='${videoInfo.channel}' shorts=${videoInfo.isShorts} " +
                "cat=${classification.category} src=${classification.source} allow=${classification.allow} " +
                "limit=${latestSettings.dailyLimitMinutes}m decision=${decision::class.simpleName}"
        )
        when (decision) {
            is LimitDecision.Block -> {
                setBlockedState(videoInfo.cacheKey, decision.message)
                enforceBlock(decision.message)
                clearActiveSession(flushPending = true)
            }
            is LimitDecision.Allow -> {
                clearBlockedState()
                switchActiveSession(videoInfo.cacheKey, classification)
            }
        }
    }

    private suspend fun switchActiveSession(
        videoKey: String,
        classification: ContentClassification
    ) {
        val now = SystemClock.elapsedRealtime()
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

                    val now = SystemClock.elapsedRealtime()
                    val isPlaying = isYouTubePlaybackActive()
                    var flushCategory: ContentCategory? = null
                    var flushSeconds = 0L
                    var currentClassification: ContentClassification? = null
                    var activeVideoKey: String? = null
                    var pendingAfterTick = 0L

                    sessionMutex.withLock {
                        val session = activeSession ?: return@withLock
                        val elapsed = if (isPlaying) {
                            checkDailyLimitUseCase.clampWatchDelta(
                                ((now - session.lastTickMs) / 1000L).coerceAtLeast(0L)
                            )
                        } else {
                            0L
                        }
                        val accumulated = session.pendingFlushSeconds + elapsed
                        currentClassification = session.classification
                        activeVideoKey = session.videoKey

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
                        activeVideoKey?.let { setBlockedState(it, decision.message) }
                        enforceBlock(decision.message)
                        clearActiveSession(flushPending = true)
                        break
                    }
                }
            }
        }
    }

    private suspend fun clearActiveSession(flushPending: Boolean) {
        val now = SystemClock.elapsedRealtime()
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

    private fun setBlockedState(videoKey: String, message: String) {
        lastBlockedVideoKey = videoKey
        lastBlockedMessage = message
        ensureBlockedGuardRunning()
    }

    private fun clearBlockedState() {
        lastBlockedVideoKey = null
        lastBlockedMessage = null
        dismissedOverlayVideoKey = null
        blockedGuardJob?.cancel()
        blockedGuardJob = null
        if (blockOverlayManager.isShowing) {
            mainHandler.post { blockOverlayManager.hide() }
        }
    }

    private fun ensureBlockedGuardRunning() {
        if (blockedGuardJob?.isActive == true) return
        blockedGuardJob = serviceScope.launch {
            while (isActive && lastBlockedMessage != null) {
                delay(BLOCKED_GUARD_INTERVAL_MS)
                if (!isScreenInteractive()) {
                    clearBlockedState()
                    break
                }
                // While the full-screen overlay is visible, do not inspect/hide based on
                // YouTube losing window focus and never redraw the overlay on guard ticks.
                if (blockOverlayManager.isShowing) {
                    if (isYouTubePlaybackActive()) {
                        mainHandler.post { dispatchMediaPause() }
                    }
                    continue
                }
                if (!isYouTubeForeground()) {
                    clearBlockedState()
                    break
                }
                if (isYouTubePlaybackActive()) {
                    Log.d(TAG, "blockedGuard detected active playback -> pausing")
                    mainHandler.post { dispatchMediaPause() }
                }
            }
        }
    }

    private suspend fun enforceBlock(message: String) {
        val now = SystemClock.elapsedRealtime()
        while (true) {
            val prev = lastBlockActionMs.get()
            if (prev != 0L && now - prev < BLOCK_COOLDOWN_MS) return
            if (lastBlockActionMs.compareAndSet(prev, now)) break
        }

        val prevStats = lastStatsMs.get()
        if ((prevStats == 0L || now - prevStats >= STATS_COOLDOWN_MS) &&
            lastStatsMs.compareAndSet(prevStats, now)
        ) {
            try {
                checkDailyLimitUseCase.recordBlockedEvent()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best effort stats update
            }
        }

        val prevToast = lastToastMs.get()
        if ((prevToast == 0L || now - prevToast >= TOAST_COOLDOWN_MS) &&
            lastToastMs.compareAndSet(prevToast, now)
        ) {
            mainHandler.post {
                Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
            }
        }

        val prevBack = lastBackActionMs.get()
        val shouldGoBack = (prevBack == 0L || now - prevBack >= BACK_ACTION_COOLDOWN_MS) &&
            lastBackActionMs.compareAndSet(prevBack, now)

        // Pause strictly via one-way KEYCODE_MEDIA_PAUSE so it can never toggle back to Play.
        // Show the full-screen WindowManager overlay when permitted (and not already dismissed
        // for the current video); fall back to GLOBAL_ACTION_BACK only when overlay permission
        // is unavailable.
        val currentBlockedKey = lastBlockedVideoKey
        val settingsSnapshot = currentSettings
        val overlayDismissedForThisVideo =
            currentBlockedKey != null && dismissedOverlayVideoKey == currentBlockedKey
        mainHandler.post {
            dispatchMediaPause()
            val overlayShown = when {
                overlayDismissedForThisVideo -> false
                else -> blockOverlayManager.show(
                    message = message,
                    themeMode = settingsSnapshot.themeMode,
                    languageTag = settingsSnapshot.languageTag
                )
            }
            val backExecuted = !overlayShown &&
                !overlayDismissedForThisVideo &&
                shouldGoBack &&
                isYouTubeForeground()
            if (backExecuted) {
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            Log.d(
                TAG,
                "enforceBlock dispatched KEYCODE_MEDIA_PAUSE " +
                    "(overlay=$overlayShown, dismissed=$overlayDismissedForThisVideo, back=$backExecuted)"
            )
        }
    }

    private fun dispatchMediaPause() {
        val manager = audioManager ?: return
        val eventTime = SystemClock.uptimeMillis()
        manager.dispatchMediaKeyEvent(
            KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0)
        )
        manager.dispatchMediaKeyEvent(
            KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0)
        )
    }

    private fun isYouTubePlaybackActive(): Boolean {
        if (mediaStateHolder.isListenerConnected.value) {
            return mediaStateHolder.state.value?.isPlaying == true
        }
        return audioManager?.isMusicActive == true
    }

    private fun isYouTubeForeground(): Boolean {
        val root = findYouTubeWindowRoot() ?: return false
        nodeFinder.safeRecycle(root)
        return true
    }

    /**
     * Scans all interactive windows via [AccessibilityService.getWindows] so YouTube
     * is detected in foreground, split-screen, and Picture-in-Picture (PiP) modes.
     * Prefers an active/focused YouTube window when multiple exist.
     * Caller owns the returned [AccessibilityNodeInfo] and must recycle it via [NodeFinder.safeRecycle].
     */
    private fun findYouTubeWindowRoot(): AccessibilityNodeInfo? {
        val interactiveWindows = runCatching { windows }.getOrNull().orEmpty()
        var fallbackRoot: AccessibilityNodeInfo? = null
        for (window in interactiveWindows) {
            val root = runCatching { window.root }.getOrNull()
            if (root != null && root.packageName?.toString() == YOUTUBE_PACKAGE) {
                val isPrimary = window.isActive || window.isFocused
                if (isPrimary) {
                    if (fallbackRoot != null) {
                        nodeFinder.safeRecycle(fallbackRoot)
                    }
                    safeRecycleWindow(window)
                    return root
                }
                if (fallbackRoot == null) {
                    fallbackRoot = root
                } else {
                    nodeFinder.safeRecycle(root)
                }
            } else if (root != null) {
                nodeFinder.safeRecycle(root)
            }
            safeRecycleWindow(window)
        }
        return fallbackRoot
    }

    @Suppress("DEPRECATION")
    private fun safeRecycleWindow(window: AccessibilityWindowInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { window.recycle() }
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
        private const val TAG = "FocusTubeGuard"
        const val YOUTUBE_PACKAGE = "com.google.android.youtube"
        private const val WATCH_TICK_INTERVAL_MS = 10_000L
        private const val WATCH_FLUSH_THRESHOLD_SECONDS = 30L
        private const val BLOCK_COOLDOWN_MS = 400L
        private const val BACK_ACTION_COOLDOWN_MS = 2_500L
        private const val STATS_COOLDOWN_MS = 3_500L
        private const val TOAST_COOLDOWN_MS = 3_500L
        private const val BLOCKED_GUARD_INTERVAL_MS = 600L
        private const val EMPTY_CHANNEL_GRACE_MS = 1_500L
        private const val STATE_CHANGE_INSPECT_DELAY_MS = 250L
        private const val DESTROY_FLUSH_TIMEOUT_MS = 2_000L
        private const val MIN_THROTTLE_MS = 1_000L
        private const val MAX_THROTTLE_MS = 2_500L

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
