package com.example.ytgeminicontrol.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ytgeminicontrol.R
import com.example.ytgeminicontrol.data.local.AppDao
import com.example.ytgeminicontrol.data.local.ChannelRuleEntity
import com.example.ytgeminicontrol.data.local.DailyWatchStatsEntity
import com.example.ytgeminicontrol.data.local.DataStorePreferences
import com.example.ytgeminicontrol.data.local.WatchLogEntity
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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UiMessage(
    @StringRes val resId: Int,
    val args: List<Any> = emptyList()
)

data class MainUiState(
    val isLoading: Boolean = true,
    val settings: AppSettings = AppSettings(),
    val todayStats: WatchStats = WatchStats(date = CheckDailyLimitUseCase.todayDateKey()),
    val recentLogs: List<WatchLogItem> = emptyList(),
    val channelRules: List<ChannelRule> = emptyList(),
    val cacheCount: Int = 0,
    val isServiceEnabled: Boolean = false,
    val isOverlayPermissionGranted: Boolean = false,
    val isNotificationListenerGranted: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel @Inject constructor(
    private val appDao: AppDao,
    private val preferences: DataStorePreferences,
    private val analyzeVideoUseCase: AnalyzeVideoUseCase
) : ViewModel() {

    private val isServiceEnabledFlow = MutableStateFlow(false)
    private val isOverlayPermissionGrantedFlow = MutableStateFlow(false)
    private val isNotificationListenerGrantedFlow = MutableStateFlow(false)
    private val todayDateFlow = MutableStateFlow(CheckDailyLimitUseCase.todayDateKey())

    private val _events = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val events: SharedFlow<UiMessage> = _events.asSharedFlow()

    private val todayStatsPairFlow = todayDateFlow.flatMapLatest { date ->
        appDao.observeDailyStats(date).map { entity -> date to entity }
    }

    val uiState: StateFlow<MainUiState> = combine(
        preferences.settingsFlow,
        todayStatsPairFlow,
        appDao.observeRecentLogs(limit = 40),
        appDao.observeChannelRules(),
        appDao.observeCacheSize(),
        isServiceEnabledFlow,
        isOverlayPermissionGrantedFlow,
        isNotificationListenerGrantedFlow
    ) { values ->
        val settings = values[0] as AppSettings
        @Suppress("UNCHECKED_CAST")
        val dateAndStats = values[1] as Pair<String, DailyWatchStatsEntity?>
        val currentDate = dateAndStats.first
        val statsEntity = dateAndStats.second
        @Suppress("UNCHECKED_CAST")
        val logEntities = values[2] as List<WatchLogEntity>
        @Suppress("UNCHECKED_CAST")
        val ruleEntities = values[3] as List<ChannelRuleEntity>
        val cacheCount = values[4] as Int
        val serviceEnabled = values[5] as Boolean
        val overlayGranted = values[6] as Boolean
        val notificationListenerGranted = values[7] as Boolean

        val watchStats = WatchStats(
            date = currentDate,
            educationSeconds = statsEntity?.educationSeconds ?: 0L,
            entertainmentSeconds = statsEntity?.entertainmentSeconds ?: 0L,
            blockedCount = statsEntity?.blockedCount ?: 0,
            dailyLimitMinutes = settings.dailyLimitMinutes
        )

        val logs = logEntities.map { entity ->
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

        val rules = ruleEntities.map { entity ->
            ChannelRule(
                channelNormalized = entity.channelNormalized,
                displayName = entity.displayName,
                ruleType = runCatching { RuleType.valueOf(entity.ruleType) }
                    .getOrDefault(RuleType.BLACKLIST),
                createdAtMs = entity.createdAtMs
            )
        }

        MainUiState(
            isLoading = false,
            settings = settings,
            todayStats = watchStats,
            recentLogs = logs,
            channelRules = rules,
            cacheCount = cacheCount,
            isServiceEnabled = serviceEnabled,
            isOverlayPermissionGranted = overlayGranted,
            isNotificationListenerGranted = notificationListenerGranted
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

    fun refreshDateIfNeeded() {
        val current = CheckDailyLimitUseCase.todayDateKey()
        if (todayDateFlow.value != current) {
            todayDateFlow.value = current
        }
    }

    fun saveApiKey(rawKey: String) {
        viewModelScope.launch {
            preferences.saveApiKey(rawKey)
            val msgRes = if (rawKey.isBlank()) R.string.msg_api_key_cleared else R.string.msg_api_key_saved
            _events.emit(UiMessage(msgRes))
        }
    }

    fun updateDailyLimitMinutes(minutes: Int) {
        viewModelScope.launch {
            preferences.saveDailyLimitMinutes(minutes)
            _events.emit(UiMessage(R.string.msg_limit_updated, listOf(minutes)))
        }
    }

    fun setBlockShorts(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setBlockShorts(enabled)
            val msgRes = if (enabled) R.string.msg_shorts_enabled else R.string.msg_shorts_disabled
            _events.emit(UiMessage(msgRes))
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
        if (pin.length != 4 || !pin.all { it.isDigit() }) {
            viewModelScope.launch { _events.emit(UiMessage(R.string.msg_pin_invalid)) }
            return
        }
        viewModelScope.launch {
            preferences.setPin(pin)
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
}
