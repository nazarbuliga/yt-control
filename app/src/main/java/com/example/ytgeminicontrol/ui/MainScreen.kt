package com.example.ytgeminicontrol.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ytgeminicontrol.R
import com.example.ytgeminicontrol.data.local.DailyWatchStatsEntity
import com.example.ytgeminicontrol.domain.model.AiProvider
import com.example.ytgeminicontrol.domain.model.AppLanguage
import com.example.ytgeminicontrol.domain.model.AppSettings
import com.example.ytgeminicontrol.domain.model.AppThemeMode
import com.example.ytgeminicontrol.domain.model.ChannelRule
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.RuleType
import com.example.ytgeminicontrol.domain.model.WatchLogItem
import com.example.ytgeminicontrol.domain.model.WatchStats
import com.example.ytgeminicontrol.ml.ModelDownloadState
import com.example.ytgeminicontrol.ui.theme.MinimalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LIMIT_OPTIONS = listOf(0, 60, 75, 90, 105, 120)
private val SYSTEM_ZONE_ID: ZoneId = ZoneId.systemDefault()
private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(SYSTEM_ZONE_ID)

private enum class MainTab(val titleRes: Int) {
    OVERVIEW(R.string.tab_overview),
    RULES(R.string.tab_rules),
    SETTINGS(R.string.tab_settings)
}

private data class ConfirmationDialogData(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val onConfirm: () -> Unit
)

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit = {},
    onOpenOverlaySettings: () -> Unit = {},
    onOpenNotificationListenerSettings: () -> Unit = {},
    onSelectLanguage: (String) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadState by viewModel.modelDownloadState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val overviewListState = rememberLazyListState()
    val rulesListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()
    var pendingProtectedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var confirmationDialog by remember { mutableStateOf<ConfirmationDialogData?>(null) }

    val clearKeyTitle = stringResource(R.string.dialog_clear_key_title)
    val clearKeyMsg = stringResource(R.string.dialog_clear_key_msg)
    val clearCacheTitle = stringResource(R.string.dialog_clear_cache_title)
    val clearCacheMsg = stringResource(R.string.dialog_clear_cache_msg)
    val clearLogTitle = stringResource(R.string.dialog_clear_log_title)
    val clearLogMsg = stringResource(R.string.dialog_clear_log_msg)
    val clearLabel = stringResource(R.string.action_clear)
    val confirmLabel = stringResource(R.string.action_confirm)
    val limitLockTitle = stringResource(R.string.dialog_limit_lock_title)
    val shortFormLockTitle = stringResource(R.string.dialog_short_form_lock_title)
    val wrongPinError = stringResource(R.string.dialog_pin_error)

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val (count, csv) = viewModel.exportVideoCacheCsv()
                if (count == 0) {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(R.string.msg_export_csv_empty))
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output stream")
                }
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    context.getString(R.string.msg_export_csv_success, count)
                )
            }.onFailure {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(context.getString(R.string.msg_export_csv_error))
            }
        }
    }

    LaunchedEffect(selectedTabIndex) {
        if (MainTab.entries[selectedTabIndex] == MainTab.SETTINGS) {
            viewModel.refreshLocalMlStatus()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { uiMessage ->
            val resolved = if (uiMessage.args.isEmpty()) {
                context.getString(uiMessage.resId)
            } else {
                context.getString(uiMessage.resId, *uiMessage.args.toTypedArray())
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(resolved)
        }
    }

    fun runProtected(action: () -> Unit) {
        if (state.settings.isPinEnabled) {
            pinError = null
            pendingProtectedAction = action
        } else {
            action()
        }
    }

    Scaffold(
        containerColor = MinimalPalette.Canvas,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            TopHeader(isServiceEnabled = state.isServiceEnabled)
            Spacer(modifier = Modifier.height(16.dp))
            MinimalSegmentedTabs(
                tabs = MainTab.entries,
                selectedIndex = selectedTabIndex,
                onSelect = { selectedTabIndex = it }
            )
            Spacer(modifier = Modifier.height(16.dp))

            when (MainTab.entries[selectedTabIndex]) {
                MainTab.OVERVIEW -> OverviewTab(
                    listState = overviewListState,
                    state = state,
                    downloadState = downloadState,
                    onDownloadLocalMl = { viewModel.downloadLocalMlModel() },
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onOpenAppDetailsSettings = onOpenAppDetailsSettings,
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
                    onNavigateToSettings = { selectedTabIndex = MainTab.SETTINGS.ordinal },
                    onQuickWhitelist = { channel ->
                        runProtected { viewModel.addChannelRule(channel, RuleType.WHITELIST) }
                    },
                    onQuickBlacklist = { channel ->
                        viewModel.addChannelRule(channel, RuleType.BLACKLIST)
                    }
                )

                MainTab.RULES -> RulesTab(
                    listState = rulesListState,
                    blockShorts = state.settings.blockShorts,
                    rules = state.channelRules,
                    onToggleBlockShorts = { enabled ->
                        if (!enabled) {
                            runProtected { viewModel.setBlockShorts(false) }
                        } else {
                            viewModel.setBlockShorts(true)
                        }
                    },
                    onAddRule = { name, type, onSuccess ->
                        if (type == RuleType.WHITELIST) {
                            runProtected {
                                viewModel.addChannelRule(name, type)
                                onSuccess()
                            }
                        } else {
                            viewModel.addChannelRule(name, type)
                            onSuccess()
                        }
                    },
                    onRemoveRule = { rule ->
                        if (rule.ruleType == RuleType.BLACKLIST) {
                            runProtected { viewModel.removeChannelRule(rule.channelNormalized) }
                        } else {
                            viewModel.removeChannelRule(rule.channelNormalized)
                        }
                    }
                )

                MainTab.SETTINGS -> SettingsTab(
                    listState = settingsListState,
                    state = state,
                    downloadState = downloadState,
                    onRequirePin = ::runProtected,
                    onSelectLanguage = onSelectLanguage,
                    onSelectThemeMode = { viewModel.updateThemeMode(it) },
                    onSelectAiProvider = { viewModel.saveAiProvider(it) },
                    onSaveCustomModel = { provider, model -> viewModel.saveCustomModel(provider, model) },
                    onSaveApiKey = { newKey ->
                        if (state.settings.hasApiKey && newKey.trim() != state.settings.apiKey) {
                            runProtected { viewModel.saveApiKey(newKey) }
                        } else {
                            viewModel.saveApiKey(newKey)
                        }
                    },
                    onToggleLocalMl = { enabled -> viewModel.setUseLocalMlClassifier(enabled) },
                    onDownloadLocalMl = { viewModel.downloadLocalMlModel() },
                    onUpdateLocalMlWeights = { viewModel.updateLocalMlWeights() },
                    onRequestClearApiKey = { onCleared ->
                        confirmationDialog = ConfirmationDialogData(
                            title = clearKeyTitle,
                            message = clearKeyMsg,
                            confirmLabel = clearLabel,
                            onConfirm = {
                                runProtected {
                                    viewModel.saveApiKey("")
                                    onCleared()
                                }
                            }
                        )
                    },
                    onSelectLimit = { minutes ->
                        if (state.settings.isLimitLocked()) return@SettingsTab
                        val limitLabel = if (minutes == 0) {
                            context.getString(R.string.duration_zero_s)
                        } else {
                            context.getString(R.string.duration_minutes, minutes)
                        }
                        confirmationDialog = ConfirmationDialogData(
                            title = limitLockTitle,
                            message = context.getString(R.string.dialog_limit_lock_msg, limitLabel),
                            confirmLabel = confirmLabel,
                            onConfirm = {
                                if (minutes > state.settings.dailyLimitMinutes) {
                                    runProtected { viewModel.updateDailyLimitMinutes(minutes) }
                                } else {
                                    viewModel.updateDailyLimitMinutes(minutes)
                                }
                            }
                        )
                    },
                    onSelectShortFormLimit = { minutes ->
                        if (state.settings.isShortFormLimitLocked()) return@SettingsTab
                        val limitLabel = if (minutes == 0) {
                            context.getString(R.string.short_form_zero_min)
                        } else {
                            context.getString(R.string.duration_minutes, minutes)
                        }
                        confirmationDialog = ConfirmationDialogData(
                            title = shortFormLockTitle,
                            message = context.getString(R.string.dialog_short_form_lock_msg, limitLabel),
                            confirmLabel = confirmLabel,
                            onConfirm = {
                                if (minutes > state.settings.shortFormDailyLimitMinutes) {
                                    runProtected { viewModel.updateShortFormDailyLimitMinutes(minutes) }
                                } else {
                                    viewModel.updateShortFormDailyLimitMinutes(minutes)
                                }
                            }
                        )
                    },
                    onToggleAllowTikTokDmVideos = { enabled ->
                        viewModel.setAllowTikTokDmVideos(enabled)
                    },
                    onExportCacheCsv = {
                        if (state.cacheCount == 0) {
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.msg_export_csv_empty)
                                )
                            }
                        } else {
                            exportCsvLauncher.launch("focustube_cache_${LocalDate.now()}.csv")
                        }
                    },
                    onSavePin = { viewModel.savePin(it) },
                    onClearPin = { runProtected { viewModel.clearPin() } },
                    onRequestClearCache = {
                        confirmationDialog = ConfirmationDialogData(
                            title = clearCacheTitle,
                            message = clearCacheMsg,
                            confirmLabel = clearLabel,
                            onConfirm = { viewModel.clearCache() }
                        )
                    },
                    onRequestClearLog = {
                        confirmationDialog = ConfirmationDialogData(
                            title = clearLogTitle,
                            message = clearLogMsg,
                            confirmLabel = clearLabel,
                            onConfirm = {
                                runProtected { viewModel.clearWatchLog() }
                            }
                        )
                    }
                )
            }
        }
    }

    confirmationDialog?.let { dialog ->
        AlertDialog(
            onDismissRequest = { confirmationDialog = null },
            containerColor = MinimalPalette.Surface,
            title = {
                Text(
                    text = dialog.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
            },
            text = {
                Text(
                    text = dialog.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val action = dialog.onConfirm
                        confirmationDialog = null
                        action()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MinimalPalette.AccentDark,
                        contentColor = MinimalPalette.OnAccent
                    )
                ) {
                    Text(dialog.confirmLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmationDialog = null }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = MinimalPalette.InkSecondary
                    )
                }
            }
        )
    }

    if (pendingProtectedAction != null) {
        PinVerificationDialog(
            errorMessage = pinError,
            onDismiss = {
                pendingProtectedAction = null
                pinError = null
            },
            onConfirm = { enteredPin ->
                scope.launch {
                    val ok = viewModel.verifyPin(enteredPin)
                    if (ok) {
                        val action = pendingProtectedAction
                        pendingProtectedAction = null
                        pinError = null
                        action?.invoke()
                    } else {
                        pinError = wrongPinError
                    }
                }
            }
        )
    }
}

@Composable
private fun TopHeader(isServiceEnabled: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = MinimalPalette.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.app_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MinimalPalette.InkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        StatusPill(
            text = stringResource(if (isServiceEnabled) R.string.status_active else R.string.status_inactive),
            background = if (isServiceEnabled) MinimalPalette.PositiveBg else MinimalPalette.SurfaceMuted,
            foreground = if (isServiceEnabled) MinimalPalette.PositiveFg else MinimalPalette.InkSecondary,
            showDot = true
        )
    }
}

@Composable
private fun MinimalSegmentedTabs(
    tabs: List<MainTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MinimalPalette.SurfaceMuted,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MinimalPalette.Surface else Color.Transparent,
                    shadowElevation = if (selected) 1.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelect(index) }
                        )
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(tab.titleRes),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MinimalPalette.InkPrimary else MinimalPalette.InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewTab(
    listState: LazyListState,
    state: MainUiState,
    downloadState: ModelDownloadState,
    onDownloadLocalMl: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onQuickWhitelist: (String) -> Unit,
    onQuickBlacklist: (String) -> Unit
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "hero_limit", contentType = "hero_limit") {
            DailyLimitCard(stats = state.todayStats)
        }

        item(key = "service_status", contentType = "service_status") {
            ServiceStatusCard(
                isEnabled = state.isServiceEnabled,
                hasApiKey = state.settings.hasApiKey,
                isOverlayGranted = state.isOverlayPermissionGranted,
                isNotificationListenerGranted = state.isNotificationListenerGranted,
                onOpenSettings = onOpenAccessibilitySettings,
                onOpenAppDetailsSettings = onOpenAppDetailsSettings,
                onOpenOverlaySettings = onOpenOverlaySettings,
                onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
                onNavigateToApiKey = onNavigateToSettings
            )
        }

        if (!state.isLocalMlModelAvailable ||
            downloadState is ModelDownloadState.Downloading ||
            downloadState is ModelDownloadState.Error
        ) {
            item(key = "offline_boost", contentType = "offline_boost") {
                InstantOfflineBoostCard(
                    downloadState = downloadState,
                    onDownloadClick = onDownloadLocalMl
                )
            }
        }

        item(key = "focus_dashboard", contentType = "focus_dashboard") {
            FocusDashboardCard(
                stats = state.todayStats,
                weeklyStats = state.weeklyStats
            )
        }

        item(key = "recent_checks_header", contentType = "section_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.recent_checks_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
                Text(
                    text = pluralStringResource(R.plurals.log_count, state.recentLogs.size, state.recentLogs.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkTertiary
                )
            }
        }

        if (state.isLoading) {
            item {
                MinimalCard {
                    Text(
                        text = stringResource(R.string.loading_data),
                        style = MaterialTheme.typography.bodySmall,
                        color = MinimalPalette.InkSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    )
                }
            }
        } else if (state.recentLogs.isEmpty()) {
            item {
                MinimalCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.history_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MinimalPalette.InkPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.history_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MinimalPalette.InkSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(
                items = state.recentLogs,
                key = { it.id },
                contentType = { "watch_log" }
            ) { item ->
                WatchLogCard(
                    item = item,
                    onWhitelist = onQuickWhitelist,
                    onBlacklist = onQuickBlacklist
                )
            }
        }
    }
}

@Composable
private fun ServiceStatusCard(
    isEnabled: Boolean,
    hasApiKey: Boolean,
    isOverlayGranted: Boolean,
    isNotificationListenerGranted: Boolean,
    onOpenSettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onNavigateToApiKey: () -> Unit
) {
    MinimalCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MinimalPalette.SurfaceMuted),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = MinimalPalette.InkPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (isEnabled) R.string.service_active_title else R.string.service_inactive_title
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        when {
                            !isEnabled -> R.string.service_desc_disabled
                            !hasApiKey -> R.string.service_desc_no_key
                            else -> R.string.service_desc_ready
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (isEnabled && !hasApiKey) {
            Button(
                onClick = onNavigateToApiKey,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MinimalPalette.AccentDark,
                    contentColor = MinimalPalette.OnAccent
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.service_btn_add_key),
                    style = MaterialTheme.typography.titleSmall
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.service_btn_open_system_settings),
                    style = MaterialTheme.typography.labelMedium,
                    color = MinimalPalette.InkSecondary
                )
            }
        } else {
            Button(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isEnabled) MinimalPalette.SurfaceMuted else MinimalPalette.AccentDark,
                    contentColor = if (isEnabled) MinimalPalette.InkPrimary else MinimalPalette.OnAccent
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
            ) {
                Text(
                    text = stringResource(
                        if (isEnabled) R.string.service_btn_system_settings else R.string.service_btn_enable_guard
                    ),
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
            if (!isEnabled) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MinimalPalette.SurfaceSubtle,
                    border = BorderStroke(1.dp, MinimalPalette.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = stringResource(R.string.restricted_settings_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MinimalPalette.InkPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.restricted_settings_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MinimalPalette.InkSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onOpenAppDetailsSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MinimalPalette.BorderStrong)
                        ) {
                            Text(
                                text = stringResource(R.string.restricted_settings_btn),
                                style = MaterialTheme.typography.labelMedium,
                                color = MinimalPalette.InkPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = MinimalPalette.InkPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isEnabled && !isOverlayGranted) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MinimalPalette.SurfaceSubtle,
                border = BorderStroke(1.dp, MinimalPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.overlay_permission_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MinimalPalette.InkPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.overlay_permission_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MinimalPalette.InkSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenOverlaySettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MinimalPalette.BorderStrong)
                    ) {
                        Text(
                            text = stringResource(R.string.overlay_permission_btn),
                            style = MaterialTheme.typography.labelMedium,
                            color = MinimalPalette.InkPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = MinimalPalette.InkPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        if (isEnabled && !isNotificationListenerGranted) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MinimalPalette.SurfaceSubtle,
                border = BorderStroke(1.dp, MinimalPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.notification_permission_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MinimalPalette.InkPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.notification_permission_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MinimalPalette.InkSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenNotificationListenerSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MinimalPalette.BorderStrong)
                    ) {
                        Text(
                            text = stringResource(R.string.notification_permission_btn),
                            style = MaterialTheme.typography.labelMedium,
                            color = MinimalPalette.InkPrimary
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = MinimalPalette.InkPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyLimitCard(stats: WatchStats) {
    val isStrictZero = stats.dailyLimitMinutes == 0
    val isExceeded = stats.isLimitExceeded
    val isWindingDown = !isExceeded && stats.progressFraction >= 0.75f
    val progressPercent = (stats.progressFraction * 100).toInt()
    val progressCd = stringResource(R.string.daily_limit_progress_cd, progressPercent)

    val limitLabel = if (isStrictZero) {
        stringResource(R.string.duration_zero_s)
    } else {
        stringResource(R.string.duration_minutes, stats.dailyLimitMinutes)
    }

    val targetRemainingFraction = if (isStrictZero || isExceeded) {
        0f
    } else {
        (1f - stats.progressFraction).coerceIn(0f, 1f)
    }
    // Keep State object instead of delegating so animation frames only invalidate draw phase.
    val animatedRemainingState = animateFloatAsState(
        targetValue = targetRemainingFraction,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "hero_remaining_ring"
    )

    val (statusText, statusBg, statusFg, ringColor) = when {
        isStrictZero -> Quadruple(
            stringResource(R.string.hero_status_strict),
            MinimalPalette.NegativeBg,
            MinimalPalette.NegativeFg,
            MinimalPalette.NegativeFg
        )
        isExceeded -> Quadruple(
            stringResource(R.string.hero_status_paused),
            MinimalPalette.NegativeBg,
            MinimalPalette.NegativeFg,
            MinimalPalette.NegativeFg
        )
        isWindingDown -> Quadruple(
            stringResource(R.string.hero_status_winding_down),
            MinimalPalette.NeutralWarnBg,
            MinimalPalette.NeutralWarnFg,
            MinimalPalette.AccentDark
        )
        else -> Quadruple(
            stringResource(R.string.hero_status_mindful),
            MinimalPalette.PositiveBg,
            MinimalPalette.PositiveFg,
            MinimalPalette.RingActive
        )
    }

    val ringTrackColor = MinimalPalette.RingTrack
    val haloColor = if (isExceeded || isStrictZero) MinimalPalette.NegativeBg else MinimalPalette.AccentSoft

    MinimalCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.hero_title),
                style = MaterialTheme.typography.titleSmall,
                color = MinimalPalette.InkSecondary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            StatusPill(
                text = statusText,
                background = statusBg,
                foreground = statusFg,
                showDot = true
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Prominent calm circular focus timer ring (draw-phase only, zero per-frame allocations)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(216.dp)
                    .semantics {
                        contentDescription = progressCd
                    }
            ) {
                HeroTimerRing(
                    remainingFractionProvider = { animatedRemainingState.value },
                    ringColor = ringColor,
                    ringTrackColor = ringTrackColor,
                    haloColor = haloColor,
                    showPausedRing = isExceeded || isStrictZero,
                    modifier = Modifier.fillMaxSize()
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Text(
                        text = if (isStrictZero || isExceeded) {
                            stringResource(R.string.duration_zero_s)
                        } else {
                            formatDuration(stats.remainingEntertainmentSeconds)
                        },
                        fontSize = 32.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.8).sp,
                        color = if (isStrictZero || isExceeded) MinimalPalette.NegativeFg else MinimalPalette.InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.hero_left_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MinimalPalette.InkSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(
                            R.string.hero_used_of,
                            formatDuration(stats.entertainmentSeconds),
                            limitLabel
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MinimalPalette.InkTertiary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isExceeded || isStrictZero) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.daily_limit_exceeded),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(color = MinimalPalette.Border)
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile(
                    label = stringResource(R.string.stat_education),
                    value = formatDuration(stats.educationSeconds),
                    subtitle = stringResource(R.string.stat_education_unlimited),
                    highlighted = true,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.stat_entertainment),
                    value = formatDuration(stats.entertainmentSeconds),
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = stringResource(R.string.stat_blocked),
                    value = stats.blockedCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun HeroTimerRing(
    remainingFractionProvider: () -> Float,
    ringColor: Color,
    ringTrackColor: Color,
    haloColor: Color,
    showPausedRing: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.drawWithCache {
            val strokePx = 15.dp.toPx()
            val haloStrokePx = 28.dp.toPx()
            val inset = haloStrokePx / 2f
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            val ringStroke = Stroke(width = strokePx, cap = StrokeCap.Round)
            val haloStroke = Stroke(width = haloStrokePx, cap = StrokeCap.Round)
            val haloTint = haloColor.copy(alpha = 0.45f)
            val pausedRingTint = ringColor.copy(alpha = 0.28f)

            onDrawBehind {
                drawArc(
                    color = haloTint,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = haloStroke
                )
                drawArc(
                    color = ringTrackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = ringStroke
                )

                val remaining = remainingFractionProvider()
                if (remaining > 0.005f) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = remaining * 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = ringStroke
                    )
                } else if (showPausedRing) {
                    drawArc(
                        color = pausedRingTint,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = ringStroke
                    )
                }
            }
        }
    )
}

@Composable
private fun FocusDashboardCard(
    stats: WatchStats,
    weeklyStats: List<DailyWatchStatsEntity>
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val regularSeconds = stats.educationSeconds + stats.entertainmentSeconds
    val shortFormSeconds = stats.shortFormSeconds
    val todayTotal = regularSeconds + shortFormSeconds

    val displayDays = remember(expanded, weeklyStats, stats) {
        if (!expanded) {
            emptyList()
        } else if (weeklyStats.isEmpty()) {
            listOf(
                DailyWatchStatsEntity(
                    date = stats.date,
                    educationSeconds = stats.educationSeconds,
                    entertainmentSeconds = stats.entertainmentSeconds,
                    blockedCount = stats.blockedCount,
                    shortFormSeconds = stats.shortFormSeconds
                )
            )
        } else {
            weeklyStats.sortedBy { it.date }
        }
    }
    val maxDaySeconds = remember(displayDays) {
        if (displayDays.isEmpty()) {
            60L
        } else {
            displayDays
                .maxOf { it.educationSeconds + it.entertainmentSeconds + it.shortFormSeconds }
                .coerceAtLeast(60L)
        }
    }

    MinimalCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) { expanded = !expanded },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.focus_dashboard_title),
                style = MaterialTheme.typography.titleMedium,
                color = MinimalPalette.InkPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${formatDuration(regularSeconds)} · ${formatDuration(shortFormSeconds)}",
                style = MaterialTheme.typography.labelMedium,
                color = MinimalPalette.InkSecondary,
                maxLines = 1
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = MinimalPalette.InkSecondary,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing))
        ) {
            Column(modifier = Modifier.padding(top = 12.dp)) {
                HorizontalDivider(color = MinimalPalette.Border)
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.focus_dashboard_today),
                    style = MaterialTheme.typography.labelMedium,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))

                val regularProgress = if (todayTotal <= 0L) {
                    0f
                } else {
                    (regularSeconds.toFloat() / todayTotal.toFloat()).coerceIn(0f, 1f)
                }
                DashboardMetricBar(
                    label = stringResource(R.string.focus_dashboard_regular),
                    value = formatDuration(regularSeconds),
                    progress = regularProgress,
                    barColor = MinimalPalette.RingActive
                )

                Spacer(modifier = Modifier.height(10.dp))

                val shortFormLimitLabel = if (stats.shortFormDailyLimitMinutes > 0) {
                    " / ${stringResource(R.string.duration_minutes, stats.shortFormDailyLimitMinutes)}"
                } else {
                    ""
                }
                val shortFormProgress = if (stats.shortFormDailyLimitMinutes > 0) {
                    stats.shortFormProgressFraction
                } else if (shortFormSeconds > 0L) {
                    1f
                } else {
                    0f
                }
                DashboardMetricBar(
                    label = stringResource(R.string.focus_dashboard_short_form),
                    value = "${formatDuration(shortFormSeconds)}$shortFormLimitLabel",
                    progress = shortFormProgress,
                    barColor = if (stats.isShortFormLimitExceeded && shortFormSeconds > 0L) {
                        MinimalPalette.NegativeFg
                    } else {
                        MinimalPalette.NeutralWarnFg
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.focus_dashboard_blocks),
                        style = MaterialTheme.typography.bodySmall,
                        color = MinimalPalette.InkSecondary
                    )
                    Text(
                        text = stats.blockedCount.toString(),
                        style = MaterialTheme.typography.titleSmall,
                        color = MinimalPalette.InkPrimary
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MinimalPalette.Border)
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.focus_dashboard_last_7_days),
                    style = MaterialTheme.typography.labelMedium,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    displayDays.forEach { day ->
                        val dayRegular = (day.educationSeconds + day.entertainmentSeconds).coerceAtLeast(0L)
                        val dayShort = day.shortFormSeconds.coerceAtLeast(0L)
                        val dayTotal = dayRegular + dayShort
                        val regularFraction = (dayRegular.toFloat() / maxDaySeconds.toFloat()).coerceIn(0f, 1f)
                        val shortFraction = (dayShort.toFloat() / maxDaySeconds.toFloat()).coerceIn(0f, 1f)
                        val emptyFraction = (1f - regularFraction - shortFraction).coerceAtLeast(0f)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = day.date.takeLast(5),
                                style = MaterialTheme.typography.labelSmall,
                                color = MinimalPalette.InkSecondary,
                                modifier = Modifier.width(42.dp),
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MinimalPalette.SurfaceMuted)
                            ) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    if (regularFraction > 0.005f) {
                                        Box(
                                            modifier = Modifier
                                                .weight(regularFraction)
                                                .fillMaxSize()
                                                .background(MinimalPalette.RingActive)
                                        )
                                    }
                                    if (shortFraction > 0.005f) {
                                        Box(
                                            modifier = Modifier
                                                .weight(shortFraction)
                                                .fillMaxSize()
                                                .background(MinimalPalette.NeutralWarnFg)
                                        )
                                    }
                                    if (emptyFraction > 0.005f) {
                                        Spacer(modifier = Modifier.weight(emptyFraction))
                                    }
                                }
                            }
                            Text(
                                text = formatDuration(dayTotal),
                                style = MaterialTheme.typography.labelSmall,
                                color = MinimalPalette.InkPrimary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(56.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardMetricBar(
    label: String,
    value: String,
    progress: Float,
    barColor: Color
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MinimalPalette.InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = MinimalPalette.InkPrimary,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = barColor,
            trackColor = MinimalPalette.SurfaceMuted,
            strokeCap = StrokeCap.Round
        )
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    highlighted: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) MinimalPalette.PositiveBg else MinimalPalette.SurfaceSubtle,
        border = BorderStroke(
            1.dp,
            if (highlighted) MinimalPalette.PositiveFg.copy(alpha = 0.22f) else MinimalPalette.Border
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = if (highlighted) MinimalPalette.PositiveFg else MinimalPalette.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) MinimalPalette.PositiveFg.copy(alpha = 0.85f) else MinimalPalette.InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = MinimalPalette.PositiveFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatchLogCard(
    item: WatchLogItem,
    onWhitelist: (String) -> Unit,
    onBlacklist: (String) -> Unit
) {
    val (badgeLabel, badgeBg, badgeFg) = when {
        !item.allowed -> Triple(
            stringResource(R.string.badge_blocked),
            MinimalPalette.NegativeBg,
            MinimalPalette.NegativeFg
        )
        item.category == ContentCategory.EDUCATION -> Triple(
            stringResource(R.string.badge_education),
            MinimalPalette.PositiveBg,
            MinimalPalette.PositiveFg
        )
        item.category == ContentCategory.SHORTS -> Triple(
            stringResource(R.string.badge_shorts),
            MinimalPalette.NeutralWarnBg,
            MinimalPalette.NeutralWarnFg
        )
        else -> Triple(
            stringResource(R.string.badge_entertainment),
            MinimalPalette.SurfaceMuted,
            MinimalPalette.InkSecondary
        )
    }

    val formattedTime = remember(item.timestampMs) { formatTime(item.timestampMs) }

    MinimalCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(text = badgeLabel, background = badgeBg, foreground = badgeFg)
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.labelSmall,
                color = MinimalPalette.InkTertiary
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            color = MinimalPalette.InkPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (item.channel.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.channel,
                style = MaterialTheme.typography.bodySmall,
                color = MinimalPalette.InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(
                if (item.allowed) {
                    R.string.moderation_passed
                } else {
                    R.string.moderation_failed
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = if (item.allowed) MinimalPalette.PositiveFg else MinimalPalette.NegativeFg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (item.channel.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallActionChip(
                    label = stringResource(R.string.chip_whitelist),
                    icon = Icons.Outlined.CheckCircle,
                    onClick = { onWhitelist(item.channel) }
                )
                SmallActionChip(
                    label = stringResource(R.string.chip_blacklist),
                    icon = Icons.Outlined.Block,
                    onClick = { onBlacklist(item.channel) }
                )
            }
        }
    }
}

@Composable
private fun RulesTab(
    listState: LazyListState,
    blockShorts: Boolean,
    rules: List<ChannelRule>,
    onToggleBlockShorts: (Boolean) -> Unit,
    onAddRule: (String, RuleType, () -> Unit) -> Unit,
    onRemoveRule: (ChannelRule) -> Unit
) {
    var channelInput by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val hasInput = channelInput.isNotBlank()

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "shorts_toggle", contentType = "shorts_toggle") {
            MinimalCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .toggleable(
                            value = blockShorts,
                            role = Role.Switch,
                            onValueChange = onToggleBlockShorts
                        )
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.rules_shorts_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MinimalPalette.InkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.rules_shorts_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MinimalPalette.InkSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = blockShorts,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MinimalPalette.OnAccent,
                            checkedTrackColor = MinimalPalette.AccentDark,
                            uncheckedThumbColor = MinimalPalette.Surface,
                            uncheckedTrackColor = MinimalPalette.BorderStrong,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
            }
        }

        item {
            MinimalCard {
                Text(
                    text = stringResource(R.string.rules_channels_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.rules_channels_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = channelInput,
                    onValueChange = { channelInput = it },
                    placeholder = { Text(stringResource(R.string.rules_channel_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    shape = RoundedCornerShape(12.dp),
                    colors = minimalTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus()
                            val toAdd = channelInput
                            onAddRule(toAdd, RuleType.WHITELIST) { channelInput = "" }
                        },
                        enabled = hasInput,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (hasInput) MinimalPalette.BorderStrong else MinimalPalette.Border
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.rules_btn_whitelist),
                            color = if (hasInput) MinimalPalette.InkPrimary else MinimalPalette.InkTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            val toAdd = channelInput
                            onAddRule(toAdd, RuleType.BLACKLIST) { channelInput = "" }
                        },
                        enabled = hasInput,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MinimalPalette.AccentDark,
                            contentColor = MinimalPalette.OnAccent,
                            disabledContainerColor = MinimalPalette.SurfaceMuted,
                            disabledContentColor = MinimalPalette.InkTertiary
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.rules_btn_blacklist),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (rules.isEmpty()) {
            item {
                MinimalCard {
                    Text(
                        text = stringResource(R.string.rules_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MinimalPalette.InkSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    )
                }
            }
        } else {
            items(
                items = rules,
                key = { it.channelNormalized },
                contentType = { "channel_rule" }
            ) { rule ->
                MinimalCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rule.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MinimalPalette.InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val isWhitelist = rule.ruleType == RuleType.WHITELIST
                            StatusPill(
                                text = stringResource(
                                    if (isWhitelist) R.string.rules_pill_whitelist else R.string.rules_pill_blacklist
                                ),
                                background = if (isWhitelist) MinimalPalette.PositiveBg else MinimalPalette.NegativeBg,
                                foreground = if (isWhitelist) MinimalPalette.PositiveFg else MinimalPalette.NegativeFg
                            )
                        }
                        IconButton(onClick = { onRemoveRule(rule) }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.action_delete_rule),
                                tint = MinimalPalette.InkSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InstantOfflineBoostCard(
    downloadState: ModelDownloadState,
    onDownloadClick: () -> Unit
) {
    MinimalCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Bolt,
                contentDescription = null,
                tint = MinimalPalette.AccentDark,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.local_ml_boost_title),
                style = MaterialTheme.typography.titleMedium,
                color = MinimalPalette.InkPrimary
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.local_ml_boost_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MinimalPalette.InkSecondary
        )
        Spacer(modifier = Modifier.height(12.dp))
        LocalMlDownloadControls(
            isModelAvailable = false,
            downloadState = downloadState,
            onDownloadAll = onDownloadClick,
            onUpdateWeights = onDownloadClick,
            downloadLabelRes = R.string.local_ml_boost_cta
        )
    }
}

@Composable
private fun LocalMlDownloadControls(
    isModelAvailable: Boolean,
    downloadState: ModelDownloadState,
    onDownloadAll: () -> Unit,
    onUpdateWeights: () -> Unit,
    @androidx.annotation.StringRes downloadLabelRes: Int = R.string.settings_local_ml_download_btn
) {
    when (downloadState) {
        is ModelDownloadState.Downloading -> {
            LinearProgressIndicator(
                progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = MinimalPalette.AccentDark,
                trackColor = MinimalPalette.BorderStrong
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(
                    R.string.local_ml_downloading_progress,
                    downloadState.progressPercent,
                    downloadState.downloadedMb,
                    downloadState.totalMb
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MinimalPalette.InkSecondary
            )
        }
        is ModelDownloadState.Error -> {
            Text(
                text = stringResource(R.string.local_ml_download_error, downloadState.message),
                style = MaterialTheme.typography.bodySmall,
                color = MinimalPalette.NegativeFg
            )
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = if (isModelAvailable) onUpdateWeights else onDownloadAll,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MinimalPalette.AccentDark,
                    contentColor = MinimalPalette.OnAccent
                )
            ) {
                Text(stringResource(R.string.local_ml_retry_btn))
            }
        }
        else -> {
            if (!isModelAvailable) {
                Button(
                    onClick = onDownloadAll,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MinimalPalette.AccentDark,
                        contentColor = MinimalPalette.OnAccent
                    )
                ) {
                    Text(stringResource(downloadLabelRes))
                }
            } else {
                OutlinedButton(
                    onClick = onUpdateWeights,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MinimalPalette.BorderStrong)
                ) {
                    Text(
                        text = stringResource(R.string.settings_local_ml_update_weights_btn),
                        color = MinimalPalette.InkPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    listState: LazyListState,
    state: MainUiState,
    downloadState: ModelDownloadState,
    onRequirePin: (() -> Unit) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectAiProvider: (AiProvider) -> Unit,
    onSaveCustomModel: (AiProvider, String) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onToggleLocalMl: (Boolean) -> Unit,
    onDownloadLocalMl: () -> Unit,
    onUpdateLocalMlWeights: () -> Unit,
    onRequestClearApiKey: (() -> Unit) -> Unit,
    onSelectLimit: (Int) -> Unit,
    onSelectShortFormLimit: (Int) -> Unit,
    onToggleAllowTikTokDmVideos: (Boolean) -> Unit,
    onExportCacheCsv: () -> Unit,
    onSavePin: (String) -> Unit,
    onClearPin: () -> Unit,
    onRequestClearCache: () -> Unit,
    onRequestClearLog: () -> Unit
) {
    var apiKeyInput by rememberSaveable(state.settings.aiProvider, state.settings.apiKey) {
        mutableStateOf(state.settings.apiKey)
    }
    var customModelInput by rememberSaveable(
        state.settings.aiProvider,
        state.settings.activeCustomModel()
    ) {
        mutableStateOf(state.settings.activeCustomModel())
    }
    var showApiKey by remember(state.settings.aiProvider) { mutableStateOf(false) }
    var pinInput by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val activeLanguageTag = remember(state.settings.languageTag) {
        val fromAppCompat = AppCompatDelegate.getApplicationLocales()
            .toLanguageTags()
            .substringBefore(',')
            .substringBefore('-')
            .lowercase(Locale.ROOT)
        val raw = state.settings.languageTag.ifBlank { fromAppCompat }.ifBlank {
            Locale.getDefault().language.lowercase(Locale.ROOT)
        }
        AppLanguage.fromTag(raw)?.tag ?: AppLanguage.EN.tag
    }

    LaunchedEffect(state.settings.isPinEnabled) {
        if (state.settings.isPinEnabled) {
            showApiKey = false
        }
    }

    val canSaveKey = apiKeyInput.trim().isNotEmpty() && apiKeyInput.trim() != state.settings.apiKey
    val canClearKey = state.settings.hasApiKey || apiKeyInput.isNotEmpty()

    var limitsExpanded by rememberSaveable { mutableStateOf(true) }
    var aiExpanded by rememberSaveable { mutableStateOf(false) }
    var securityExpanded by rememberSaveable { mutableStateOf(false) }
    var appearanceExpanded by rememberSaveable { mutableStateOf(false) }
    var dataExpanded by rememberSaveable { mutableStateOf(false) }

    val dailyLimitSummary = if (state.settings.dailyLimitMinutes == 0) {
        stringResource(R.string.duration_zero_s)
    } else {
        stringResource(R.string.duration_minutes, state.settings.dailyLimitMinutes)
    }
    val shortFormSummary = if (state.settings.shortFormDailyLimitMinutes == 0) {
        stringResource(R.string.short_form_zero_min)
    } else {
        stringResource(R.string.duration_minutes, state.settings.shortFormDailyLimitMinutes)
    }
    val aiSummary = state.settings.aiProvider.displayName + if (state.isLocalMlModelAvailable) " · ML" else ""
    val securitySummary = stringResource(
        if (state.settings.isPinEnabled) R.string.status_enabled else R.string.status_disabled
    )
    val appearanceSummary = AppLanguage.fromTag(activeLanguageTag)?.nativeLabel ?: activeLanguageTag
    val dataSummary = pluralStringResource(
        R.plurals.cached_video_count,
        state.cacheCount,
        state.cacheCount
    )

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ExpandableSettingsSection(
                title = stringResource(R.string.settings_section_limits),
                summary = stringResource(
                    R.string.settings_section_limits_summary,
                    dailyLimitSummary,
                    shortFormSummary
                ),
                icon = Icons.Outlined.Schedule,
                expanded = limitsExpanded,
                onToggle = { limitsExpanded = !limitsExpanded }
            ) {
                var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
                val lockedUntilMs = state.settings.limitLockedUntilMs
                LaunchedEffect(lockedUntilMs) {
                    nowMs = System.currentTimeMillis()
                    while (nowMs < lockedUntilMs) {
                        kotlinx.coroutines.delay(30_000L)
                        nowMs = System.currentTimeMillis()
                    }
                }
                val remainingLockMs = (lockedUntilMs - nowMs).coerceAtLeast(0L)
                val isLimitLocked = remainingLockMs > 0L

                Text(
                    text = stringResource(R.string.settings_limit_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_limit_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LIMIT_OPTIONS.forEach { minutes ->
                        val selected = state.settings.dailyLimitMinutes == minutes
                        val bgColor = when {
                            selected && isLimitLocked -> MinimalPalette.AccentDark.copy(alpha = 0.5f)
                            selected -> MinimalPalette.AccentDark
                            isLimitLocked -> MinimalPalette.SurfaceSubtle
                            else -> MinimalPalette.SurfaceMuted
                        }
                        val fgColor = when {
                            selected -> MinimalPalette.OnAccent
                            isLimitLocked -> MinimalPalette.InkTertiary
                            else -> MinimalPalette.InkPrimary
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = bgColor,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .selectable(
                                    selected = selected,
                                    enabled = !isLimitLocked,
                                    role = Role.RadioButton,
                                    onClick = { onSelectLimit(minutes) }
                                )
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = if (minutes == 0) {
                                        stringResource(R.string.duration_zero_s)
                                    } else {
                                        stringResource(R.string.duration_minutes, minutes)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = fgColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (isLimitLocked) {
                    val remainingSeconds = ((remainingLockMs + 59_999L) / 60_000L) * 60L
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MinimalPalette.InkSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.settings_limit_locked_until,
                                formatDuration(remainingSeconds)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MinimalPalette.InkSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MinimalPalette.Border)
                Spacer(modifier = Modifier.height(16.dp))

                ShortFormLimitCard(
                    currentLimitMinutes = state.settings.shortFormDailyLimitMinutes,
                    lockedUntilMs = state.settings.shortFormLimitLockedUntilMs,
                    allowTikTokDmVideos = state.settings.allowTikTokDmVideos,
                    onSelectLimit = onSelectShortFormLimit,
                    onToggleAllowTikTokDmVideos = onToggleAllowTikTokDmVideos,
                    embedded = true
                )
            }
        }

        item {
            ExpandableSettingsSection(
                title = stringResource(R.string.settings_section_ai),
                summary = aiSummary,
                icon = Icons.Outlined.Key,
                expanded = aiExpanded,
                onToggle = { aiExpanded = !aiExpanded }
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.settings_api_key_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_api_key_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.settings_ai_provider_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiProvider.entries.forEach { provider ->
                        val selected = provider == state.settings.aiProvider
                        val hasSavedKey = !state.settings.apiKeys[provider].isNullOrBlank()
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MinimalPalette.AccentDark else MinimalPalette.SurfaceMuted,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MinimalPalette.AccentDark else MinimalPalette.Border
                            ),
                            modifier = Modifier.clickable {
                                focusManager.clearFocus()
                                onSelectAiProvider(provider)
                            }
                        ) {
                            Text(
                                text = if (hasSavedKey && !selected) "${provider.displayName} •" else provider.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MinimalPalette.OnAccent else MinimalPalette.InkPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    placeholder = {
                        Text(
                            stringResource(
                                R.string.settings_api_key_placeholder_provider,
                                state.settings.aiProvider.displayName
                            )
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            if (canSaveKey) onSaveApiKey(apiKeyInput)
                        }
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (showApiKey) {
                                    showApiKey = false
                                } else {
                                    onRequirePin { showApiKey = true }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = stringResource(
                                    if (showApiKey) R.string.action_hide_key else R.string.action_show_key
                                ),
                                tint = MinimalPalette.InkSecondary
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = minimalTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus()
                            if (state.settings.hasApiKey) {
                                onRequestClearApiKey { apiKeyInput = "" }
                            } else {
                                apiKeyInput = ""
                            }
                        },
                        enabled = canClearKey,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (canClearKey) MinimalPalette.BorderStrong else MinimalPalette.Border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_clear),
                            color = if (canClearKey) MinimalPalette.InkPrimary else MinimalPalette.InkTertiary
                        )
                    }
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onSaveApiKey(apiKeyInput)
                        },
                        enabled = canSaveKey,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MinimalPalette.AccentDark,
                            contentColor = MinimalPalette.OnAccent,
                            disabledContainerColor = MinimalPalette.SurfaceMuted,
                            disabledContentColor = MinimalPalette.InkTertiary
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.settings_custom_model_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))

                val canSaveModel = customModelInput.trim() != state.settings.activeCustomModel()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customModelInput,
                        onValueChange = { customModelInput = it },
                        placeholder = {
                            Text(
                                stringResource(
                                    R.string.settings_custom_model_placeholder,
                                    state.settings.aiProvider.defaultModel
                                )
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                if (canSaveModel) onSaveCustomModel(state.settings.aiProvider, customModelInput)
                            }
                        ),
                        shape = RoundedCornerShape(12.dp),
                        colors = minimalTextFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onSaveCustomModel(state.settings.aiProvider, customModelInput)
                        },
                        enabled = canSaveModel,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MinimalPalette.AccentDark,
                            contentColor = MinimalPalette.OnAccent,
                            disabledContainerColor = MinimalPalette.SurfaceMuted,
                            disabledContentColor = MinimalPalette.InkTertiary
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        modifier = Modifier.heightIn(min = 52.dp)
                    ) {
                        Text(stringResource(R.string.action_save))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MinimalPalette.Border)
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .toggleable(
                            value = state.settings.useLocalMlClassifier,
                            role = Role.Switch,
                            onValueChange = onToggleLocalMl
                        )
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_local_ml_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MinimalPalette.InkPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.settings_local_ml_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MinimalPalette.InkSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = state.settings.useLocalMlClassifier,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MinimalPalette.OnAccent,
                            checkedTrackColor = MinimalPalette.AccentDark,
                            uncheckedThumbColor = MinimalPalette.Surface,
                            uncheckedTrackColor = MinimalPalette.BorderStrong,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                StatusPill(
                    text = stringResource(
                        if (state.isLocalMlModelAvailable) {
                            R.string.settings_local_ml_model_ready
                        } else {
                            R.string.settings_local_ml_model_missing
                        }
                    ),
                    background = if (state.isLocalMlModelAvailable) {
                        MinimalPalette.PositiveBg
                    } else {
                        MinimalPalette.NeutralWarnBg
                    },
                    foreground = if (state.isLocalMlModelAvailable) {
                        MinimalPalette.PositiveFg
                    } else {
                        MinimalPalette.NeutralWarnFg
                    },
                    showDot = true
                )

                Spacer(modifier = Modifier.height(10.dp))

                LocalMlDownloadControls(
                    isModelAvailable = state.isLocalMlModelAvailable,
                    downloadState = downloadState,
                    onDownloadAll = onDownloadLocalMl,
                    onUpdateWeights = onUpdateLocalMlWeights
                )
                }
            }
        }

        item {
            ExpandableSettingsSection(
                title = stringResource(R.string.settings_section_security),
                summary = securitySummary,
                icon = Icons.Outlined.Lock,
                expanded = securityExpanded,
                onToggle = { securityExpanded = !securityExpanded }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_pin_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MinimalPalette.InkPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatusPill(
                        text = securitySummary,
                        background = if (state.settings.isPinEnabled) MinimalPalette.PositiveBg else MinimalPalette.SurfaceMuted,
                        foreground = if (state.settings.isPinEnabled) MinimalPalette.PositiveFg else MinimalPalette.InkSecondary
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.settings_pin_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (state.settings.isPinEnabled) {
                    OutlinedButton(
                        onClick = onClearPin,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MinimalPalette.BorderStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_pin_disable),
                            color = MinimalPalette.InkPrimary
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { pinInput = it },
                            placeholder = { Text(stringResource(R.string.settings_pin_placeholder)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    if (pinInput.trim().length >= 8) {
                                        onSavePin(pinInput.trim())
                                        pinInput = ""
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = minimalTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                onSavePin(pinInput.trim())
                                pinInput = ""
                            },
                            enabled = pinInput.trim().length >= 8,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MinimalPalette.AccentDark,
                                contentColor = MinimalPalette.OnAccent,
                                disabledContainerColor = MinimalPalette.SurfaceMuted,
                                disabledContentColor = MinimalPalette.InkTertiary
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            modifier = Modifier.heightIn(min = 52.dp)
                        ) {
                            Text(stringResource(R.string.action_set))
                        }
                    }
                }
            }
        }

        item {
            ExpandableSettingsSection(
                title = stringResource(R.string.appearance_section_title),
                summary = appearanceSummary,
                icon = Icons.Outlined.Palette,
                expanded = appearanceExpanded,
                onToggle = { appearanceExpanded = !appearanceExpanded }
            ) {
                AppearanceAndLanguageCard(
                    selectedLanguageTag = activeLanguageTag,
                    selectedThemeMode = state.settings.themeMode,
                    onSelectLanguage = onSelectLanguage,
                    onSelectThemeMode = onSelectThemeMode,
                    embedded = true
                )
            }
        }

        item {
            ExpandableSettingsSection(
                title = stringResource(R.string.settings_section_data),
                summary = dataSummary,
                icon = Icons.Outlined.Storage,
                expanded = dataExpanded,
                onToggle = { dataExpanded = !dataExpanded }
            ) {
                Text(
                    text = stringResource(
                        R.string.settings_data_desc,
                        dataSummary
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRequestClearCache,
                        enabled = state.cacheCount > 0,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (state.cacheCount > 0) MinimalPalette.BorderStrong else MinimalPalette.Border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_btn_clear_cache),
                            color = if (state.cacheCount > 0) MinimalPalette.InkPrimary else MinimalPalette.InkTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onRequestClearLog,
                        enabled = state.recentLogs.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (state.recentLogs.isNotEmpty()) MinimalPalette.BorderStrong else MinimalPalette.Border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_btn_clear_history),
                            color = if (state.recentLogs.isNotEmpty()) MinimalPalette.InkPrimary else MinimalPalette.InkTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onExportCacheCsv,
                    enabled = state.cacheCount > 0,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (state.cacheCount > 0) MinimalPalette.BorderStrong else MinimalPalette.Border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FileDownload,
                        contentDescription = null,
                        tint = if (state.cacheCount > 0) MinimalPalette.InkPrimary else MinimalPalette.InkTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_export_csv_btn),
                        color = if (state.cacheCount > 0) MinimalPalette.InkPrimary else MinimalPalette.InkTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandableSettingsSection(
    title: String,
    summary: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    MinimalCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MinimalPalette.SurfaceMuted),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MinimalPalette.InkPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!expanded && summary.isNotBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MinimalPalette.InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = MinimalPalette.InkSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing))
        ) {
            Column(modifier = Modifier.padding(top = 14.dp)) {
                HorizontalDivider(color = MinimalPalette.Border)
                Spacer(modifier = Modifier.height(14.dp))
                content()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortFormLimitCard(
    currentLimitMinutes: Int,
    lockedUntilMs: Long,
    allowTikTokDmVideos: Boolean,
    onSelectLimit: (Int) -> Unit,
    onToggleAllowTikTokDmVideos: (Boolean) -> Unit,
    embedded: Boolean = false
) {
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lockedUntilMs) {
        nowMs = System.currentTimeMillis()
        while (nowMs < lockedUntilMs) {
            kotlinx.coroutines.delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    val remainingLockMs = (lockedUntilMs - nowMs).coerceAtLeast(0L)
    val isLocked = remainingLockMs > 0L

    val body: @Composable () -> Unit = {
        Text(
            text = stringResource(R.string.settings_short_form_limit_title),
            style = if (embedded) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            color = MinimalPalette.InkPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_short_form_limit_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MinimalPalette.InkSecondary
        )
        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppSettings.SHORT_FORM_LIMIT_OPTIONS.forEach { minutes ->
                val selected = currentLimitMinutes == minutes
                val bgColor = when {
                    selected && isLocked -> MinimalPalette.AccentDark.copy(alpha = 0.5f)
                    selected -> MinimalPalette.AccentDark
                    isLocked -> MinimalPalette.SurfaceSubtle
                    else -> MinimalPalette.SurfaceMuted
                }
                val fgColor = when {
                    selected -> MinimalPalette.OnAccent
                    isLocked -> MinimalPalette.InkTertiary
                    else -> MinimalPalette.InkPrimary
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = bgColor,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .selectable(
                            selected = selected,
                            enabled = !isLocked,
                            role = Role.RadioButton,
                            onClick = { onSelectLimit(minutes) }
                        )
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (minutes == 0) {
                                stringResource(R.string.short_form_zero_min)
                            } else {
                                stringResource(R.string.duration_minutes, minutes)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (isLocked) {
            val remainingSeconds = ((remainingLockMs + 59_999L) / 60_000L) * 60L
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = MinimalPalette.InkSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(
                        R.string.settings_short_form_limit_locked_until,
                        formatDuration(remainingSeconds)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MinimalPalette.Border)
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_tiktok_dm_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.settings_tiktok_dm_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
            }
            Switch(
                checked = allowTikTokDmVideos,
                onCheckedChange = onToggleAllowTikTokDmVideos
            )
        }
    }

    if (embedded) {
        Column(modifier = Modifier.fillMaxWidth()) { body() }
    } else {
        MinimalCard { body() }
    }
}

@Composable
private fun AppearanceAndLanguageCard(
    selectedLanguageTag: String,
    selectedThemeMode: AppThemeMode,
    onSelectLanguage: (String) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    embedded: Boolean = false
) {
    val body: @Composable () -> Unit = {
        if (!embedded) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = MinimalPalette.InkPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.appearance_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        Text(
            text = stringResource(R.string.appearance_language_label),
            style = MaterialTheme.typography.bodySmall,
            color = MinimalPalette.InkSecondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        SegmentedOptionRow(
            options = AppLanguage.entries.map { it.tag to it.nativeLabel },
            selectedKey = selectedLanguageTag,
            onSelect = onSelectLanguage
        )

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.appearance_theme_label),
            style = MaterialTheme.typography.bodySmall,
            color = MinimalPalette.InkSecondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        SegmentedOptionRow(
            options = listOf(
                AppThemeMode.SYSTEM.name to stringResource(R.string.theme_system),
                AppThemeMode.LIGHT.name to stringResource(R.string.theme_light),
                AppThemeMode.DARK.name to stringResource(R.string.theme_dark)
            ),
            selectedKey = selectedThemeMode.name,
            onSelect = { key -> onSelectThemeMode(AppThemeMode.fromRaw(key)) }
        )
    }

    if (embedded) {
        Column(modifier = Modifier.fillMaxWidth()) { body() }
    } else {
        MinimalCard { body() }
    }
}

@Composable
private fun SegmentedOptionRow(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MinimalPalette.SurfaceMuted,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (key, label) ->
                val selected = key == selectedKey
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) MinimalPalette.Surface else Color.Transparent,
                    shadowElevation = if (selected) 1.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelect(key) }
                        )
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MinimalPalette.InkPrimary else MinimalPalette.InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MinimalPalette.Surface,
        border = BorderStroke(1.dp, MinimalPalette.Border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            content()
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    background: Color,
    foreground: Color,
    showDot: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = background
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(foreground)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MinimalPalette.SurfaceSubtle,
        border = BorderStroke(1.dp, MinimalPalette.Border),
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MinimalPalette.InkSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MinimalPalette.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PinVerificationDialog(
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pin by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            pin = ""
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MinimalPalette.Surface,
        title = {
            Text(
                text = stringResource(R.string.dialog_pin_title),
                style = MaterialTheme.typography.titleMedium,
                color = MinimalPalette.InkPrimary
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.dialog_pin_msg),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    placeholder = { Text(stringResource(R.string.settings_pin_placeholder)) },
                    singleLine = true,
                    isError = errorMessage != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (pin.isNotBlank()) onConfirm(pin) }
                    ),
                    shape = RoundedCornerShape(12.dp),
                    colors = minimalTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MinimalPalette.NegativeFg
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(pin) },
                enabled = pin.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MinimalPalette.AccentDark,
                    contentColor = MinimalPalette.OnAccent
                )
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    color = MinimalPalette.InkSecondary
                )
            }
        }
    )
}

@Composable
private fun minimalTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MinimalPalette.AccentDark,
    unfocusedBorderColor = MinimalPalette.Border,
    focusedContainerColor = MinimalPalette.SurfaceSubtle,
    unfocusedContainerColor = MinimalPalette.SurfaceSubtle,
    cursorColor = MinimalPalette.AccentDark,
    focusedTextColor = MinimalPalette.InkPrimary,
    unfocusedTextColor = MinimalPalette.InkPrimary
)

@Composable
private fun formatDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    return when {
        hours > 0L -> stringResource(R.string.duration_hours_minutes, hours, minutes)
        minutes > 0L -> stringResource(R.string.duration_minutes, minutes)
        else -> stringResource(R.string.duration_seconds, safe)
    }
}

private fun formatTime(timestampMs: Long): String =
    TIME_FORMATTER.format(Instant.ofEpochMilli(timestampMs))
