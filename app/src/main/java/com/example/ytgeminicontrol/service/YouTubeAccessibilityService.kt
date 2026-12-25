package com.example.ytgeminicontrol.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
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
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import com.example.ytgeminicontrol.R
import com.example.ytgeminicontrol.data.local.DataStorePreferences
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.ContentClassification
import com.example.ytgeminicontrol.domain.model.VideoInfo
import com.example.ytgeminicontrol.domain.usecase.AnalyzeVideoUseCase
import com.example.ytgeminicontrol.domain.usecase.BlockReasonType
import com.example.ytgeminicontrol.domain.usecase.CheckDailyLimitUseCase
import com.example.ytgeminicontrol.domain.usecase.LimitDecision
import java.util.Locale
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

private sealed interface ForegroundWindow {
    data class NonYouTube(val packageName: String, val root: AccessibilityNodeInfo) : ForegroundWindow
    data class YouTube(val root: AccessibilityNodeInfo) : ForegroundWindow
}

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

    @Inject
    lateinit var softReminderNotifier: SoftReminderNotifier

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionMutex = Mutex()
    private val shortFormMutex = Mutex()
    private val lastBlockActionMs = AtomicLong(0L)
    private val lastBackActionMs = AtomicLong(0L)
    private val lastToastMs = AtomicLong(0L)
    private val lastStatsMs = AtomicLong(0L)
    private val lastShortFormActionMs = AtomicLong(0L)
    private val lastStrictModePromptMs = AtomicLong(0L)
    private val lastSettingsRootScanMs = AtomicLong(0L)

    @Volatile
    private var cachedOwnAppLabel: String = ShortFormBlocker.DEFAULT_OWN_APP_LABEL

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    @Volatile
    private var currentSessionDate: String = CheckDailyLimitUseCase.todayDateKey()

    @Volatile
    private var strictModeUnlockedUntilMs: Long = 0L

    @Volatile
    private var tikTokDmSessionValidUntilMs: Long = 0L

    @Volatile
    private var inFlightVideoKey: String? = null

    @Volatile
    private var lastBlockedMessage: String? = null

    @Volatile
    private var lastBlockedVideoKey: String? = null

    @Volatile
    private var dismissedOverlayVideoKey: String? = null

    @Volatile
    private var lastShortFormBlockedPlatform: ShortFormPlatform = ShortFormPlatform.NONE

    @Volatile
    private var dismissedShortFormPlatform: ShortFormPlatform = ShortFormPlatform.NONE

    @Volatile
    private var lastLoggedTikTokAllowedMode: TikTokScreenMode? = null

    @Volatile
    private var cachedLocalizedTag: String? = null

    @Volatile
    private var cachedLocalizedContext: Context? = null

    private var pendingEmptyChannelTitle: String? = null
    private var pendingEmptyChannelAtMs: Long = 0L

    private var activeSession: ActiveSession? = null
    private var activeShortFormPlatform: ShortFormPlatform = ShortFormPlatform.NONE
    private var activeShortFormLastTickMs: Long = 0L
    private var activeShortFormPendingSeconds: Long = 0L
    private var settingsJob: Job? = null
    private var debounceJob: Job? = null
    private var analysisJob: Job? = null
    private var watchTickerJob: Job? = null
    private var shortFormTickerJob: Job? = null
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
                if (lastBlockedVideoKey != null) {
                    dismissedOverlayVideoKey = lastBlockedVideoKey
                }
                if (lastShortFormBlockedPlatform != ShortFormPlatform.NONE) {
                    dismissedShortFormPlatform = lastShortFormBlockedPlatform
                }
                blockOverlayManager.hide()
                Log.d(
                    TAG,
                    "overlay dismissed by user (video=$dismissedOverlayVideoKey, shortForm=$dismissedShortFormPlatform)"
                )
            }
        )
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                serviceScope.launch {
                    clearActiveSession(flushPending = true)
                    clearShortFormSession(flushPending = true)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        cachedOwnAppLabel = runCatching { getString(R.string.app_name) }
            .getOrDefault(ShortFormBlocker.DEFAULT_OWN_APP_LABEL)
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
        // and any events while the Strict Mode PIN overlay is actively visible.
        if (pkg == packageName || blockOverlayManager.isPinOverlayShowing) return
        if (!ShortFormBlocker.isMonitoredPackage(pkg)) return

        // 0 ms synchronous fast-path for Settings / PermissionController / PackageInstaller:
        // bypasses debounceJob, debounceMs, coroutine launch, and getWindows() entirely.
        if (ShortFormBlocker.isProtectedSettingsPackage(pkg)) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED
            ) {
                handleProtectedSettingsFastPath(pkg!!, event)
            }
            return
        }

        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        // While a normal block overlay is visible, ignore content-change spam to prevent flicker,
        // but allow TYPE_WINDOW_STATE_CHANGED so switching apps (e.g. YouTube -> TikTok) re-evaluates cleanly.
        val isStateChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (blockOverlayManager.isShowing && !isStateChange) {
            return
        }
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
            clearShortFormSession(flushPending = true)
        }
    }

    override fun onDestroy() {
        unregisterScreenOffReceiver()
        debounceJob?.cancel()
        analysisJob?.cancel()
        watchTickerJob?.cancel()
        shortFormTickerJob?.cancel()
        blockedGuardJob?.cancel()
        settingsJob?.cancel()
        blockOverlayManager.hide()
        runCatching {
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(DESTROY_FLUSH_TIMEOUT_MS) {
                    withContext(NonCancellable) {
                        clearActiveSession(flushPending = true)
                        clearShortFormSession(flushPending = true)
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
            clearShortFormSession(flushPending = true)
            return
        }

        // Never let window-change events interfere with an active Strict Mode PIN overlay.
        if (blockOverlayManager.isPinOverlayShowing) {
            return
        }

        val today = handleMidnightRolloverIfNeeded()

        // Single getWindows() IPC pass for active monitored non-YouTube apps and YouTube itself
        // (supports foreground, split-screen, and PiP without scanning the window list twice).
        val foregroundWindow = findForegroundWindow()
        var preloadedYouTubeRoot: AccessibilityNodeInfo? = null
        when (foregroundWindow) {
            is ForegroundWindow.NonYouTube -> {
                val otherPkg = foregroundWindow.packageName
                val otherRoot = foregroundWindow.root
                try {
                    clearActiveSession(flushPending = true)

                    when {
                        ShortFormBlocker.isProtectedSettingsPackage(otherPkg) -> {
                            clearShortFormSession(flushPending = true)
                            clearShortFormBlockedState()
                            val settings = currentSettings
                            if (ShortFormBlocker.shouldEnforceStrictMode(
                                    settings,
                                    System.currentTimeMillis(),
                                    strictModeUnlockedUntilMs
                                )
                            ) {
                                val snapshots = try {
                                    ShortFormBlocker.collectSnapshots(otherRoot, includeSelectionState = false)
                                } catch (_: Exception) {
                                    emptyList()
                                }
                                handleSettingsStrictMode(otherPkg, snapshots)
                            }
                            return
                        }
                        ShortFormBlocker.isTikTokPackage(otherPkg) -> {
                            val snapshots = try {
                                ShortFormBlocker.collectSnapshots(otherRoot, includeSelectionState = true)
                            } catch (_: Exception) {
                                emptyList()
                            }
                            val ttMode = ShortFormBlocker.classifyTikTokScreen(snapshots)
                            val allowDmVideos = currentSettings.allowTikTokDmVideos
                            val nowElapsed = SystemClock.elapsedRealtime()
                            when (ttMode) {
                                TikTokScreenMode.INBOX_OR_CHAT -> {
                                    tikTokDmSessionValidUntilMs = if (allowDmVideos) {
                                        nowElapsed + TIKTOK_DM_SESSION_WINDOW_MS
                                    } else {
                                        0L
                                    }
                                }
                                TikTokScreenMode.PROFILE -> Unit
                                TikTokScreenMode.FEED -> {
                                    tikTokDmSessionValidUntilMs = 0L
                                }
                                TikTokScreenMode.SINGLE_VIDEO_OR_OTHER -> {
                                    if (allowDmVideos && nowElapsed < tikTokDmSessionValidUntilMs) {
                                        tikTokDmSessionValidUntilMs = nowElapsed + TIKTOK_DM_SESSION_WINDOW_MS
                                    }
                                }
                            }

                            if (ShortFormBlocker.shouldAllowTikTokScreen(
                                    mode = ttMode,
                                    nowElapsedMs = nowElapsed,
                                    dmSessionValidUntilMs = tikTokDmSessionValidUntilMs,
                                    allowDmVideos = allowDmVideos
                                )
                            ) {
                                clearShortFormSession(flushPending = true)
                                clearShortFormBlockedState()
                                if (lastLoggedTikTokAllowedMode != ttMode) {
                                    lastLoggedTikTokAllowedMode = ttMode
                                    Log.d(TAG, "TikTok allowed in mode=$ttMode (DM/Inbox)")
                                }
                                return
                            }

                            lastLoggedTikTokAllowedMode = null
                            handleShortFormWindow(ShortFormPlatform.TIKTOK, today, otherRoot)
                            return
                        }
                        otherPkg == ShortFormBlocker.INSTAGRAM_PACKAGE -> {
                            lastLoggedTikTokAllowedMode = null
                            val snapshots = try {
                                ShortFormBlocker.collectSnapshots(otherRoot, includeSelectionState = false)
                            } catch (_: Exception) {
                                emptyList()
                            }
                            if (ShortFormBlocker.isInstagramReels(snapshots)) {
                                handleShortFormWindow(ShortFormPlatform.INSTAGRAM_REELS, today, otherRoot)
                            } else {
                                clearShortFormSession(flushPending = true)
                                clearShortFormBlockedState()
                            }
                            return
                        }
                    }
                } finally {
                    nodeFinder.safeRecycle(otherRoot)
                }
            }
            is ForegroundWindow.YouTube -> {
                lastLoggedTikTokAllowedMode = null
                preloadedYouTubeRoot = foregroundWindow.root
            }
            null -> {
                lastLoggedTikTokAllowedMode = null
            }
        }

        // If a normal blocking overlay is already visible and no other monitored app (Settings/TikTok/Instagram)
        // has taken foreground, leave the overlay untouched so it never flickers or auto-hides over Home.
        if (blockOverlayManager.isShowing) {
            if (preloadedYouTubeRoot != null) {
                nodeFinder.safeRecycle(preloadedYouTubeRoot)
            }
            return
        }

        val root = preloadedYouTubeRoot
        if (root == null) {
            Log.d(TAG, "inspectCurrentWindow: no YouTube window root")
            clearBlockedState()
            clearActiveSession(flushPending = true)
            clearShortFormSession(flushPending = true)
            clearShortFormBlockedState()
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
                clearShortFormSession(flushPending = true)
                clearShortFormBlockedState()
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

        if (videoInfo.isShorts) {
            clearActiveSession(flushPending = true)
            clearBlockedState()
            handleShortFormWindow(ShortFormPlatform.YOUTUBE_SHORTS, today)
            return
        } else {
            clearShortFormSession(flushPending = true)
            clearShortFormBlockedState()
        }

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
                val blockMessage = if (
                    decision.type == BlockReasonType.DAILY_LIMIT_EXCEEDED &&
                    settings.dailyLimitMinutes > 0
                ) {
                    localizedString(R.string.overlay_limit_exceeded_msg, settings.dailyLimitMinutes)
                } else {
                    decision.message
                }
                setBlockedState(currentKey, blockMessage)
                enforceBlock(blockMessage)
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

        // Always analyze non-Shorts videos (Local Rules -> Cache -> Local ML -> AI) and log to DB
        // so that EDUCATION stays unlimited and never counts toward the entertainment daily limit.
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
                if (videoInfo.isShorts) {
                    enforceShortFormBlock(
                        platform = ShortFormPlatform.YOUTUBE_SHORTS,
                        limitMinutes = latestSettings.shortFormDailyLimitMinutes,
                        activeRoot = null
                    )
                } else {
                    val blockMessage = if (
                        decision.type == BlockReasonType.DAILY_LIMIT_EXCEEDED &&
                        latestSettings.dailyLimitMinutes > 0
                    ) {
                        localizedString(R.string.overlay_limit_exceeded_msg, latestSettings.dailyLimitMinutes)
                    } else {
                        decision.message
                    }
                    setBlockedState(videoInfo.cacheKey, blockMessage)
                    enforceBlock(blockMessage)
                }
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

                    val today = handleMidnightRolloverIfNeeded()
                    val settings = currentSettings
                    val stats = checkDailyLimitUseCase.getTodayStats(
                        dailyLimitMinutes = settings.dailyLimitMinutes,
                        date = today,
                        shortFormDailyLimitMinutes = settings.shortFormDailyLimitMinutes
                    )
                    val effectiveStats = stats.copy(
                        entertainmentSeconds = stats.entertainmentSeconds + pendingAfterTick
                    )

                    maybeSendSoftReminder(
                        isShortForm = false,
                        remainingSeconds = effectiveStats.remainingEntertainmentSeconds,
                        limitMinutes = settings.dailyLimitMinutes,
                        date = today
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
                        val blockMessage = if (settings.dailyLimitMinutes > 0) {
                            localizedString(R.string.overlay_limit_exceeded_msg, settings.dailyLimitMinutes)
                        } else {
                            decision.message
                        }
                        activeVideoKey?.let { setBlockedState(it, blockMessage) }
                        enforceBlock(blockMessage)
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

    private suspend fun flushWatchSecondsSafe(
        category: ContentCategory,
        totalSeconds: Long,
        date: String = currentSessionDate
    ) {
        var remaining = totalSeconds
        while (remaining > 0L) {
            val chunk = remaining.coerceAtMost(CheckDailyLimitUseCase.MAX_SINGLE_TICK_SECONDS)
            try {
                checkDailyLimitUseCase.recordWatchDuration(
                    category = category,
                    rawDeltaSeconds = chunk,
                    date = date
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                break
            }
            remaining -= chunk
        }
    }

    private suspend fun flushShortFormSecondsSafe(
        totalSeconds: Long,
        date: String = currentSessionDate
    ) {
        var remaining = totalSeconds
        while (remaining > 0L) {
            val chunk = remaining.coerceAtMost(CheckDailyLimitUseCase.MAX_SINGLE_TICK_SECONDS)
            try {
                checkDailyLimitUseCase.recordShortFormDuration(
                    rawDeltaSeconds = chunk,
                    date = date
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                break
            }
            remaining -= chunk
        }
    }

    private suspend fun handleMidnightRolloverIfNeeded(): String {
        val today = CheckDailyLimitUseCase.todayDateKey()
        val previousDate = currentSessionDate
        if (today == previousDate) return today

        val now = SystemClock.elapsedRealtime()
        var ytFlushSeconds = 0L
        var ytFlushCategory: ContentCategory? = null
        sessionMutex.withLock {
            val session = activeSession
            if (session != null) {
                val delta = checkDailyLimitUseCase.clampWatchDelta(
                    ((now - session.lastTickMs) / 1000L).coerceAtLeast(0L)
                )
                ytFlushSeconds = session.pendingFlushSeconds + delta
                ytFlushCategory = session.classification.category
                activeSession = session.copy(lastTickMs = now, pendingFlushSeconds = 0L)
            }
        }
        if (ytFlushSeconds > 0L && ytFlushCategory != null) {
            flushWatchSecondsSafe(ytFlushCategory!!, ytFlushSeconds, date = previousDate)
        }

        var sfFlushSeconds = 0L
        shortFormMutex.withLock {
            if (activeShortFormPlatform != ShortFormPlatform.NONE) {
                val delta = checkDailyLimitUseCase.clampWatchDelta(
                    ((now - activeShortFormLastTickMs) / 1000L).coerceAtLeast(0L)
                )
                sfFlushSeconds = activeShortFormPendingSeconds + delta
                activeShortFormLastTickMs = now
                activeShortFormPendingSeconds = 0L
            }
        }
        if (sfFlushSeconds > 0L) {
            flushShortFormSecondsSafe(sfFlushSeconds, date = previousDate)
        }

        currentSessionDate = today
        dismissedOverlayVideoKey = null
        dismissedShortFormPlatform = ShortFormPlatform.NONE
        Log.d(TAG, "midnight rollover: $previousDate -> $today")
        return today
    }

    private suspend fun maybeSendSoftReminder(
        isShortForm: Boolean,
        remainingSeconds: Long,
        limitMinutes: Int,
        date: String
    ) {
        if (limitMinutes <= 5 || remainingSeconds !in 1..SOFT_REMINDER_THRESHOLD_SECONDS) {
            return
        }
        val shouldSend = runCatching {
            preferences.shouldSendReminder(isShortForm = isShortForm, date = date)
        }.getOrDefault(false)
        if (!shouldSend) return

        val minutesLeft = ((remainingSeconds + 59L) / 60L).toInt().coerceIn(1, 5)
        if (isShortForm) {
            softReminderNotifier.notifyShortFormReminder(
                minutesLeft = minutesLeft,
                languageTag = currentSettings.languageTag
            )
        } else {
            softReminderNotifier.notifyMainLimitReminder(
                minutesLeft = minutesLeft,
                languageTag = currentSettings.languageTag
            )
        }
        runCatching {
            preferences.markReminderSent(isShortForm = isShortForm, date = date)
        }
    }

    private fun handleProtectedSettingsFastPath(targetPackage: String, event: AccessibilityEvent) {
        val settings = currentSettings
        val nowMs = System.currentTimeMillis()
        if (!ShortFormBlocker.shouldEnforceStrictMode(settings, nowMs, strictModeUnlockedUntilMs)) {
            return
        }
        val blockSpecialAccess = ShortFormBlocker.shouldBlockSpecialAccessSections(
            settings = settings,
            nowMs = nowMs,
            bypassUntilMs = strictModeUnlockedUntilMs
        )
        val ownLabel = cachedOwnAppLabel

        val rawTexts = event.text
        val eventTexts = if (rawTexts.isNullOrEmpty()) {
            emptyList()
        } else {
            ArrayList<String>(rawTexts.size).apply {
                for (item in rawTexts) {
                    if (item != null) add(item.toString())
                }
            }
        }
        val eventDesc = event.contentDescription?.toString()
        var matched = ShortFormBlocker.matchesProtectedEventText(
            packageName = targetPackage,
            eventTexts = eventTexts,
            eventContentDescription = eventDesc,
            ownAppLabel = ownLabel,
            ownPackageName = packageName,
            blockSpecialAccessSections = blockSpecialAccess
        )

        if (!matched) {
            // Rate-limit ONLY the expensive rootInActiveWindow BFS IPC scan on noisy
            // TYPE_WINDOW_CONTENT_CHANGED bursts; state changes, clicks, and focus stay 0 ms.
            val isContentChange = event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            val shouldScanRoot = if (isContentChange) {
                val nowElapsed = SystemClock.elapsedRealtime()
                val prevScan = lastSettingsRootScanMs.get()
                (prevScan == 0L || nowElapsed - prevScan >= SETTINGS_ROOT_SCAN_INTERVAL_MS) &&
                    lastSettingsRootScanMs.compareAndSet(prevScan, nowElapsed)
            } else {
                true
            }
            if (shouldScanRoot) {
                val root = runCatching { rootInActiveWindow }.getOrNull()
                if (root != null) {
                    try {
                        val rootPkg = root.packageName?.toString()
                        if (ShortFormBlocker.isProtectedSettingsPackage(rootPkg)) {
                            val snapshots = ShortFormBlocker.collectSnapshots(root, includeSelectionState = false)
                            matched = ShortFormBlocker.isOwnAppSettingsScreen(
                                packageName = rootPkg,
                                snapshots = snapshots,
                                ownAppLabel = ownLabel,
                                ownPackageName = packageName,
                                blockSpecialAccessSections = blockSpecialAccess
                            )
                        }
                    } catch (_: Exception) {
                        // Best effort window inspection
                    } finally {
                        nodeFinder.safeRecycle(root)
                    }
                }
            }
        }

        if (!matched) return

        // Kick out synchronously with ZERO cooldown so rapid re-entry can never bypass protection.
        performGlobalAction(GLOBAL_ACTION_BACK)
        performGlobalAction(GLOBAL_ACTION_HOME)

        // Gate ONLY the password overlay prompt by STRICT_MODE_PROMPT_COOLDOWN_MS to prevent flicker.
        val nowElapsed = SystemClock.elapsedRealtime()
        val prevPrompt = lastStrictModePromptMs.get()
        if ((prevPrompt == 0L || nowElapsed - prevPrompt >= STRICT_MODE_PROMPT_COOLDOWN_MS) &&
            lastStrictModePromptMs.compareAndSet(prevPrompt, nowElapsed)
        ) {
            Log.d(
                TAG,
                "strictMode fast-path (pkg=$targetPackage, specialAccess=$blockSpecialAccess) -> sync BACK + HOME + showPinLockOverlay"
            )
            mainHandler.postDelayed({
                blockOverlayManager.showPinLockOverlay(
                    themeMode = settings.themeMode,
                    languageTag = settings.languageTag,
                    onVerifyPin = { pin ->
                        runBlocking(Dispatchers.IO) { preferences.verifyPin(pin) }
                    },
                    onUnlocked = {
                        strictModeUnlockedUntilMs = System.currentTimeMillis() + STRICT_MODE_UNLOCK_WINDOW_MS
                        Log.d(TAG, "strictMode unlocked for 2 minutes")
                    },
                    onCancel = {
                        Log.d(TAG, "strictMode cancelled")
                    }
                )
            }, 150L)
        }
    }

    private fun handleSettingsStrictMode(targetPackage: String, snapshots: List<NodeSnapshot>) {
        val settings = currentSettings
        val nowMs = System.currentTimeMillis()
        if (!ShortFormBlocker.shouldEnforceStrictMode(settings, nowMs, strictModeUnlockedUntilMs)) {
            return
        }
        val blockSpecialAccess = ShortFormBlocker.shouldBlockSpecialAccessSections(
            settings = settings,
            nowMs = nowMs,
            bypassUntilMs = strictModeUnlockedUntilMs
        )
        val ownLabel = cachedOwnAppLabel
        if (!ShortFormBlocker.isOwnAppSettingsScreen(
                packageName = targetPackage,
                snapshots = snapshots,
                ownAppLabel = ownLabel,
                ownPackageName = packageName,
                blockSpecialAccessSections = blockSpecialAccess
            )
        ) {
            return
        }

        // Kick out immediately with ZERO cooldown; gate only the overlay prompt to avoid flicker.
        val nowElapsed = SystemClock.elapsedRealtime()
        val prevPrompt = lastStrictModePromptMs.get()
        val shouldShowOverlay = (prevPrompt == 0L || nowElapsed - prevPrompt >= STRICT_MODE_PROMPT_COOLDOWN_MS) &&
            lastStrictModePromptMs.compareAndSet(prevPrompt, nowElapsed)

        // Kick out of Settings/PermissionController/PackageInstaller immediately via BACK then HOME
        // so Android 12-17 HIDE_NON_SYSTEM_OVERLAY_WINDOWS cannot hide the password prompt over
        // App Info / Accessibility, then show password overlay over Home.
        mainHandler.post {
            performGlobalAction(GLOBAL_ACTION_BACK)
            performGlobalAction(GLOBAL_ACTION_HOME)
            if (shouldShowOverlay) {
                Log.d(
                    TAG,
                    "strictMode detected (pkg=$targetPackage, specialAccess=$blockSpecialAccess) -> BACK + HOME + showPinLockOverlay"
                )
                mainHandler.postDelayed({
                    blockOverlayManager.showPinLockOverlay(
                        themeMode = settings.themeMode,
                        languageTag = settings.languageTag,
                        onVerifyPin = { pin ->
                            runBlocking(Dispatchers.IO) { preferences.verifyPin(pin) }
                        },
                        onUnlocked = {
                            strictModeUnlockedUntilMs = System.currentTimeMillis() + STRICT_MODE_UNLOCK_WINDOW_MS
                            Log.d(TAG, "strictMode unlocked for 2 minutes")
                        },
                        onCancel = {
                            Log.d(TAG, "strictMode cancelled")
                        }
                    )
                }, 150L)
            }
        }
    }

    private suspend fun handleShortFormWindow(
        platform: ShortFormPlatform,
        today: String,
        activeRoot: AccessibilityNodeInfo? = null
    ) {
        if (platform == ShortFormPlatform.NONE) return

        val settings = currentSettings
        val stats = checkDailyLimitUseCase.getTodayStats(
            dailyLimitMinutes = settings.dailyLimitMinutes,
            date = today,
            shortFormDailyLimitMinutes = settings.shortFormDailyLimitMinutes
        )

        // Preserve AI-mode explicit Shorts block when dailyLimitMinutes == 0 and blockShorts == true
        val aiModeShortsBlock = platform == ShortFormPlatform.YOUTUBE_SHORTS &&
            settings.dailyLimitMinutes == 0 &&
            settings.blockShorts

        if (settings.shortFormDailyLimitMinutes == 0 ||
            stats.isShortFormLimitExceeded ||
            aiModeShortsBlock
        ) {
            clearShortFormSession(flushPending = true)
            lastShortFormBlockedPlatform = platform
            enforceShortFormBlock(platform, settings.shortFormDailyLimitMinutes, activeRoot)
            return
        }

        maybeSendSoftReminder(
            isShortForm = true,
            remainingSeconds = stats.remainingShortFormSeconds,
            limitMinutes = settings.shortFormDailyLimitMinutes,
            date = today
        )

        clearShortFormBlockedState()
        switchShortFormSession(platform)
    }

    private suspend fun switchShortFormSession(platform: ShortFormPlatform) {
        val now = SystemClock.elapsedRealtime()
        var secondsToFlush = 0L

        shortFormMutex.withLock {
            if (activeShortFormPlatform != ShortFormPlatform.NONE &&
                activeShortFormPlatform != platform
            ) {
                val delta = checkDailyLimitUseCase.clampWatchDelta(
                    ((now - activeShortFormLastTickMs) / 1000L).coerceAtLeast(0L)
                )
                secondsToFlush = activeShortFormPendingSeconds + delta
                activeShortFormPendingSeconds = 0L
                activeShortFormLastTickMs = now
            } else if (activeShortFormPlatform == ShortFormPlatform.NONE) {
                activeShortFormPendingSeconds = 0L
                activeShortFormLastTickMs = now
            }
            activeShortFormPlatform = platform
        }

        if (secondsToFlush > 0L) {
            flushShortFormSecondsSafe(secondsToFlush)
        }

        ensureShortFormTickerRunning()
    }

    private suspend fun ensureShortFormTickerRunning() {
        shortFormMutex.withLock {
            if (shortFormTickerJob?.isActive == true) return
            shortFormTickerJob = serviceScope.launch {
                while (isActive) {
                    delay(WATCH_TICK_INTERVAL_MS)

                    if (!isScreenInteractive()) {
                        clearShortFormSession(flushPending = true)
                        break
                    }

                    val currentPlatform = shortFormMutex.withLock { activeShortFormPlatform }
                    if (currentPlatform == ShortFormPlatform.NONE) break
                    if (!isShortFormPlatformStillForeground(currentPlatform)) {
                        clearShortFormSession(flushPending = true)
                        break
                    }

                    val today = handleMidnightRolloverIfNeeded()
                    val now = SystemClock.elapsedRealtime()
                    var flushSeconds = 0L
                    var pendingAfterTick = 0L

                    shortFormMutex.withLock {
                        if (activeShortFormPlatform != currentPlatform) return@withLock
                        val elapsed = checkDailyLimitUseCase.clampWatchDelta(
                            ((now - activeShortFormLastTickMs) / 1000L).coerceAtLeast(0L)
                        )
                        val accumulated = activeShortFormPendingSeconds + elapsed
                        if (accumulated >= WATCH_FLUSH_THRESHOLD_SECONDS) {
                            flushSeconds = accumulated
                            activeShortFormLastTickMs = now
                            activeShortFormPendingSeconds = 0L
                            pendingAfterTick = 0L
                        } else {
                            activeShortFormLastTickMs = now
                            activeShortFormPendingSeconds = accumulated
                            pendingAfterTick = accumulated
                        }
                    }

                    if (flushSeconds > 0L) {
                        flushShortFormSecondsSafe(flushSeconds, date = today)
                    }

                    val settings = currentSettings
                    val stats = checkDailyLimitUseCase.getTodayStats(
                        dailyLimitMinutes = settings.dailyLimitMinutes,
                        date = today,
                        shortFormDailyLimitMinutes = settings.shortFormDailyLimitMinutes
                    )
                    val effectiveStats = stats.copy(
                        shortFormSeconds = stats.shortFormSeconds + pendingAfterTick
                    )

                    maybeSendSoftReminder(
                        isShortForm = true,
                        remainingSeconds = effectiveStats.remainingShortFormSeconds,
                        limitMinutes = settings.shortFormDailyLimitMinutes,
                        date = today
                    )

                    // Flush eagerly when close to the short-form daily limit
                    if (effectiveStats.remainingShortFormSeconds <= WATCH_TICK_INTERVAL_MS / 1000L &&
                        pendingAfterTick > 0L
                    ) {
                        val eagerFlush = shortFormMutex.withLock {
                            if (activeShortFormPendingSeconds > 0L) {
                                val sec = activeShortFormPendingSeconds
                                activeShortFormPendingSeconds = 0L
                                sec
                            } else {
                                0L
                            }
                        }
                        if (eagerFlush > 0L) {
                            flushShortFormSecondsSafe(eagerFlush, date = today)
                        }
                    }

                    if (settings.shortFormDailyLimitMinutes == 0 ||
                        effectiveStats.isShortFormLimitExceeded
                    ) {
                        lastShortFormBlockedPlatform = currentPlatform
                        enforceShortFormBlock(currentPlatform, settings.shortFormDailyLimitMinutes)
                        clearShortFormSession(flushPending = true)
                        break
                    }
                }
            }
        }
    }

    private suspend fun clearShortFormSession(flushPending: Boolean) {
        val now = SystemClock.elapsedRealtime()
        var secondsToFlush = 0L
        var jobToCancel: Job? = null

        shortFormMutex.withLock {
            val prevPlatform = activeShortFormPlatform
            activeShortFormPlatform = ShortFormPlatform.NONE
            jobToCancel = shortFormTickerJob
            shortFormTickerJob = null
            if (flushPending && prevPlatform != ShortFormPlatform.NONE) {
                val delta = checkDailyLimitUseCase.clampWatchDelta(
                    ((now - activeShortFormLastTickMs) / 1000L).coerceAtLeast(0L)
                )
                secondsToFlush = activeShortFormPendingSeconds + delta
            }
            activeShortFormPendingSeconds = 0L
            activeShortFormLastTickMs = 0L
        }

        if (secondsToFlush > 0L) {
            withContext(NonCancellable) {
                flushShortFormSecondsSafe(secondsToFlush)
            }
        }

        val currentJob = currentCoroutineContext()[Job]
        if (jobToCancel != null && jobToCancel !== currentJob) {
            jobToCancel?.cancel()
        }
    }

    private fun clearShortFormBlockedState() {
        lastShortFormBlockedPlatform = ShortFormPlatform.NONE
        dismissedShortFormPlatform = ShortFormPlatform.NONE
    }

    private suspend fun enforceShortFormBlock(
        platform: ShortFormPlatform,
        limitMinutes: Int,
        activeRoot: AccessibilityNodeInfo? = null
    ) {
        val now = SystemClock.elapsedRealtime()
        while (true) {
            val prev = lastShortFormActionMs.get()
            if (prev != 0L && now - prev < SHORT_FORM_BLOCK_COOLDOWN_MS) return
            if (lastShortFormActionMs.compareAndSet(prev, now)) break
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

        val message = if (limitMinutes <= 0) {
            localizedString(R.string.overlay_short_form_blocked_zero)
        } else {
            localizedString(R.string.overlay_short_form_exceeded_msg, limitMinutes)
        }

        val prevToast = lastToastMs.get()
        if ((prevToast == 0L || now - prevToast >= TOAST_COOLDOWN_MS) &&
            lastToastMs.compareAndSet(prevToast, now)
        ) {
            mainHandler.post {
                Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
            }
        }

        val clickedTab = when (platform) {
            ShortFormPlatform.TIKTOK -> ShortFormBlocker.clickMatchingTab(
                rootNode = activeRoot,
                labels = listOf("Вхідні", "Inbox", "Входящие")
            )
            ShortFormPlatform.INSTAGRAM_REELS -> ShortFormBlocker.clickMatchingTab(
                rootNode = activeRoot,
                labels = listOf("Головна", "Home", "Главная"),
                viewIdHints = listOf("feed_tab")
            )
            ShortFormPlatform.YOUTUBE_SHORTS -> {
                val ytRoot = activeRoot ?: findYouTubeWindowRoot()
                try {
                    ShortFormBlocker.clickMatchingTab(
                        rootNode = ytRoot,
                        labels = listOf("Головна", "Home", "Главная")
                    )
                } finally {
                    if (activeRoot == null && ytRoot != null) {
                        nodeFinder.safeRecycle(ytRoot)
                    }
                }
            }
            ShortFormPlatform.NONE -> false
        }

        if (!clickedTab) {
            mainHandler.post {
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
        }

        Log.d(
            TAG,
            "enforceShortFormBlock platform=$platform limit=${limitMinutes}m clickedTab=$clickedTab fallbackBack=${!clickedTab}"
        )
    }

    private fun isShortFormPlatformStillForeground(platform: ShortFormPlatform): Boolean {
        return when (platform) {
            ShortFormPlatform.NONE -> false
            ShortFormPlatform.YOUTUBE_SHORTS -> isYouTubeForeground()
            ShortFormPlatform.TIKTOK -> {
                val other = findActiveNonYouTubeWindow() ?: return false
                val (pkg, root) = other
                nodeFinder.safeRecycle(root)
                ShortFormBlocker.isTikTokPackage(pkg)
            }
            ShortFormPlatform.INSTAGRAM_REELS -> {
                val other = findActiveNonYouTubeWindow() ?: return false
                val (pkg, root) = other
                val isReels = try {
                    pkg == ShortFormBlocker.INSTAGRAM_PACKAGE &&
                        ShortFormBlocker.isInstagramReels(ShortFormBlocker.collectSnapshots(root))
                } catch (_: Exception) {
                    false
                } finally {
                    nodeFinder.safeRecycle(root)
                }
                isReels
            }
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
        if (blockOverlayManager.isShowing &&
            !blockOverlayManager.isPinOverlayShowing &&
            lastShortFormBlockedPlatform == ShortFormPlatform.NONE
        ) {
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

    private fun localizedString(resId: Int, vararg args: Any): String {
        val tag = currentSettings.languageTag.trim().ifBlank {
            runCatching {
                AppCompatDelegate.getApplicationLocales()
                    .toLanguageTags()
                    .substringBefore(',')
                    .trim()
            }.getOrDefault("")
        }
        val ctx = if (tag.isNotBlank()) {
            val cachedCtx = cachedLocalizedContext
            if (cachedCtx != null && cachedLocalizedTag == tag) {
                cachedCtx
            } else {
                val config = Configuration(resources.configuration)
                config.setLocale(Locale.forLanguageTag(tag))
                createConfigurationContext(config).also {
                    cachedLocalizedTag = tag
                    cachedLocalizedContext = it
                }
            }
        } else {
            this
        }
        return if (args.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *args)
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
     * Scans interactive windows once via [AccessibilityService.getWindows] to locate either an
     * active monitored non-YouTube window (`Settings`, `TikTok`, `Instagram`) or a YouTube window
     * (foreground, split-screen, or PiP). Caller owns the returned root node and must recycle it.
     */
    private fun findForegroundWindow(): ForegroundWindow? {
        val interactiveWindows = runCatching { windows }.getOrNull().orEmpty()
        var fallbackOther: Pair<String, AccessibilityNodeInfo>? = null
        var primaryYouTube: AccessibilityNodeInfo? = null
        var fallbackYouTube: AccessibilityNodeInfo? = null

        for (window in interactiveWindows) {
            val isPrimary = window.isActive || window.isFocused
            val isAppWindow = window.type == AccessibilityWindowInfo.TYPE_APPLICATION
            val shouldInspect = isPrimary || (blockOverlayManager.isShowing && isAppWindow) || primaryYouTube == null
            val root = if (shouldInspect) runCatching { window.root }.getOrNull() else null
            val pkg = root?.packageName?.toString()

            if (root != null && pkg != null && pkg != packageName) {
                when {
                    pkg == YOUTUBE_PACKAGE -> {
                        if (isPrimary) {
                            if (primaryYouTube != null) nodeFinder.safeRecycle(primaryYouTube)
                            primaryYouTube = root
                        } else if (fallbackYouTube == null) {
                            fallbackYouTube = root
                        } else {
                            nodeFinder.safeRecycle(root)
                        }
                    }
                    ShortFormBlocker.isMonitoredPackage(pkg) -> {
                        if (isPrimary) {
                            fallbackOther?.second?.let { nodeFinder.safeRecycle(it) }
                            if (primaryYouTube != null) nodeFinder.safeRecycle(primaryYouTube)
                            if (fallbackYouTube != null) nodeFinder.safeRecycle(fallbackYouTube)
                            safeRecycleWindow(window)
                            return ForegroundWindow.NonYouTube(pkg, root)
                        }
                        if (blockOverlayManager.isShowing && isAppWindow && fallbackOther == null) {
                            fallbackOther = pkg to root
                        } else {
                            nodeFinder.safeRecycle(root)
                        }
                    }
                    else -> nodeFinder.safeRecycle(root)
                }
            } else if (root != null) {
                nodeFinder.safeRecycle(root)
            }
            safeRecycleWindow(window)
        }

        if (fallbackOther != null) {
            if (primaryYouTube != null) nodeFinder.safeRecycle(primaryYouTube)
            if (fallbackYouTube != null) nodeFinder.safeRecycle(fallbackYouTube)
            return ForegroundWindow.NonYouTube(fallbackOther.first, fallbackOther.second)
        }
        val ytRoot = primaryYouTube ?: fallbackYouTube
        if (primaryYouTube != null && fallbackYouTube != null) {
            nodeFinder.safeRecycle(fallbackYouTube)
        }
        return ytRoot?.let { ForegroundWindow.YouTube(it) }
    }

    /**
     * Finds the active/focused window root for monitored non-YouTube packages
     * (`com.android.settings`, TikTok, Instagram). Returns `null` if none is active/focused.
     * Caller owns the returned [AccessibilityNodeInfo] and must recycle it via [NodeFinder.safeRecycle].
     */
    private fun findActiveNonYouTubeWindow(): Pair<String, AccessibilityNodeInfo>? {
        val interactiveWindows = runCatching { windows }.getOrNull().orEmpty()
        var fallback: Pair<String, AccessibilityNodeInfo>? = null
        for (window in interactiveWindows) {
            val isPrimary = window.isActive || window.isFocused
            val isAppWindow = window.type == AccessibilityWindowInfo.TYPE_APPLICATION
            val root = if (isPrimary || (blockOverlayManager.isShowing && isAppWindow)) {
                runCatching { window.root }.getOrNull()
            } else {
                null
            }
            val pkg = root?.packageName?.toString()
            if (root != null &&
                pkg != null &&
                pkg != YOUTUBE_PACKAGE &&
                pkg != packageName &&
                ShortFormBlocker.isMonitoredPackage(pkg)
            ) {
                if (isPrimary) {
                    fallback?.second?.let { nodeFinder.safeRecycle(it) }
                    safeRecycleWindow(window)
                    return pkg to root
                }
                if (fallback == null) {
                    fallback = pkg to root
                    safeRecycleWindow(window)
                    continue
                }
            }
            if (root != null) {
                nodeFinder.safeRecycle(root)
            }
            safeRecycleWindow(window)
        }
        return fallback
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
        private const val SOFT_REMINDER_THRESHOLD_SECONDS = 300L
        private const val BLOCK_COOLDOWN_MS = 400L
        private const val SHORT_FORM_BLOCK_COOLDOWN_MS = 450L
        private const val TIKTOK_DM_SESSION_WINDOW_MS = 10L * 60L * 1000L
        private const val STRICT_MODE_PROMPT_COOLDOWN_MS = 800L
        private const val SETTINGS_ROOT_SCAN_INTERVAL_MS = 120L
        private const val STRICT_MODE_UNLOCK_WINDOW_MS = 2L * 60L * 1000L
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
