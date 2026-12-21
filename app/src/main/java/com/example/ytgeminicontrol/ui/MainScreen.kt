package com.example.ytgeminicontrol.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ytgeminicontrol.R
import com.example.ytgeminicontrol.domain.model.ChannelRule
import com.example.ytgeminicontrol.domain.model.ContentCategory
import com.example.ytgeminicontrol.domain.model.RuleType
import com.example.ytgeminicontrol.domain.model.WatchLogItem
import com.example.ytgeminicontrol.domain.model.WatchStats
import com.example.ytgeminicontrol.ui.theme.MinimalPalette
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val LIMIT_OPTIONS = listOf(60, 75, 90, 105, 120)
private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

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
    onOpenAccessibilitySettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var pendingProtectedAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var confirmationDialog by remember { mutableStateOf<ConfirmationDialogData?>(null) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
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
                    state = state,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onNavigateToSettings = { selectedTabIndex = MainTab.SETTINGS.ordinal },
                    onQuickWhitelist = { channel ->
                        runProtected { viewModel.addChannelRule(channel, RuleType.WHITELIST) }
                    },
                    onQuickBlacklist = { channel ->
                        viewModel.addChannelRule(channel, RuleType.BLACKLIST)
                    }
                )

                MainTab.RULES -> RulesTab(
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
                    state = state,
                    onSaveApiKey = { newKey ->
                        if (state.settings.hasApiKey && newKey.trim() != state.settings.apiKey) {
                            runProtected { viewModel.saveApiKey(newKey) }
                        } else {
                            viewModel.saveApiKey(newKey)
                        }
                    },
                    onRequestClearApiKey = { onCleared ->
                        confirmationDialog = ConfirmationDialogData(
                            title = "Очистити API-ключ?",
                            message = "Без ключа нові відео не зможуть аналізуватися через Gemini AI.",
                            confirmLabel = "Очистити",
                            onConfirm = {
                                runProtected {
                                    viewModel.saveApiKey("")
                                    onCleared()
                                }
                            }
                        )
                    },
                    onSelectLimit = { minutes ->
                        if (minutes > state.settings.dailyLimitMinutes) {
                            runProtected { viewModel.updateDailyLimitMinutes(minutes) }
                        } else {
                            viewModel.updateDailyLimitMinutes(minutes)
                        }
                    },
                    onSavePin = { viewModel.savePin(it) },
                    onClearPin = { runProtected { viewModel.clearPin() } },
                    onRequestClearCache = {
                        confirmationDialog = ConfirmationDialogData(
                            title = "Очистити збережені результати?",
                            message = "Повторно переглянуті відео доведеться класифікувати заново.",
                            confirmLabel = "Очистити",
                            onConfirm = { viewModel.clearCache() }
                        )
                    },
                    onRequestClearLog = {
                        confirmationDialog = ConfirmationDialogData(
                            title = "Очистити історію перевірок?",
                            message = "Усі записи з журналу останніх перевірок будуть видалені.",
                            confirmLabel = "Очистити",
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
                        contentColor = Color.White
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
                        pinError = "Невірний PIN-код"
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
        shape = RoundedCornerShape(14.dp),
        color = MinimalPalette.SurfaceMuted,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = index == selectedIndex
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MinimalPalette.Surface else Color.Transparent,
                    shadowElevation = if (selected) 1.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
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
    state: MainUiState,
    onOpenAccessibilitySettings: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onQuickWhitelist: (String) -> Unit,
    onQuickBlacklist: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ServiceStatusCard(
                isEnabled = state.isServiceEnabled,
                hasApiKey = state.settings.hasApiKey,
                onOpenSettings = onOpenAccessibilitySettings,
                onNavigateToApiKey = onNavigateToSettings
            )
        }

        item {
            DailyLimitCard(stats = state.todayStats)
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Останні перевірки",
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
                Text(
                    text = formatLogCount(state.recentLogs.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkTertiary
                )
            }
        }

        if (state.isLoading) {
            item {
                MinimalCard {
                    Text(
                        text = "Завантаження даних...",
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
                            text = "Історія поки порожня",
                            style = MaterialTheme.typography.titleSmall,
                            color = MinimalPalette.InkPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Відкрийте відео в YouTube після активації захисту — тут з'явиться історія перевірок.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MinimalPalette.InkSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(state.recentLogs, key = { it.id }) { item ->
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
    onOpenSettings: () -> Unit,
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
                    text = if (isEnabled) "Служба контролю активна" else "Потрібен дозвіл системи",
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        !isEnabled -> "Увімкніть FocusTube у системних налаштуваннях спеціальних можливостей."
                        !hasApiKey -> "Захист активний, але для розумної перевірки відео додайте ключ Gemini."
                        else -> "YouTube автоматично контролюється з миттєвою локальною перевіркою."
                    },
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
                    contentColor = Color.White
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
                    text = "Додати API-ключ",
                    style = MaterialTheme.typography.titleSmall
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Відкрити системні налаштування",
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
                    contentColor = if (isEnabled) MinimalPalette.InkPrimary else Color.White
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
            ) {
                Text(
                    text = if (isEnabled) "Системні налаштування" else "Увімкнути захист",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun DailyLimitCard(stats: WatchStats) {
    val progressPercent = (stats.progressFraction * 100).toInt()

    MinimalCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Денний ліміт розваг",
                style = MaterialTheme.typography.titleMedium,
                color = MinimalPalette.InkPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${formatDuration(stats.entertainmentSeconds)} / ${stats.dailyLimitMinutes} хв",
                style = MaterialTheme.typography.titleSmall,
                color = if (stats.isLimitExceeded) MinimalPalette.NegativeFg else MinimalPalette.InkSecondary
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        LinearProgressIndicator(
            progress = { stats.progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .semantics {
                    contentDescription = "Використано $progressPercent відсотків денного ліміту розваг"
                },
            color = if (stats.isLimitExceeded) MinimalPalette.NegativeFg else MinimalPalette.AccentDark,
            trackColor = MinimalPalette.SurfaceMuted,
            strokeCap = StrokeCap.Round
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (stats.isLimitExceeded) {
                "Ліміт на сьогодні вичерпано. Освітні відео залишаються доступними."
            } else {
                "Залишилось ${formatDuration(stats.remainingEntertainmentSeconds)} розважального контенту"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MinimalPalette.InkSecondary
        )

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = MinimalPalette.Border)
        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatTile(
                label = "Навчання",
                value = formatDuration(stats.educationSeconds),
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = "Розваги",
                value = formatDuration(stats.entertainmentSeconds),
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = "Блокувань",
                value = stats.blockedCount.toString(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MinimalPalette.SurfaceSubtle,
        border = BorderStroke(1.dp, MinimalPalette.Border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MinimalPalette.InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MinimalPalette.InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
        !item.allowed -> Triple("Заблоковано", MinimalPalette.NegativeBg, MinimalPalette.NegativeFg)
        item.category == ContentCategory.EDUCATION -> Triple("Освіта", MinimalPalette.PositiveBg, MinimalPalette.PositiveFg)
        item.category == ContentCategory.SHORTS -> Triple("Shorts", MinimalPalette.NeutralWarnBg, MinimalPalette.NeutralWarnFg)
        else -> Triple("Розваги", MinimalPalette.SurfaceMuted, MinimalPalette.InkSecondary)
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

        if (item.reason.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MinimalPalette.InkTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (item.channel.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallActionChip(
                    label = "У білий список",
                    icon = Icons.Outlined.CheckCircle,
                    onClick = { onWhitelist(item.channel) }
                )
                SmallActionChip(
                    label = "У чорний список",
                    icon = Icons.Outlined.Block,
                    onClick = { onBlacklist(item.channel) }
                )
            }
        }
    }
}

@Composable
private fun RulesTab(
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
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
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
                            text = "Блокувати YouTube Shorts",
                            style = MaterialTheme.typography.titleMedium,
                            color = MinimalPalette.InkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Миттєво закривати короткі відео без звернень до інтернету.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MinimalPalette.InkSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = blockShorts,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = MinimalPalette.AccentDark,
                            uncheckedThumbColor = Color.White,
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
                    text = "Правила для каналів",
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Додані канали перевіряються миттєво на пристрої без ліміту запитів.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = channelInput,
                    onValueChange = { channelInput = it },
                    placeholder = { Text("Назва каналу або @handle") },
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
                            text = "Білий список",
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
                            contentColor = Color.White,
                            disabledContainerColor = MinimalPalette.SurfaceMuted,
                            disabledContentColor = MinimalPalette.InkTertiary
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Text(
                            text = "Чорний список",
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
                        text = "Немає збережених правил каналів.",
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
            items(rules, key = { it.channelNormalized }) { rule ->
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
                                text = if (isWhitelist) "Білий список · Освіта" else "Чорний список · Блок",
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
private fun SettingsTab(
    state: MainUiState,
    onSaveApiKey: (String) -> Unit,
    onRequestClearApiKey: (() -> Unit) -> Unit,
    onSelectLimit: (Int) -> Unit,
    onSavePin: (String) -> Unit,
    onClearPin: () -> Unit,
    onRequestClearCache: () -> Unit,
    onRequestClearLog: () -> Unit
) {
    var apiKeyInput by rememberSaveable(state.settings.apiKey) {
        mutableStateOf(state.settings.apiKey)
    }
    var showApiKey by remember { mutableStateOf(false) }
    var pinInput by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val canSaveKey = apiKeyInput.trim().isNotEmpty() && apiKeyInput.trim() != state.settings.apiKey
    val canClearKey = state.settings.hasApiKey || apiKeyInput.isNotEmpty()

    LazyColumn(
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            MinimalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = MinimalPalette.InkPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Ключ Gemini AI",
                        style = MaterialTheme.typography.titleMedium,
                        color = MinimalPalette.InkPrimary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Зберігається лише на цьому пристрої для аналізу нових відео.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    placeholder = { Text("Вставте ключ Gemini API") },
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
                        IconButton(onClick = { showApiKey = !showApiKey }) {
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
                            text = "Очистити",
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
                            contentColor = Color.White,
                            disabledContainerColor = MinimalPalette.SurfaceMuted,
                            disabledContentColor = MinimalPalette.InkTertiary
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Зберегти")
                    }
                }
            }
        }

        item {
            MinimalCard {
                Text(
                    text = "Щоденний ліміт розваг (1–2 год)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Освітній контент та саморозвиток доступні без обмежень.",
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
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MinimalPalette.AccentDark else MinimalPalette.SurfaceMuted,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = { onSelectLimit(minutes) }
                                )
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "$minutes хв",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) Color.White else MinimalPalette.InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            MinimalCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MinimalPalette.InkPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "PIN-код (опційно)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MinimalPalette.InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPill(
                        text = if (state.settings.isPinEnabled) "Увімкнено" else "Вимкнено",
                        background = if (state.settings.isPinEnabled) MinimalPalette.PositiveBg else MinimalPalette.SurfaceMuted,
                        foreground = if (state.settings.isPinEnabled) MinimalPalette.PositiveFg else MinimalPalette.InkSecondary
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Захищає збільшення ліміту та вимкнення обмежень від імпульсивних змін.",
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
                        Text("Вимкнути PIN-код", color = MinimalPalette.InkPrimary)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinInput = it },
                            placeholder = { Text("4 цифри") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    if (pinInput.length == 4) {
                                        onSavePin(pinInput)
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
                                onSavePin(pinInput)
                                pinInput = ""
                            },
                            enabled = pinInput.length == 4,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MinimalPalette.AccentDark,
                                contentColor = Color.White,
                                disabledContainerColor = MinimalPalette.SurfaceMuted,
                                disabledContentColor = MinimalPalette.InkTertiary
                            ),
                            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                            modifier = Modifier.heightIn(min = 52.dp)
                        ) {
                            Text("Задати")
                        }
                    }
                }
            }
        }

        item {
            MinimalCard {
                Text(
                    text = "Збережені дані на пристрої",
                    style = MaterialTheme.typography.titleMedium,
                    color = MinimalPalette.InkPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Збережено ${formatVideoCount(state.cacheCount)} — це пришвидшує перевірку та економить ліміт API.",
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
                            text = "Очистити кеш",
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
                            text = "Очистити історію",
                            color = if (state.recentLogs.isNotEmpty()) MinimalPalette.InkPrimary else MinimalPalette.InkTertiary,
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
        shape = RoundedCornerShape(16.dp),
        color = MinimalPalette.Surface,
        border = BorderStroke(1.dp, MinimalPalette.Border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
                text = "Введіть PIN-код",
                style = MaterialTheme.typography.titleMedium,
                color = MinimalPalette.InkPrimary
            )
        },
        text = {
            Column {
                Text(
                    text = "Потрібне підтвердження для зміни обмежень.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MinimalPalette.InkSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pin = it },
                    placeholder = { Text("4 цифри") },
                    singleLine = true,
                    isError = errorMessage != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (pin.length == 4) onConfirm(pin) }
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
                enabled = pin.length == 4,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MinimalPalette.AccentDark,
                    contentColor = Color.White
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

private fun formatDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    return when {
        hours > 0L -> "$hours год $minutes хв"
        minutes > 0L -> "$minutes хв"
        else -> "$safe с"
    }
}

private fun formatTime(timestampMs: Long): String =
    Instant.ofEpochMilli(timestampMs)
        .atZone(ZoneId.systemDefault())
        .format(TIME_FORMATTER)

private fun formatLogCount(count: Int): String =
    "$count ${ukPlural(count, "запис", "записи", "записів")}"

private fun formatVideoCount(count: Int): String =
    "$count ${ukPlural(count, "перевірене відео", "перевірені відео", "перевірених відео")}"

private fun ukPlural(n: Int, one: String, few: String, many: String): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> many
        mod10 == 1 -> one
        mod10 in 2..4 -> few
        else -> many
    }
}
