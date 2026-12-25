package com.example.ytgeminicontrol.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ytgeminicontrol.R
import com.example.ytgeminicontrol.data.export.VideoCacheCsvExporter
import com.example.ytgeminicontrol.data.local.AppDao
import com.example.ytgeminicontrol.data.local.ChannelRuleEntity
import com.example.ytgeminicontrol.data.local.DailyWatchStatsEntity
import com.example.ytgeminicontrol.data.local.DataStorePreferences
import com.example.ytgeminicontrol.data.local.WatchLogEntity
import com.example.ytgeminicontrol.domain.model.AiProvider
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.AppThemeMode
import com.example.ytgeminicontrol.domain.model.ChannelRule
import com.example.ytgeminicontrol.domain.model.ClassificationSource
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.RuleType
import com.example.ytgeminicontrol.domain.model.VideoInfo
import com.example.ytgeminicontrol.domain.model.WatchLogItem
import com.example.ytgeminicontrol.domain.model.WatchStats
import com.example.ytgeminicontrol.domain.usecase.AnalyzeVideoUseCase
import com.example.ytgeminicontrol.domain.usecase.CheckDailyLimitUseCase
import com.example.ytgeminicontrol.ml.LocalModelDownloader
import com.example.ytgeminicontrol.ml.LocalVideoClassifier
import com.example.ytgeminicontrol.ml.ModelDownloadState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class UiMessage(
    @StringRes val resId: Int,
    val args: List<Any> = emptyList()
)

data class MainUiState(
    val isLoading: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val todayStats: WatchStats = WatchStats(date = CheckDailyLimitUseCase.todayDateKey()),
    val weeklyStats: List<DailyWatchStatsEntity> = emptyList(),
    val recentLogs: List<WatchLogItem> = emptyList(),
    val channelRules: List<ChannelRule> = emptyList(),
    val cacheCount: Int = 0,
    val isServiceEnabled: Boolean = false,
    val isOverlayPermissionGranted: Boolean = false,
    val isNotificationListenerGranted: Boolean = false,
    val isLocalMlModelAvailable: Boolean = false
)

private data class DataSnapshot(
    val settings: AppSettings,
    val currentDate: String,
    val statsEntity: DailyWatchStatsEntity?,
    val weeklyStats: List<DailyWatchStatsEntity>,
    val logs: List<WatchLogItem>,
    val rules: List<ChannelRule>
)

private data class StatusSnapshot(
    val cacheCount: Int,
    val serviceEnabled: Boolean,
    val overlayGranted: Boolean,
    val notificationListenerGranted: Boolean,
    val localMlModelAvailable: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel @Inject constructor(
    private val appDao: AppDao,
    private val preferences: DataStorePreferences,
    private val analyzeVideoUseCase: AnalyzeVideoUseCase,
    private val localVideoClassifier: LocalVideoClassifier,
    private val localModelDownloader: LocalModelDownloader
) : ViewModel() {

    val modelDownloadState: StateFlow<ModelDownloadState> = localModelDownloader.state

    private val isServiceEnabledFlow = MutableStateFlow(false)
    private val isOverlayPermissionGrantedFlow = MutableStateFlow(false)
    private val isNotificationListenerGrantedFlow = MutableStateFlow(false)
    private val isLocalMlModelAvailableFlow = MutableStateFlow(false)
    private val todayDateFlow = MutableStateFlow(CheckDailyLimitUseCase.todayDateKey())

    init {
        refreshLocalMlStatus()
    }

    private val _events = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val events: SharedFlow<UiMessage> = _events.asSharedFlow()

    val themeMode: StateFlow<AppThemeMode> = preferences.settingsFlow
        .map { it.themeMode }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = AppThemeMode.SYSTEM
        )

    private val todayStatsPairFlow = todayDateFlow.flatMapLatest { date ->
        appDao.observeDailyStats(date)
            .distinctUntilChanged()
            .map { entity -> date to entity }
    }

    private val mappedLogsFlow = appDao.observeRecentLogs(limit = 40)
        .distinctUntilChanged()
        .map { logEntities ->
            logEntities.map { entity ->
                WatchLogItem(
                    id = entity.id,
                    title = entity.title,
                    channel = entity.channel,
                    category = ContentCategory.fromRaw(entity.category),
                    allowed = entity.allowed,
                    reason = entity.reason,
                    source = runCatching { ClassificationSource.valueOf(entity.source) }
                        .getOrDefault(ClassificationSource.GEMINI_API),
                    timestampMs = entity.timestampMs
                )
            }
        }
        .flowOn(Dispatchers.Default)

    private val mappedRulesFlow = appDao.observeChannelRules()
        .distinctUntilChanged()
        .map { ruleEntities ->
            ruleEntities.map { entity ->
                ChannelRule(
                    channelNormalized = entity.channelNormalized,
                    displayName = entity.displayName,
                    ruleType = runCatching { RuleType.valueOf(entity.ruleType) }
                        .getOrDefault(RuleType.BLACKLIST),
                    createdAtMs = entity.createdAtMs
                )
            }
        }
        .flowOn(Dispatchers.Default)

    private val dataFlow = combine(
        preferences.settingsFlow,
        todayStatsPairFlow,
        appDao.observeRecentDailyStats(limit = 7).distinctUntilChanged(),
        mappedLogsFlow,
        mappedRulesFlow
    ) { settings, dateAndStats, weeklyStats, logs, rules ->
        DataSnapshot(
            settings = settings,
            currentDate = dateAndStats.first,
            statsEntity = dateAndStats.second,
            weeklyStats = weeklyStats,
            logs = logs,
            rules = rules
        )
    }

    private val statusFlow = combine(
        appDao.observeCacheSize().distinctUntilChanged(),
        isServiceEnabledFlow,
        isOverlayPermissionGrantedFlow,
        isNotificationListenerGrantedFlow,
        isLocalMlModelAvailableFlow
    ) { cacheCount, serviceEnabled, overlayGranted, notificationListenerGranted, localMlModelAvailable ->
        StatusSnapshot(
            cacheCount = cacheCount,
            serviceEnabled = serviceEnabled,
            overlayGranted = overlayGranted,
            notificationListenerGranted = notificationListenerGranted,
            localMlModelAvailable = localMlModelAvailable
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        dataFlow,
        statusFlow
    ) { data, status ->
        val statsEntity = data.statsEntity
        val watchStats = WatchStats(
            date = data.currentDate,
            educationSeconds = statsEntity?.educationSeconds ?: 0L,
            entertainmentSeconds = statsEntity?.entertainmentSeconds ?: 0L,
            blockedCount = statsEntity?.blockedCount ?: 0,
            dailyLimitMinutes = data.settings.dailyLimitMinutes,
            shortFormSeconds = statsEntity?.shortFormSeconds ?: 0L,
            shortFormDailyLimitMinutes = data.settings.shortFormDailyLimitMinutes
        )

        MainUiState(
            isLoading = false,
            settings = data.settings,
            todayStats = watchStats,
            weeklyStats = data.weeklyStats,
            recentLogs = data.logs,
            channelRules = data.rules,
            cacheCount = status.cacheCount,
            isServiceEnabled = status.serviceEnabled,
            isOverlayPermissionGranted = status.overlayGranted,
            isNotificationListenerGranted = status.notificationListenerGranted,
            isLocalMlModelAvailable = status.localMlModelAvailable
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState()
    )

    fun updateServiceStatus(enabled: Boolean) {
        isServiceEnabledFlow.value = enabled
    }

    fun updateOverlayPermissionStatus(granted: Boolean) {
        isOverlayPermissionGrantedFlow.value = granted
    }

    fun updateNotificationListenerStatus(granted: Boolean) {
        isNotificationListenerGrantedFlow.value = granted
    }

    fun refreshLocalMlStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val available = runCatching { localVideoClassifier.isModelAvailable() }.getOrDefault(false)
            isLocalMlModelAvailableFlow.value = available
        }
    }

    fun refreshDateIfNeeded() {
        val current = CheckDailyLimitUseCase.todayDateKey()
        if (todayDateFlow.value != current) {
            todayDateFlow.value = current
        }
    }

    fun saveAiProvider(provider: AiProvider) {
        viewModelScope.launch {
            preferences.saveAiProvider(provider)
            analyzeVideoUseCase.invalidateMemoryCache()
        }
    }

    fun saveApiKey(rawKey: String) {
        viewModelScope.launch {
            preferences.saveApiKey(rawKey)
            val msgRes = if (rawKey.isBlank()) R.string.msg_api_key_cleared else R.string.msg_api_key_saved
            _events.emit(UiMessage(msgRes))
        }
    }

    fun saveCustomModel(provider: AiProvider, rawModel: String) {
        viewModelScope.launch {
            preferences.saveCustomModel(provider, rawModel)
            analyzeVideoUseCase.invalidateMemoryCache()
            _events.emit(UiMessage(R.string.msg_model_saved))
        }
    }

    fun updateDailyLimitMinutes(minutes: Int) {
        viewModelScope.launch {
            val updated = preferences.saveDailyLimitWithLock(minutes)
            if (updated) {
                _events.emit(UiMessage(R.string.msg_limit_updated, listOf(minutes)))
            } else {
                _events.emit(UiMessage(R.string.msg_limit_locked))
            }
        }
    }

    fun updateShortFormDailyLimitMinutes(minutes: Int) {
        viewModelScope.launch {
            val updated = preferences.saveShortFormLimitWithLock(minutes)
            if (updated) {
                _events.emit(UiMessage(R.string.msg_short_form_limit_updated, listOf(minutes)))
            } else {
                _events.emit(UiMessage(R.string.msg_short_form_limit_locked))
            }
        }
    }

    suspend fun exportVideoCacheCsv(): Pair<Int, String> = withContext(Dispatchers.IO) {
        val rows = appDao.getAllCachedVideos()
        rows.size to VideoCacheCsvExporter.toCsv(rows)
    }

    fun setBlockShorts(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setBlockShorts(enabled)
            val msgRes = if (enabled) R.string.msg_shorts_enabled else R.string.msg_shorts_disabled
            _events.emit(UiMessage(msgRes))
        }
    }

    fun setUseLocalMlClassifier(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setUseLocalMlClassifier(enabled)
            val msgRes = if (enabled) R.string.msg_local_ml_enabled else R.string.msg_local_ml_disabled
            _events.emit(UiMessage(msgRes))
        }
    }

    fun setAllowTikTokDmVideos(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAllowTikTokDmVideos(enabled)
        }
    }

    fun downloadLocalMlModel() {
        viewModelScope.launch {
            val ok = localModelDownloader.downloadAll()
            refreshLocalMlStatus()
            if (ok) {
                _events.emit(UiMessage(R.string.msg_local_ml_downloaded))
            }
        }
    }

    fun updateLocalMlWeights() {
        viewModelScope.launch {
            val ok = localModelDownloader.updateWeightsOnly()
            refreshLocalMlStatus()
            if (ok) {
                _events.emit(UiMessage(R.string.msg_local_ml_weights_updated))
            }
        }
    }

    fun updateThemeMode(themeMode: AppThemeMode) {
        viewModelScope.launch {
            preferences.saveThemeMode(themeMode)
        }
    }

    fun updateLanguageTag(languageTag: String) {
        viewModelScope.launch {
            preferences.saveLanguageTag(languageTag)
        }
    }

    fun savePin(pin: String) {
        val normalized = pin.trim()
        if (normalized.length < MIN_PASSWORD_LENGTH) {
            viewModelScope.launch { _events.emit(UiMessage(R.string.msg_pin_invalid)) }
            return
        }
        viewModelScope.launch {
            preferences.setPin(normalized)
            _events.emit(UiMessage(R.string.msg_pin_enabled))
        }
    }

    fun clearPin() {
        viewModelScope.launch {
            preferences.clearPin()
            _events.emit(UiMessage(R.string.msg_pin_disabled))
        }
    }

    suspend fun verifyPin(pin: String): Boolean = preferences.verifyPin(pin)

    fun addChannelRule(channelName: String, ruleType: RuleType) {
        val trimmed = channelName.trim()
        if (trimmed.isEmpty()) return
        val normalized = VideoInfo.normalizeText(trimmed)
        viewModelScope.launch {
            appDao.upsertChannelRule(
                ChannelRuleEntity(
                    channelNormalized = normalized,
                    displayName = trimmed.take(80),
                    ruleType = ruleType.name,
                    createdAtMs = System.currentTimeMillis()
                )
            )
            analyzeVideoUseCase.invalidateMemoryCache()
            val msgRes = if (ruleType == RuleType.WHITELIST) {
                R.string.msg_channel_added_whitelist
            } else {
                R.string.msg_channel_added_blacklist
            }
            _events.emit(UiMessage(msgRes, listOf(trimmed)))
        }
    }

    fun removeChannelRule(channelNormalized: String) {
        viewModelScope.launch {
            appDao.deleteChannelRule(channelNormalized)
            analyzeVideoUseCase.invalidateMemoryCache()
            _events.emit(UiMessage(R.string.msg_rule_removed))
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            appDao.clearAllCache()
            analyzeVideoUseCase.invalidateMemoryCache()
            _events.emit(UiMessage(R.string.msg_cache_cleared))
        }
    }

    fun clearWatchLog() {
        viewModelScope.launch {
            appDao.clearWatchLog()
            _events.emit(UiMessage(R.string.msg_history_cleared))
        }
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
    }
}
