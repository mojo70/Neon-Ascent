package com.neon.ascent.feature.glucose.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SensorsOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmDecision
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.alarm.NotificationPriority
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.feature.glucose.ui.components.AlarmControls
import com.neon.ascent.feature.glucose.ui.components.GlucoseDebugDiagnosticsCard
import com.neon.ascent.feature.glucose.ui.components.GlucoseZone
import com.neon.ascent.feature.glucose.ui.components.MiniGraph
import com.neon.ascent.feature.glucose.ui.components.NightscoutSettingsDialog
import com.neon.ascent.feature.glucose.ui.components.ReadingCard
import com.neon.ascent.feature.glucose.ui.components.formatLastSuccessfulPoll
import com.neon.ascent.feature.glucose.ui.components.glucoseZoneColor
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * Stateful Glucose monitoring screen wired to [GlucoseViewModel].
 */
@Composable
fun GlucoseScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showDebugDiagnostics: Boolean = false,
    viewModel: GlucoseViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemHealth()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30.seconds)
            nowMillis = System.currentTimeMillis()
        }
    }

    GlucoseScreenContent(
        uiState = uiState,
        nowMillis = nowMillis,
        onBack = onBack,
        onStartFollowing = viewModel::startFollowing,
        onStopFollowing = viewModel::stopFollowing,
        onSnooze = viewModel::snooze,
        onTestAlarm = { viewModel.triggerTestAlarm(AlarmReason.URGENT_LOW) },
        onTestStandardAlarm = { viewModel.triggerTestAlarm(AlarmReason.HIGH) },
        onRefresh = viewModel::refresh,
        onSaveCredentials = viewModel::saveCredentials,
        onClearCredentials = viewModel::clearCredentials,
        onDismissError = viewModel::dismissError,
        onUpdateThresholds = { high, low, urgentLow, timeout, enabled ->
            viewModel.updateThresholds(
                highThreshold = high,
                lowThreshold = low,
                urgentLowThreshold = urgentLow,
                noDataTimeoutMinutes = timeout,
                enabled = enabled,
            )
        },
        onToggleNightscoutEnabled = viewModel::setNightscoutFallbackEnabled,
        onSaveNightscoutSettings = viewModel::saveNightscoutSettings,
        onTestNightscoutConnection = viewModel::testNightscoutConnection,
        onRetryNightscoutTest = viewModel::testSavedNightscoutConnection,
        onClearNightscoutSettings = viewModel::clearNightscoutSettings,
        onResetNightscoutConnectionState = viewModel::resetNightscoutConnectionState,
        onDismissNightscoutTokenReentryHint = viewModel::dismissNightscoutTokenReentryHint,
        onSelectSelfSubject = viewModel::selectSelfSubject,
        onSaveOtherSubject = viewModel::saveOtherSubject,
        onSelectSubject = viewModel::selectSubject,
        onUpdateUrgentLowSoundUri = viewModel::updateUrgentLowSoundUri,
        onUpdateStandardAlarmSoundUri = viewModel::updateStandardAlarmSoundUri,
        onUpdateSnoozeMinutes = viewModel::updateSnoozeMinutes,
        onUpdatePollingIntervalSeconds = viewModel::updatePollingIntervalSeconds,
        onRefreshSystemHealth = viewModel::refreshSystemHealth,
        onRequestBatteryOptimization = viewModel::requestBatteryOptimizationExemption,
        onOpenExactAlarmSettings = viewModel::openExactAlarmSettings,
        onOpenUrgentLowChannelSettings = { viewModel.openAlarmChannelSettings(isUrgentLow = true) },
        onOpenStandardChannelSettings = { viewModel.openAlarmChannelSettings(isUrgentLow = false) },
        onToggleAccountEnabled = viewModel::setGlucoseAccountEnabled,
        onSaveAccount = viewModel::saveGlucoseAccount,
        onDeleteAccount = viewModel::deleteGlucoseAccount,
        onTestAccountNightscout = viewModel::testAccountNightscoutConnection,
        onResetAccountNightscoutTestState = viewModel::resetAccountNightscoutTestState,
        onDismissAccountMutationError = viewModel::dismissAccountMutationError,
        showDebugDiagnostics = showDebugDiagnostics,
        modifier = modifier,
    )
}

/**
 * Stateless Glucose screen layout for clean composition and Compose Previews.
 */
@Composable
internal fun GlucoseScreenContent(
    uiState: GlucoseUiState,
    nowMillis: Long,
    onBack: () -> Unit,
    onStartFollowing: () -> Unit,
    onStopFollowing: () -> Unit,
    onSnooze: (Int) -> Unit,
    onRefresh: () -> Unit,
    onSaveCredentials: (username: String, password: String) -> Unit,
    onDismissError: () -> Unit,
    onUpdateThresholds: (
        highThreshold: Int?,
        lowThreshold: Int?,
        urgentLowThreshold: Int?,
        noDataTimeoutMinutes: Int?,
        enabled: Boolean?,
    ) -> Unit,
    modifier: Modifier = Modifier,
    onTestAlarm: () -> Unit = {},
    onTestStandardAlarm: () -> Unit = {},
    onClearCredentials: () -> Unit = {},
    onToggleNightscoutEnabled: (Boolean) -> Unit = {},
    onSaveNightscoutSettings: (
        baseUrl: String,
        apiSecretInput: String?,
        clearSecret: Boolean,
        enabled: Boolean,
        staleThresholdMinutes: Int,
    ) -> Unit = { _, _, _, _, _ -> },
    onTestNightscoutConnection: (
        baseUrl: String,
        apiSecretInput: String?,
        clearSecret: Boolean,
    ) -> Unit = { _, _, _ -> },
    onRetryNightscoutTest: () -> Unit = {},
    onClearNightscoutSettings: () -> Unit = {},
    onResetNightscoutConnectionState: () -> Unit = {},
    onDismissNightscoutTokenReentryHint: () -> Unit = {},
    onSelectSelfSubject: () -> Unit = {},
    onSaveOtherSubject: (displayName: String, existingSubjectId: String?) -> Unit = { _, _ -> },
    onSelectSubject: (GlucoseSubject) -> Unit = {},
    onUpdateUrgentLowSoundUri: (String?) -> Unit = {},
    onUpdateStandardAlarmSoundUri: (String?) -> Unit = {},
    onUpdateSnoozeMinutes: (Int) -> Unit = {},
    onUpdatePollingIntervalSeconds: (Int) -> Unit = {},
    onRefreshSystemHealth: () -> Unit = {},
    onRequestBatteryOptimization: () -> Unit = {},
    onOpenExactAlarmSettings: () -> Unit = {},
    onOpenUrgentLowChannelSettings: () -> Unit = {},
    onOpenStandardChannelSettings: () -> Unit = {},
    onToggleAccountEnabled: (accountId: String, enabled: Boolean) -> Unit = { _, _ -> },
    onSaveAccount: (
        accountId: String?,
        subject: GlucoseSubjectType,
        displayName: String?,
        enabled: Boolean,
        shareUsername: String?,
        sharePassword: String?,
        clearShareCredentials: Boolean,
        thresholds: AlarmRule,
        nightscoutSettings: NightscoutFallbackSettings,
        nightscoutSecret: String?,
        clearNightscoutSecret: Boolean,
        onSuccess: () -> Unit,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onDeleteAccount: (accountId: String) -> Unit = {},
    onTestAccountNightscout: (
        accountId: String?,
        baseUrl: String,
        apiSecretInput: String?,
        clearSecret: Boolean,
    ) -> Unit = { _, _, _, _ -> },
    onResetAccountNightscoutTestState: () -> Unit = {},
    onDismissAccountMutationError: () -> Unit = {},
    showDebugDiagnostics: Boolean = false,
) {
    val theme = LocalNeonTheme.current
    var showSettings by remember { mutableStateOf(false) }
    var showThresholdDialog by remember { mutableStateOf(false) }
    var showStopConfirmDialog by remember { mutableStateOf(false) }
    var showCredentialsDialog by remember { mutableStateOf(false) }
    var showNightscoutDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = showSettings) {
        showSettings = false
    }

    if (showSettings) {
        GlucoseSettingsScreen(
            uiState = uiState,
            onBack = { showSettings = false },
            onSelectSelfSubject = onSelectSelfSubject,
            onSaveOtherSubject = onSaveOtherSubject,
            onSelectSubject = onSelectSubject,
            onUpdateUrgentLowSoundUri = onUpdateUrgentLowSoundUri,
            onUpdateStandardAlarmSoundUri = onUpdateStandardAlarmSoundUri,
            onTestUrgentLowAlarm = onTestAlarm,
            onTestStandardAlarm = onTestStandardAlarm,
            onUpdateSnoozeMinutes = onUpdateSnoozeMinutes,
            onUpdatePollingIntervalSeconds = onUpdatePollingIntervalSeconds,
            onToggleAlarmsEnabled = { enabled ->
                onUpdateThresholds(null, null, null, null, enabled)
            },
            onEditThresholds = { showThresholdDialog = true },
            onConfigureCredentials = { showCredentialsDialog = true },
            onToggleNightscoutEnabled = onToggleNightscoutEnabled,
            onConfigureNightscout = { showNightscoutDialog = true },
            onRetryNightscoutTest = onRetryNightscoutTest,
            onDismissNightscoutTokenReentryHint = onDismissNightscoutTokenReentryHint,
            onRequestBatteryOptimization = onRequestBatteryOptimization,
            onOpenExactAlarmSettings = onOpenExactAlarmSettings,
            onOpenUrgentLowChannelSettings = onOpenUrgentLowChannelSettings,
            onOpenStandardChannelSettings = onOpenStandardChannelSettings,
            onToggleAccountEnabled = onToggleAccountEnabled,
            onSaveAccount = onSaveAccount,
            onDeleteAccount = onDeleteAccount,
            onTestAccountNightscout = onTestAccountNightscout,
            onResetAccountNightscoutTestState = onResetAccountNightscoutTestState,
            onDismissAccountMutationError = onDismissAccountMutationError,
            showDebugDiagnostics = showDebugDiagnostics,
            nowMillis = nowMillis,
            modifier = modifier,
        )
    } else {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = theme.canvas,
            topBar = {
                GlucoseTopBar(
                    activeSubject = uiState.activeSubject,
                    hasHealthWarning = !uiState.systemHealth.allHealthy,
                    onBack = onBack,
                    onOpenSettings = {
                        onRefreshSystemHealth()
                        showSettings = true
                    },
                )
            },
            bottomBar = {
                if (!uiState.isLoading) {
                    GlucoseSyncFooterBar(
                        lastSuccessfulPollMillis = uiState.lastSuccessfulPollMillis,
                        lastUpdatedMillis = uiState.lastUpdatedMillis,
                        nowMillis = nowMillis,
                        reliabilityStatus = uiState.reliabilityStatus,
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = onRefresh,
                    )
                }
            },
        ) { innerPadding ->
            if (uiState.isLoading) {
                GlucoseLoadingState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .navigationBarsPadding(),
                )
            } else {
                val switchableSubjects = remember(uiState.accounts, uiState.knownSubjects) {
                    if (uiState.accounts.isNotEmpty()) {
                        uiState.accounts.map { it.account.toGlucoseSubject() }
                    } else {
                        uiState.knownSubjects
                    }
                }
                val openCredentialsEntry: () -> Unit = {
                    if (uiState.accounts.isNotEmpty()) {
                        onRefreshSystemHealth()
                        showSettings = true
                    } else {
                        showCredentialsDialog = true
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (switchableSubjects.size > 1) {
                        GlucoseMonitorSubjectStrip(
                            subjects = switchableSubjects,
                            activeSubject = uiState.activeSubject,
                            onSelectSubject = onSelectSubject,
                        )
                    }

                    when {
                        uiState.error != null -> {
                            GlucoseErrorBanner(
                                error = uiState.error,
                                lastSuccessfulPollMillis = uiState.lastSuccessfulPollMillis,
                                nowMillis = nowMillis,
                                isRefreshing = uiState.isRefreshing,
                                onConfigureCredentials = openCredentialsEntry,
                                onRetry = onRefresh,
                                onDismiss = onDismissError,
                            )
                        }

                        uiState.reliabilityStatus == GlucoseReliabilityStatus.NO_SENSOR_DATA -> {
                            SensorNoDataBanner(
                                lastSuccessfulPollMillis = uiState.lastSuccessfulPollMillis,
                                nowMillis = nowMillis,
                            )
                        }
                    }

                    ReadingCard(
                        reading = uiState.latest,
                        rule = uiState.rule,
                        nowMillis = nowMillis,
                        reliabilityStatus = uiState.reliabilityStatus,
                    )

                    MiniGraph(
                        history = uiState.history,
                        rule = uiState.rule,
                        nowMillis = nowMillis,
                    )

                    AlarmControls(
                        alarmDecision = uiState.alarmDecision,
                        isFollowing = uiState.isFollowing,
                        alarmsEnabled = uiState.rule.enabled,
                        snoozeMinutes = uiState.snoozeMinutes,
                        hasCredentials = uiState.hasCredentials,
                        onStartFollowing = onStartFollowing,
                        onStopFollowing = { showStopConfirmDialog = true },
                        onSnooze = onSnooze,
                        onConfigureCredentials = openCredentialsEntry,
                        onTestAlarm = onTestAlarm,
                    )

                    if (showDebugDiagnostics) {
                        GlucoseDebugDiagnosticsCard(
                            uiState = uiState,
                            nowMillis = nowMillis,
                            onForcePoll = onRefresh,
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }

    if (showThresholdDialog) {
        ThresholdEditorDialog(
            rule = uiState.rule,
            onDismiss = { showThresholdDialog = false },
            onSave = { high, low, urgentLow, timeout ->
                onUpdateThresholds(high, low, urgentLow, timeout, null)
                showThresholdDialog = false
            },
        )
    }

    if (showStopConfirmDialog) {
        StopFollowerConfirmationDialog(
            onDismiss = { showStopConfirmDialog = false },
            onConfirmStop = {
                showStopConfirmDialog = false
                onStopFollowing()
            },
        )
    }

    if (showCredentialsDialog) {
        val authErrorMessage = (uiState.error as? GlucoseError.AuthenticationFailed)
            ?.detail
            ?.takeIf { it.isNotBlank() }
            ?: if (uiState.error is GlucoseError.AuthenticationFailed) {
                "Dexcom Share rejected the previous login. Verify your username and password."
            } else {
                null
            }
        DexcomCredentialsDialog(
            initialUsername = uiState.configuredUsername.orEmpty(),
            hasExistingCredentials = uiState.hasCredentials,
            authErrorMessage = authErrorMessage,
            onDismiss = { showCredentialsDialog = false },
            onSave = { username, password ->
                showCredentialsDialog = false
                onSaveCredentials(username, password)
            },
            onClearCredentials = if (uiState.hasCredentials) {
                {
                    showCredentialsDialog = false
                    onClearCredentials()
                }
            } else {
                null
            },
        )
    }

    if (showNightscoutDialog) {
        NightscoutSettingsDialog(
            initialSettings = uiState.nightscoutSettings,
            hasExistingSecret = uiState.hasNightscoutSecret,
            connectionState = uiState.nightscoutConnectionState,
            onDismiss = {
                showNightscoutDialog = false
                onResetNightscoutConnectionState()
            },
            onTestConnection = onTestNightscoutConnection,
            onSave = { baseUrl, apiSecretInput, clearSecret, enabled, staleMinutes ->
                showNightscoutDialog = false
                onSaveNightscoutSettings(
                    baseUrl,
                    apiSecretInput,
                    clearSecret,
                    enabled,
                    staleMinutes,
                )
            },
            onClearAll = if (uiState.nightscoutSettings.isConfigured || uiState.hasNightscoutSecret) {
                {
                    showNightscoutDialog = false
                    onClearNightscoutSettings()
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun GlucoseMonitorSubjectStrip(
    subjects: List<GlucoseSubject>,
    activeSubject: GlucoseSubject,
    onSelectSubject: (GlucoseSubject) -> Unit,
) {
    val theme = LocalNeonTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        subjects.forEach { subject ->
            val isSelected = subject.id == activeSubject.id
            Surface(
                onClick = { onSelectSubject(subject) },
                color = if (isSelected) theme.accent.copy(alpha = 0.16f) else theme.surface,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) theme.accent else theme.hairline,
                ),
                modifier = Modifier.semantics {
                    contentDescription = "Switch glucose monitor subject to ${subject.resolvedDisplayName}"
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = subject.resolvedDisplayName,
                        color = if (isSelected) theme.accent else theme.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subject.type == GlucoseSubjectType.SELF) {
                        Surface(
                            color = if (isSelected) {
                                theme.accent.copy(alpha = 0.22f)
                            } else {
                                Color.Transparent
                            },
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) theme.accent.copy(alpha = 0.6f) else theme.hairline,
                            ),
                        ) {
                            Text(
                                text = "SELF",
                                color = if (isSelected) theme.accent else theme.inkMuted,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlucoseTopBar(
    activeSubject: GlucoseSubject,
    hasHealthWarning: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val warningColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
    Surface(
        color = theme.canvas,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = theme.ink,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Text(
                            text = "GLUCOSE MONITOR",
                            color = theme.ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.2.sp,
                        )
                        Text(
                            text = "MONITORING: ${activeSubject.resolvedDisplayName.uppercase()} // LIVE TELEMETRY",
                            color = theme.inkMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                IconButton(onClick = onOpenSettings) {
                    Box {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = if (hasHealthWarning) {
                                "Glucose monitor settings (system reliability action needed)"
                            } else {
                                "Glucose monitor settings"
                            },
                            tint = theme.accent,
                        )
                        if (hasHealthWarning) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(warningColor),
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = theme.hairline)
        }
    }
}

@Composable
private fun GlucoseLoadingState(
    modifier: Modifier = Modifier,
) {
    val theme = LocalNeonTheme.current
    Box(
        modifier = modifier.semantics {
            contentDescription = "Loading glucose telemetry"
        },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = theme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, theme.hairline),
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(
                    color = theme.accent,
                    trackColor = theme.hairline,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = "LOADING TELEMETRY",
                    color = theme.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                )
                Text(
                    text = "Reading latest glucose stream and alarm state...",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun GlucoseErrorBanner(
    error: GlucoseError,
    lastSuccessfulPollMillis: Long?,
    nowMillis: Long,
    isRefreshing: Boolean,
    onConfigureCredentials: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val isCredentialError = error is GlucoseError.CredentialsMissing ||
        error is GlucoseError.AuthenticationFailed
    val tintColor = if (error is GlucoseError.CredentialsMissing) {
        glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
    } else {
        glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
    }

    val title = when (error) {
        GlucoseError.CredentialsMissing -> "CREDENTIALS MISSING"
        is GlucoseError.AuthenticationFailed -> "DEXCOM LOGIN FAILED"
        is GlucoseError.ShareUnreachable -> "CANNOT REACH SHARE"
    }

    val body = when (error) {
        GlucoseError.CredentialsMissing ->
            "Add your Dexcom Share publisher credentials to enable live glucose monitoring."

        is GlucoseError.AuthenticationFailed ->
            "Dexcom Share rejected the saved login. Update credentials and try again."

        is GlucoseError.ShareUnreachable -> {
            val base = error.detail?.takeIf { it.isNotBlank() }
                ?: "Unable to reach Dexcom Share right now. Check connectivity or retry."
            if (lastSuccessfulPollMillis != null) {
                val lastSuccess = formatLastSuccessfulPoll(
                    lastSuccessfulPollMillis = lastSuccessfulPollMillis,
                    fallbackUpdatedMillis = null,
                    nowMillis = nowMillis,
                    isShareUnreachable = true,
                )
                "$base ($lastSuccess)"
            } else {
                base
            }
        }
    }

    val icon = when (error) {
        GlucoseError.CredentialsMissing,
        is GlucoseError.AuthenticationFailed,
        -> Icons.Default.Key

        is GlucoseError.ShareUnreachable -> Icons.Default.CloudOff
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "$title. $body"
            },
        color = tintColor.copy(alpha = 0.10f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, tintColor.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tintColor,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = title,
                            color = tintColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = body,
                            color = theme.ink.copy(alpha = 0.85f),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                if (error !is GlucoseError.CredentialsMissing) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss error",
                            tint = theme.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isCredentialError) {
                    Button(
                        onClick = onConfigureCredentials,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tintColor,
                            contentColor = theme.canvas,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.height(40.dp),
                    ) {
                        Text(
                            text = if (error is GlucoseError.CredentialsMissing) {
                                "SET CREDENTIALS"
                            } else {
                                "UPDATE LOGIN"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                if (error !is GlucoseError.CredentialsMissing) {
                    OutlinedButton(
                        onClick = onRetry,
                        enabled = !isRefreshing,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, tintColor.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.height(40.dp),
                    ) {
                        Text(
                            text = if (isRefreshing) "RETRYING..." else "RETRY",
                            color = tintColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SensorNoDataBanner(
    lastSuccessfulPollMillis: Long?,
    nowMillis: Long,
) {
    val theme = LocalNeonTheme.current
    val tintColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
    val pollSuffix = lastSuccessfulPollMillis?.let { ts ->
        val pollText = formatLastSuccessfulPoll(
            lastSuccessfulPollMillis = ts,
            fallbackUpdatedMillis = null,
            nowMillis = nowMillis,
            isShareUnreachable = false,
        )
        " Share reachable ($pollText)."
    }.orEmpty()
    val body = "No recent glucose readings from transmitter.$pollSuffix"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "No data from sensor. $body"
            },
        color = tintColor.copy(alpha = 0.10f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, tintColor.copy(alpha = 0.50f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Default.SensorsOff,
                contentDescription = null,
                tint = tintColor,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "NO DATA FROM SENSOR",
                    color = tintColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = body,
                    color = theme.ink.copy(alpha = 0.85f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun GlucoseSyncFooterBar(
    lastSuccessfulPollMillis: Long?,
    lastUpdatedMillis: Long?,
    nowMillis: Long,
    reliabilityStatus: GlucoseReliabilityStatus,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val isShareUnreachable = reliabilityStatus == GlucoseReliabilityStatus.SHARE_UNREACHABLE
    val pollLabel = formatLastSuccessfulPoll(
        lastSuccessfulPollMillis = lastSuccessfulPollMillis,
        fallbackUpdatedMillis = lastUpdatedMillis,
        nowMillis = nowMillis,
        isShareUnreachable = isShareUnreachable,
    )
    val dotColor = when (reliabilityStatus) {
        GlucoseReliabilityStatus.HEALTHY -> glucoseZoneColor(GlucoseZone.IN_RANGE, theme)
        GlucoseReliabilityStatus.NO_SENSOR_DATA,
        GlucoseReliabilityStatus.CREDENTIALS_REQUIRED,
        -> glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)

        GlucoseReliabilityStatus.SHARE_UNREACHABLE ->
            glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
    }

    Surface(
        color = theme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = theme.hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = pollLabel,
                        color = if (isShareUnreachable) dotColor else theme.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = if (isShareUnreachable) FontWeight.SemiBold else FontWeight.Normal,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.65f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .semantics {
                            contentDescription = if (isRefreshing) {
                                "Refreshing glucose readings"
                            } else {
                                "Refresh glucose readings now"
                            }
                        },
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            color = theme.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SYNCING",
                            color = theme.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = theme.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SYNC",
                            color = theme.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StopFollowerConfirmationDialog(
    onDismiss: () -> Unit,
    onConfirmStop: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val dangerColor = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = theme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, dangerColor.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = dangerColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "STOP GLUCOSE FOLLOWER?",
                        color = dangerColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                    )
                }

                Text(
                    text = "Background Dexcom Share polling and critical glucose alarms will stop until you turn the follower back on.",
                    color = theme.ink.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text(
                            text = "KEEP ON",
                            color = theme.inkMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onConfirmStop,
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = dangerColor,
                            contentColor = theme.canvas,
                        ),
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text(
                            text = "STOP FOLLOWER",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DexcomAccountCard(
    hasCredentials: Boolean,
    configuredUsername: String?,
    isAuthenticationFailed: Boolean,
    onConfigureCredentials: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val statusZone = when {
        isAuthenticationFailed -> GlucoseZone.OUT_OF_RANGE
        !hasCredentials -> GlucoseZone.NEAR_THRESHOLD
        else -> GlucoseZone.IN_RANGE
    }
    val statusColor = glucoseZoneColor(statusZone, theme)
    val borderColor = when {
        isAuthenticationFailed -> statusColor.copy(alpha = 0.55f)
        !hasCredentials -> statusColor.copy(alpha = 0.45f)
        else -> theme.hairline
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "DEXCOM SHARE // ACCOUNT",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp,
                )

                OutlinedButton(
                    onClick = onConfigureCredentials,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = if (hasCredentials) "UPDATE" else "SET UP",
                        color = theme.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isAuthenticationFailed -> "INVALID CREDENTIALS"
                            hasCredentials -> configuredUsername ?: "CREDENTIALS SAVED"
                            else -> "CREDENTIALS REQUIRED"
                        },
                        color = if (isAuthenticationFailed || !hasCredentials) statusColor else theme.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            isAuthenticationFailed -> "Share rejected this login — tap Update to re-enter."
                            hasCredentials -> "Encrypted locally via Android Keystore. Never logged."
                            else -> "Enter your Dexcom Share login to follow glucose readings."
                        },
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun DexcomCredentialsDialog(
    initialUsername: String = "",
    hasExistingCredentials: Boolean = false,
    authErrorMessage: String? = null,
    onDismiss: () -> Unit,
    onSave: (username: String, password: String) -> Unit,
    onClearCredentials: (() -> Unit)? = null,
) {
    val theme = LocalNeonTheme.current
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var attemptedSubmit by remember { mutableStateOf(false) }

    val trimmedUsername = username.trim()
    val validationError = when {
        !attemptedSubmit -> null
        trimmedUsername.isBlank() -> "Enter your Dexcom Share username or email."
        password.isBlank() -> "Enter your Dexcom Share password."
        else -> null
    }
    val canSave = trimmedUsername.isNotBlank() && password.isNotBlank()
    val errorColor = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = theme.accent,
        unfocusedBorderColor = theme.hairline,
        focusedLabelColor = theme.accent,
        unfocusedLabelColor = theme.inkMuted,
        focusedTextColor = theme.ink,
        unfocusedTextColor = theme.ink,
        cursorColor = theme.accent,
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = theme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, theme.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "DEXCOM SHARE LOGIN",
                    color = theme.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                )

                Text(
                    text = "Stored locally using Android Keystore encryption. Never logged.",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )

                if (authErrorMessage != null) {
                    Surface(
                        color = errorColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, errorColor.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = authErrorMessage,
                            color = errorColor,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = {
                        Text("Username / Email", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text("Password", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                tint = theme.inkMuted,
                            )
                        }
                    },
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (validationError != null) {
                    Text(
                        text = validationError,
                        color = errorColor,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasExistingCredentials && onClearCredentials != null) {
                        TextButton(
                            onClick = onClearCredentials,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Text(
                                text = "CLEAR",
                                color = errorColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Text(
                                text = "CANCEL",
                                color = theme.inkMuted,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                attemptedSubmit = true
                                if (canSave) onSave(trimmedUsername, password)
                            },
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.accent,
                                contentColor = theme.canvas,
                            ),
                            modifier = Modifier.height(44.dp),
                        ) {
                            Text(
                                text = "SAVE & SYNC",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ThresholdSummaryCard(
    rule: AlarmRule,
    onToggleAlarmsEnabled: (Boolean) -> Unit,
    onEditClick: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, theme.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "THRESHOLDS // RULES",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp,
                )

                OutlinedButton(
                    onClick = onEditClick,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = "EDIT",
                        color = theme.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThresholdMetricTile(
                    label = "HIGH",
                    value = "${rule.highThreshold}",
                    unit = "mg/dL",
                    modifier = Modifier.weight(1f),
                )
                ThresholdMetricTile(
                    label = "LOW",
                    value = "${rule.lowThreshold}",
                    unit = "mg/dL",
                    modifier = Modifier.weight(1f),
                )
                ThresholdMetricTile(
                    label = "URGENT",
                    value = "${rule.urgentLowThreshold}",
                    unit = "mg/dL",
                    modifier = Modifier.weight(1f),
                )
                ThresholdMetricTile(
                    label = "NO DATA",
                    value = "${rule.noDataTimeoutMinutes}",
                    unit = "min",
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(color = theme.hairline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ALARM ENGINE",
                        color = theme.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = if (rule.enabled) {
                            "Alerts enabled for threshold breaches"
                        } else {
                            "Alerts muted"
                        },
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggleAlarmsEnabled,
                    modifier = Modifier.semantics {
                        contentDescription = if (rule.enabled) {
                            "Glucose alarm engine enabled"
                        } else {
                            "Glucose alarm engine disabled"
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = theme.surface,
                        checkedTrackColor = theme.accent,
                        uncheckedThumbColor = theme.inkMuted,
                        uncheckedTrackColor = theme.surfaceRaised,
                        uncheckedBorderColor = theme.hairline,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ThresholdMetricTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
) {
    val theme = LocalNeonTheme.current
    Surface(
        modifier = modifier,
        color = theme.surfaceRaised,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, theme.hairline),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                color = theme.inkMuted,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.6.sp,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                color = theme.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
            Text(
                text = unit,
                color = theme.inkMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ThresholdEditorDialog(
    rule: AlarmRule,
    onDismiss: () -> Unit,
    onSave: (high: Int, low: Int, urgentLow: Int, timeoutMinutes: Int) -> Unit,
) {
    val theme = LocalNeonTheme.current
    var highText by remember(rule) { mutableStateOf(rule.highThreshold.toString()) }
    var lowText by remember(rule) { mutableStateOf(rule.lowThreshold.toString()) }
    var urgentLowText by remember(rule) { mutableStateOf(rule.urgentLowThreshold.toString()) }
    var timeoutText by remember(rule) { mutableStateOf(rule.noDataTimeoutMinutes.toString()) }

    val parsedHigh = highText.toIntOrNull()
    val parsedLow = lowText.toIntOrNull()
    val parsedUrgentLow = urgentLowText.toIntOrNull()
    val parsedTimeout = timeoutText.toIntOrNull()

    val validationError = when {
        parsedHigh == null || parsedLow == null || parsedUrgentLow == null || parsedTimeout == null ->
            "Enter whole numbers for all fields."

        parsedUrgentLow < 1 || parsedLow < 1 || parsedHigh < 1 ->
            "Thresholds must be positive."

        parsedUrgentLow > parsedLow ->
            "Urgent Low must be less than or equal to Low."

        parsedLow >= parsedHigh ->
            "Low must be strictly less than High."

        parsedTimeout < 1 ->
            "No-data timeout must be at least 1 minute."

        else -> null
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = theme.accent,
        unfocusedBorderColor = theme.hairline,
        focusedLabelColor = theme.accent,
        unfocusedLabelColor = theme.inkMuted,
        focusedTextColor = theme.ink,
        unfocusedTextColor = theme.ink,
        cursorColor = theme.accent,
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = theme.surface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, theme.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "EDIT ALARM THRESHOLDS",
                    color = theme.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumericField(
                        label = "High (mg/dL)",
                        value = highText,
                        onValueChange = { highText = it.filter(Char::isDigit).take(3) },
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    NumericField(
                        label = "Low (mg/dL)",
                        value = lowText,
                        onValueChange = { lowText = it.filter(Char::isDigit).take(3) },
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumericField(
                        label = "Urgent Low",
                        value = urgentLowText,
                        onValueChange = { urgentLowText = it.filter(Char::isDigit).take(3) },
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    NumericField(
                        label = "No Data (min)",
                        value = timeoutText,
                        onValueChange = { timeoutText = it.filter(Char::isDigit).take(3) },
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (validationError != null) {
                    Text(
                        text = validationError,
                        color = theme.accentDanger,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text(
                            text = "CANCEL",
                            color = theme.inkMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (validationError == null &&
                                parsedHigh != null &&
                                parsedLow != null &&
                                parsedUrgentLow != null &&
                                parsedTimeout != null
                            ) {
                                onSave(parsedHigh, parsedLow, parsedUrgentLow, parsedTimeout)
                            }
                        },
                        enabled = validationError == null,
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = theme.accent,
                            contentColor = theme.canvas,
                        ),
                        modifier = Modifier.height(44.dp),
                    ) {
                        Text(
                            text = "SAVE",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NumericField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    colors: androidx.compose.material3.TextFieldColors,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            Text(
                text = label,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = colors,
        modifier = modifier,
    )
}

@Preview(name = "GlucoseScreen — Loading (Cyber)", showSystemUi = true)
@Composable
private fun GlucoseScreenLoadingPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        GlucoseScreenContent(
            uiState = GlucoseUiState(isLoading = true),
            nowMillis = 1_700_000_000_000L,
            onBack = {},
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            onRefresh = {},
            onSaveCredentials = { _, _ -> },
            onDismissError = {},
            onUpdateThresholds = { _, _, _, _, _ -> },
        )
    }
}

@Preview(name = "GlucoseScreen — Credentials Missing (Cyber)", showSystemUi = true)
@Composable
private fun GlucoseScreenCredentialsMissingPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        GlucoseScreenContent(
            uiState = GlucoseUiState(
                isLoading = false,
                error = GlucoseError.CredentialsMissing,
                lastUpdatedMillis = null,
                lastSuccessfulPollMillis = null,
                hasCredentials = false,
                reliabilityStatus = GlucoseReliabilityStatus.CREDENTIALS_REQUIRED,
            ),
            nowMillis = 1_700_000_000_000L,
            onBack = {},
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            onRefresh = {},
            onSaveCredentials = { _, _ -> },
            onDismissError = {},
            onUpdateThresholds = { _, _, _, _, _ -> },
        )
    }
}

@Preview(name = "GlucoseScreen — No Data From Sensor (Cyber)", showSystemUi = true)
@Composable
private fun GlucoseScreenNoSensorDataPreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        GlucoseScreenContent(
            uiState = GlucoseUiState(
                latest = null,
                history = emptyList(),
                alarmDecision = AlarmDecision(
                    state = AlarmState.Active(reason = AlarmReason.NO_DATA, since = now - 60_000L),
                    shouldNotify = true,
                    message = "No glucose data available",
                    notificationPriority = NotificationPriority.NORMAL,
                ),
                isFollowing = true,
                rule = AlarmRule(),
                isLoading = false,
                error = null,
                lastUpdatedMillis = now - 2 * 60_000L,
                lastSuccessfulPollMillis = now - 2 * 60_000L,
                hasCredentials = true,
                reliabilityStatus = GlucoseReliabilityStatus.NO_SENSOR_DATA,
            ),
            nowMillis = now,
            onBack = {},
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            onRefresh = {},
            onSaveCredentials = { _, _ -> },
            onDismissError = {},
            onUpdateThresholds = { _, _, _, _, _ -> },
        )
    }
}

@Preview(name = "GlucoseScreen — Active Low + Cannot Reach Share (Cyber)", showSystemUi = true)
@Composable
private fun GlucoseScreenActiveErrorPreview() {
    val now = 1_700_000_000_000L
    val sampleValues = listOf(128, 122, 115, 108, 99, 91, 83, 76, 68, 64)
    val history = sampleValues.mapIndexed { index, value ->
        val minutesAgo = (sampleValues.lastIndex - index) * 30L + 18L
        GlucoseReading(
            value = value,
            timestamp = now - (minutesAgo * 60_000L),
            trend = if (index == sampleValues.lastIndex) Trend.Down else Trend.FortyFiveDown,
        )
    }.reversed()

    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        GlucoseScreenContent(
            uiState = GlucoseUiState(
                latest = history.first(),
                history = history,
                alarmDecision = AlarmDecision(
                    state = AlarmState.Active(reason = AlarmReason.LOW, since = now - 60_000L),
                    shouldNotify = true,
                    message = "Low glucose: 64 mg/dL",
                    notificationPriority = NotificationPriority.HIGH,
                ),
                isFollowing = true,
                rule = AlarmRule(),
                isLoading = false,
                error = GlucoseError.ShareUnreachable("Dexcom Share request timed out"),
                lastUpdatedMillis = history.first().timestamp,
                lastSuccessfulPollMillis = now - 18 * 60_000L,
                hasCredentials = true,
                reliabilityStatus = GlucoseReliabilityStatus.SHARE_UNREACHABLE,
            ),
            nowMillis = now,
            onBack = {},
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            onRefresh = {},
            onSaveCredentials = { _, _ -> },
            onDismissError = {},
            onUpdateThresholds = { _, _, _, _, _ -> },
        )
    }
}

@Preview(name = "GlucoseScreen — In Range (Steve Light)", showSystemUi = true)
@Composable
private fun GlucoseScreenStevePreview() {
    val now = 1_700_000_000_000L
    val sampleValues = listOf(102, 108, 118, 130, 126, 119, 114, 112)
    val history = sampleValues.mapIndexed { index, value ->
        val minutesAgo = (sampleValues.lastIndex - index) * 35L + 2L
        GlucoseReading(
            value = value,
            timestamp = now - (minutesAgo * 60_000L),
            trend = Trend.Flat,
        )
    }.reversed()

    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        GlucoseScreenContent(
            uiState = GlucoseUiState(
                latest = history.first(),
                history = history,
                alarmDecision = AlarmDecision(
                    state = AlarmState.Idle,
                    shouldNotify = false,
                    message = "",
                ),
                isFollowing = true,
                rule = AlarmRule(),
                isLoading = false,
                lastUpdatedMillis = now - 2 * 60_000L,
                lastSuccessfulPollMillis = now - 2 * 60_000L,
                hasCredentials = true,
                configuredUsername = "runner@neon.ascent",
                reliabilityStatus = GlucoseReliabilityStatus.HEALTHY,
            ),
            nowMillis = now,
            onBack = {},
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            onRefresh = {},
            onSaveCredentials = { _, _ -> },
            onDismissError = {},
            onUpdateThresholds = { _, _, _, _, _ -> },
        )
    }
}

@Preview(name = "GlucoseScreen — In Range (Pilot)", showSystemUi = true)
@Composable
private fun GlucoseScreenPilotPreview() {
    val now = 1_700_000_000_000L
    val sampleValues = listOf(102, 108, 118, 130, 126, 119, 114, 112)
    val history = sampleValues.mapIndexed { index, value ->
        val minutesAgo = (sampleValues.lastIndex - index) * 35L + 2L
        GlucoseReading(
            value = value,
            timestamp = now - (minutesAgo * 60_000L),
            trend = Trend.Flat,
        )
    }.reversed()

    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        GlucoseScreenContent(
            uiState = GlucoseUiState(
                latest = history.first(),
                history = history,
                alarmDecision = AlarmDecision(
                    state = AlarmState.Idle,
                    shouldNotify = false,
                    message = "",
                ),
                isFollowing = true,
                rule = AlarmRule(),
                isLoading = false,
                lastUpdatedMillis = now - 2 * 60_000L,
                lastSuccessfulPollMillis = now - 2 * 60_000L,
                hasCredentials = true,
                configuredUsername = "runner@neon.ascent",
                reliabilityStatus = GlucoseReliabilityStatus.HEALTHY,
            ),
            nowMillis = now,
            onBack = {},
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            onRefresh = {},
            onSaveCredentials = { _, _ -> },
            onDismissError = {},
            onUpdateThresholds = { _, _, _, _, _ -> },
        )
    }
}

@Preview(name = "GlucoseScreen — Multi-Account (Steve Light)", showSystemUi = true)
@Composable
private fun GlucoseScreenMultiAccountStevePreview() {
    val now = 1_700_000_000_000L
    val selfAccount = GlucoseAccount.self()
    val mayaAccount = GlucoseAccount.other(displayName = "Maya", id = "acct_maya")
    val sampleValues = listOf(104, 110, 116, 121, 118, 114, 111)
    val history = sampleValues.mapIndexed { index, value ->
        val minutesAgo = (sampleValues.lastIndex - index) * 35L + 2L
        GlucoseReading(
            value = value,
            timestamp = now - (minutesAgo * 60_000L),
            trend = Trend.Flat,
            subjectId = selfAccount.subjectId,
        )
    }.reversed()

    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        GlucoseScreenContent(
            uiState = GlucoseUiState(
                latest = history.first(),
                history = history,
                alarmDecision = AlarmDecision(
                    state = AlarmState.Idle,
                    shouldNotify = false,
                    message = "",
                ),
                isFollowing = true,
                rule = selfAccount.thresholds,
                isLoading = false,
                lastUpdatedMillis = now - 2 * 60_000L,
                lastSuccessfulPollMillis = now - 2 * 60_000L,
                hasCredentials = true,
                configuredUsername = "you@neon.ascent",
                reliabilityStatus = GlucoseReliabilityStatus.HEALTHY,
                activeSubject = selfAccount.toGlucoseSubject(),
                knownSubjects = listOf(selfAccount.toGlucoseSubject(), mayaAccount.toGlucoseSubject()),
                accounts = listOf(
                    GlucoseAccountItemUi(account = selfAccount, hasShareCredentials = true),
                    GlucoseAccountItemUi(account = mayaAccount, hasShareCredentials = true),
                ),
            ),
            nowMillis = now,
            onBack = {},
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            onRefresh = {},
            onSaveCredentials = { _, _ -> },
            onDismissError = {},
            onUpdateThresholds = { _, _, _, _, _ -> },
        )
    }
}

@Preview(name = "GlucoseScreen — Multi-Account (Pilot Dark)", showSystemUi = true)
@Composable
private fun GlucoseScreenMultiAccountPilotPreview() {
    val now = 1_700_000_000_000L
    val selfAccount = GlucoseAccount.self()
    val mayaAccount = GlucoseAccount.other(displayName = "Maya", id = "acct_maya")
    val sampleValues = listOf(148, 142, 134, 128, 124, 119, 116)
    val history = sampleValues.mapIndexed { index, value ->
        val minutesAgo = (sampleValues.lastIndex - index) * 35L + 3L
        GlucoseReading(
            value = value,
            timestamp = now - (minutesAgo * 60_000L),
            trend = Trend.FortyFiveDown,
            subjectId = mayaAccount.subjectId,
        )
    }.reversed()

    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        GlucoseScreenContent(
            uiState = GlucoseUiState(
                latest = history.first(),
                history = history,
                alarmDecision = AlarmDecision(
                    state = AlarmState.Idle,
                    shouldNotify = false,
                    message = "",
                ),
                isFollowing = true,
                rule = mayaAccount.thresholds,
                isLoading = false,
                lastUpdatedMillis = now - 3 * 60_000L,
                lastSuccessfulPollMillis = now - 3 * 60_000L,
                hasCredentials = true,
                configuredUsername = "maya@neon.ascent",
                reliabilityStatus = GlucoseReliabilityStatus.HEALTHY,
                activeSubject = mayaAccount.toGlucoseSubject(),
                knownSubjects = listOf(selfAccount.toGlucoseSubject(), mayaAccount.toGlucoseSubject()),
                accounts = listOf(
                    GlucoseAccountItemUi(account = selfAccount, hasShareCredentials = true),
                    GlucoseAccountItemUi(account = mayaAccount, hasShareCredentials = true),
                ),
            ),
            nowMillis = now,
            onBack = {},
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            onRefresh = {},
            onSaveCredentials = { _, _ -> },
            onDismissError = {},
            onUpdateThresholds = { _, _, _, _, _ -> },
        )
    }
}
