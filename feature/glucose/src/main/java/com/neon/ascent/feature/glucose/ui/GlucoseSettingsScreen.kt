package com.neon.ascent.feature.glucose.ui

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSounds
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.GlucoseSystemHealth
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.feature.glucose.ui.components.DeleteGlucoseAccountDialog
import com.neon.ascent.feature.glucose.ui.components.GlucoseAccountEditorDialog
import com.neon.ascent.feature.glucose.ui.components.GlucoseAccountsCard
import com.neon.ascent.feature.glucose.ui.components.GlucoseZone
import com.neon.ascent.feature.glucose.ui.components.NightscoutSettingsCard
import com.neon.ascent.feature.glucose.ui.components.glucoseMutedInk
import com.neon.ascent.feature.glucose.ui.components.glucoseSelectedChipTextColor
import com.neon.ascent.feature.glucose.ui.components.glucoseZoneColor

/**
 * Dedicated settings sub-screen for the Glucose Monitor.
 *
 * Houses monitored person selection & naming, separate Urgent Low vs. Standard alarm sound pickers,
 * snooze & polling cadence controls, alarm thresholds, Dexcom Share & Nightscout credentials, and
 * OS-level background reliability diagnostics.
 */
@Composable
internal fun GlucoseSettingsScreen(
    uiState: GlucoseUiState,
    onBack: () -> Unit,
    onSelectSelfSubject: () -> Unit,
    onSaveOtherSubject: (displayName: String, existingSubjectId: String?) -> Unit,
    onSelectSubject: (GlucoseSubject) -> Unit,
    onUpdateUrgentLowSoundUri: (String?) -> Unit,
    onUpdateStandardAlarmSoundUri: (String?) -> Unit,
    onTestUrgentLowAlarm: () -> Unit,
    onTestStandardAlarm: () -> Unit,
    onUpdateSnoozeMinutes: (Int) -> Unit,
    onUpdatePollingIntervalSeconds: (Int) -> Unit,
    onToggleAlarmsEnabled: (Boolean) -> Unit,
    onEditThresholds: () -> Unit,
    onConfigureCredentials: () -> Unit,
    onToggleNightscoutEnabled: (Boolean) -> Unit,
    onConfigureNightscout: () -> Unit,
    onRetryNightscoutTest: () -> Unit,
    onDismissNightscoutTokenReentryHint: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenUrgentLowChannelSettings: () -> Unit,
    onOpenStandardChannelSettings: () -> Unit,
    modifier: Modifier = Modifier,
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
    nowMillis: Long = System.currentTimeMillis(),
) {
    val theme = LocalNeonTheme.current
    var showAccountEditor by remember { mutableStateOf(false) }
    var editingAccountItem by remember { mutableStateOf<GlucoseAccountItemUi?>(null) }
    var accountPendingDelete by remember { mutableStateOf<GlucoseAccountItemUi?>(null) }

    val urgentLowDefaultUri = remember {
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    }
    val standardDefaultUri = remember {
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    }

    val urgentLowPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked = extractPickedRingtoneUri(result.data)
            val normalized = picked?.takeIf { it != urgentLowDefaultUri }?.toString()
            onUpdateUrgentLowSoundUri(normalized)
        }
    }

    val standardPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked = extractPickedRingtoneUri(result.data)
            val normalized = picked?.takeIf { it != standardDefaultUri }?.toString()
            onUpdateStandardAlarmSoundUri(normalized)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = theme.canvas,
        topBar = {
            GlucoseSettingsTopBar(onBack = onBack)
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlucoseAccountsCard(
                accounts = uiState.accounts,
                onAddClick = {
                    onDismissAccountMutationError()
                    onResetAccountNightscoutTestState()
                    editingAccountItem = null
                    showAccountEditor = true
                },
                onEditClick = { item ->
                    onDismissAccountMutationError()
                    onResetAccountNightscoutTestState()
                    editingAccountItem = item
                    showAccountEditor = true
                },
                onDeleteClick = { item ->
                    accountPendingDelete = item
                },
                onToggleEnabled = onToggleAccountEnabled,
                showDebugDiagnostics = showDebugDiagnostics,
                nowMillis = nowMillis,
            )

            val hasManagedAccounts = uiState.accounts.isNotEmpty()

            if (!hasManagedAccounts) {
                MonitoredPersonCard(
                    activeSubject = uiState.activeSubject,
                    knownSubjects = uiState.knownSubjects,
                    onSelectSelf = onSelectSelfSubject,
                    onSaveOther = onSaveOtherSubject,
                    onSelectKnown = onSelectSubject,
                )
            }

            AlarmSoundsCard(
                alarmSounds = uiState.alarmSounds,
                onPickUrgentLowSound = {
                    urgentLowPickerLauncher.launch(
                        buildRingtonePickerIntent(
                            title = "Select Urgent Low Alarm Sound",
                            existingUriString = uiState.alarmSounds.urgentLowSoundUri,
                            defaultUri = urgentLowDefaultUri,
                        ),
                    )
                },
                onResetUrgentLowSound = { onUpdateUrgentLowSoundUri(null) },
                onTestUrgentLow = onTestUrgentLowAlarm,
                onPickStandardSound = {
                    standardPickerLauncher.launch(
                        buildRingtonePickerIntent(
                            title = "Select High / Low / No-Data Sound",
                            existingUriString = uiState.alarmSounds.standardAlarmSoundUri,
                            defaultUri = standardDefaultUri,
                        ),
                    )
                },
                onResetStandardSound = { onUpdateStandardAlarmSoundUri(null) },
                onTestStandard = onTestStandardAlarm,
            )

            AlarmTimingCard(
                snoozeMinutes = uiState.snoozeMinutes,
                pollingIntervalSeconds = uiState.pollingIntervalSeconds,
                onSelectSnoozeMinutes = onUpdateSnoozeMinutes,
                onSelectPollingIntervalSeconds = onUpdatePollingIntervalSeconds,
            )

            if (!hasManagedAccounts) {
                ThresholdSummaryCard(
                    rule = uiState.rule,
                    onToggleAlarmsEnabled = onToggleAlarmsEnabled,
                    onEditClick = onEditThresholds,
                )

                DexcomAccountCard(
                    hasCredentials = uiState.hasCredentials,
                    configuredUsername = uiState.configuredUsername,
                    isAuthenticationFailed = uiState.error is GlucoseError.AuthenticationFailed,
                    onConfigureCredentials = onConfigureCredentials,
                )

                NightscoutSettingsCard(
                    settings = uiState.nightscoutSettings,
                    hasSavedSecret = uiState.hasNightscoutSecret,
                    connectionState = uiState.nightscoutConnectionState,
                    activeSource = uiState.activeSource,
                    tokenReentryNeeded = uiState.nightscoutTokenReentryNeeded,
                    onToggleEnabled = onToggleNightscoutEnabled,
                    onConfigureClick = onConfigureNightscout,
                    onRetryTest = onRetryNightscoutTest,
                    onDismissTokenReentryHint = onDismissNightscoutTokenReentryHint,
                )
            }

            BackgroundReliabilityCard(
                systemHealth = uiState.systemHealth,
                onRequestBatteryOptimization = onRequestBatteryOptimization,
                onOpenExactAlarmSettings = onOpenExactAlarmSettings,
                onOpenUrgentLowChannelSettings = onOpenUrgentLowChannelSettings,
                onOpenStandardChannelSettings = onOpenStandardChannelSettings,
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showAccountEditor) {
        val hasExistingSelf = uiState.accounts.any { it.account.isSelf }
        GlucoseAccountEditorDialog(
            editingItem = editingAccountItem,
            hasExistingSelfAccount = hasExistingSelf,
            mutationError = uiState.accountMutationError,
            nightscoutTestState = uiState.accountNightscoutTestState,
            onTestNightscout = onTestAccountNightscout,
            onDismiss = {
                showAccountEditor = false
                editingAccountItem = null
                onDismissAccountMutationError()
                onResetAccountNightscoutTestState()
            },
            onSave = { accountId, subject, displayName, enabled, shareUsername, sharePassword,
                       clearShareCredentials, thresholds, nightscoutSettings, nightscoutSecret,
                       clearNightscoutSecret ->
                onSaveAccount(
                    accountId,
                    subject,
                    displayName,
                    enabled,
                    shareUsername,
                    sharePassword,
                    clearShareCredentials,
                    thresholds,
                    nightscoutSettings,
                    nightscoutSecret,
                    clearNightscoutSecret,
                ) {
                    showAccountEditor = false
                    editingAccountItem = null
                }
            },
        )
    }

    accountPendingDelete?.let { pending ->
        DeleteGlucoseAccountDialog(
            account = pending.account,
            onDismiss = { accountPendingDelete = null },
            onConfirmDelete = {
                onDeleteAccount(pending.account.id)
                accountPendingDelete = null
            },
        )
    }
}

@Composable
private fun GlucoseSettingsTopBar(
    onBack: () -> Unit,
) {
    val theme = LocalNeonTheme.current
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
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Glucose Monitor",
                        tint = theme.ink,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column {
                    Text(
                        text = "GLUCOSE SETTINGS",
                        color = theme.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.2.sp,
                    )
                    Text(
                        text = "SUBJECT // SOUNDS // RELIABILITY",
                        color = theme.inkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
            HorizontalDivider(color = theme.hairline)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonitoredPersonCard(
    activeSubject: GlucoseSubject,
    knownSubjects: List<GlucoseSubject>,
    onSelectSelf: () -> Unit,
    onSaveOther: (displayName: String, existingSubjectId: String?) -> Unit,
    onSelectKnown: (GlucoseSubject) -> Unit,
) {
    val theme = LocalNeonTheme.current
    val otherSubjects = remember(knownSubjects) {
        knownSubjects.filter { it.type == GlucoseSubjectType.OTHER }
    }
    var isOtherMode by remember(activeSubject.id) {
        mutableStateOf(activeSubject.type == GlucoseSubjectType.OTHER)
    }
    var nameInput by remember(activeSubject.id, activeSubject.resolvedDisplayName) {
        mutableStateOf(
            if (activeSubject.type == GlucoseSubjectType.OTHER) activeSubject.resolvedDisplayName else "",
        )
    }
    var isAddingNewPerson by remember(activeSubject.id) {
        mutableStateOf(false)
    }

    LaunchedEffect(activeSubject.id, activeSubject.resolvedDisplayName) {
        if (activeSubject.type == GlucoseSubjectType.OTHER) {
            isOtherMode = true
            if (!isAddingNewPerson) {
                nameInput = activeSubject.resolvedDisplayName
            }
        }
    }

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = theme.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "MONITORED // PERSON",
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.2.sp,
                    )
                }

                Surface(
                    color = theme.accent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = activeSubject.resolvedDisplayName.uppercase(),
                        color = theme.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Segmented SELF vs OTHER selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SelectionChipButton(
                    label = "ME (YOU)",
                    selected = !isOtherMode,
                    onClick = {
                        isOtherMode = false
                        isAddingNewPerson = false
                        onSelectSelf()
                    },
                    modifier = Modifier.weight(1f),
                )
                SelectionChipButton(
                    label = "SOMEONE ELSE",
                    selected = isOtherMode,
                    onClick = {
                        isOtherMode = true
                        if (activeSubject.type == GlucoseSubjectType.OTHER) {
                            nameInput = activeSubject.resolvedDisplayName
                            isAddingNewPerson = false
                        } else if (otherSubjects.isNotEmpty()) {
                            onSelectKnown(otherSubjects.first())
                            nameInput = otherSubjects.first().resolvedDisplayName
                            isAddingNewPerson = false
                        } else {
                            nameInput = ""
                            isAddingNewPerson = true
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            if (isOtherMode) {
                if (otherSubjects.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "SAVED PROFILES",
                            color = theme.inkMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            otherSubjects.forEach { subject ->
                                val isSelected = !isAddingNewPerson && activeSubject.id == subject.id
                                SelectionChipButton(
                                    label = subject.resolvedDisplayName,
                                    selected = isSelected,
                                    onClick = {
                                        isAddingNewPerson = false
                                        nameInput = subject.resolvedDisplayName
                                        onSelectKnown(subject)
                                    },
                                )
                            }
                            SelectionChipButton(
                                label = "+ NEW",
                                selected = isAddingNewPerson,
                                onClick = {
                                    isAddingNewPerson = true
                                    nameInput = ""
                                },
                            )
                        }
                    }
                }

                val isRenamingExisting = !isAddingNewPerson &&
                    activeSubject.type == GlucoseSubjectType.OTHER
                val cleanName = nameInput.trim()
                val canSave = cleanName.isNotBlank() &&
                    (!isRenamingExisting || cleanName != activeSubject.resolvedDisplayName)

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = theme.ink,
                    unfocusedTextColor = theme.ink,
                    focusedBorderColor = theme.accent,
                    unfocusedBorderColor = theme.hairline,
                    focusedLabelColor = theme.accent,
                    unfocusedLabelColor = theme.inkMuted,
                    cursorColor = theme.accent,
                )

                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = {
                        Text(
                            text = if (isRenamingExisting) "Display name (rename)" else "Person's name",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                        )
                    },
                    placeholder = {
                        Text(
                            text = "e.g. Alex, Mom, Sam",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = theme.inkMuted.copy(alpha = 0.6f),
                        )
                    },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    onClick = {
                        val existingId = if (isRenamingExisting) activeSubject.id else null
                        onSaveOther(cleanName, existingId)
                        isAddingNewPerson = false
                    },
                    enabled = canSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = theme.accent,
                        contentColor = theme.surface,
                        disabledContainerColor = theme.hairline,
                        disabledContentColor = theme.inkMuted,
                    ),
                ) {
                    Text(
                        text = if (isRenamingExisting) "UPDATE NAME" else "MONITOR THIS PERSON",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                    )
                }
            }

            Text(
                text = "Readings and charts are strictly isolated per person and never mixed.",
                color = theme.inkMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun AlarmSoundsCard(
    alarmSounds: GlucoseAlarmSounds,
    onPickUrgentLowSound: () -> Unit,
    onResetUrgentLowSound: () -> Unit,
    onTestUrgentLow: () -> Unit,
    onPickStandardSound: () -> Unit,
    onResetStandardSound: () -> Unit,
    onTestStandard: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val urgentLowToneName = resolveSoundDisplayName(
        soundUri = alarmSounds.urgentLowSoundUri,
        defaultLabel = "System Default Alarm",
    )
    val standardToneName = resolveSoundDisplayName(
        soundUri = alarmSounds.standardAlarmSoundUri,
        defaultLabel = "System Default Notification",
    )
    val urgentColor = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
    val standardColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = theme.accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "ALARM // SOUNDS",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp,
                )
            }

            AlarmSoundTierSection(
                title = "URGENT LOW ALARM",
                badgeText = "CRITICAL · ALARM STREAM",
                badgeColor = urgentColor,
                selectedSoundName = urgentLowToneName,
                isCustom = !alarmSounds.urgentLowSoundUri.isNullOrBlank(),
                onPickSound = onPickUrgentLowSound,
                onTestSound = onTestUrgentLow,
                onResetSound = onResetUrgentLowSound,
            )

            HorizontalDivider(color = theme.hairline)

            AlarmSoundTierSection(
                title = "OTHER ALERTS (HIGH · LOW · NO DATA)",
                badgeText = "STANDARD · ALERT STREAM",
                badgeColor = standardColor,
                selectedSoundName = standardToneName,
                isCustom = !alarmSounds.standardAlarmSoundUri.isNullOrBlank(),
                onPickSound = onPickStandardSound,
                onTestSound = onTestStandard,
                onResetSound = onResetStandardSound,
            )
        }
    }
}

@Composable
private fun AlarmSoundTierSection(
    title: String,
    badgeText: String,
    badgeColor: androidx.compose.ui.graphics.Color,
    selectedSoundName: String,
    isCustom: Boolean,
    onPickSound: () -> Unit,
    onTestSound: () -> Unit,
    onResetSound: () -> Unit,
) {
    val theme = LocalNeonTheme.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = theme.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.6.sp,
                )
            }

            if (isCustom) {
                TextButton(
                    onClick = onResetSound,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.RestartAlt,
                        contentDescription = null,
                        tint = theme.inkMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "DEFAULT",
                        color = theme.inkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = theme.canvas,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, theme.hairline),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = selectedSoundName,
                    color = theme.ink,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onPickSound,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.accent),
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "SET SOUND",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.6.sp,
                )
            }

            OutlinedButton(
                onClick = onTestSound,
                modifier = Modifier.height(42.dp),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = badgeColor),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "TEST",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.6.sp,
                )
            }
        }
    }
}

@Composable
private fun AlarmTimingCard(
    snoozeMinutes: Int,
    pollingIntervalSeconds: Int,
    onSelectSnoozeMinutes: (Int) -> Unit,
    onSelectPollingIntervalSeconds: (Int) -> Unit,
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Schedule,
                    contentDescription = null,
                    tint = theme.accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "TIMING // SNOOZE & POLLING",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "DEFAULT SNOOZE DURATION",
                    color = theme.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlucoseAlarmPreferences.SNOOZE_OPTIONS_MINUTES.forEach { minutes ->
                        SelectionChipButton(
                            label = "${minutes}m",
                            selected = snoozeMinutes == minutes,
                            onClick = { onSelectSnoozeMinutes(minutes) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            HorizontalDivider(color = theme.hairline)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "BACKGROUND POLLING CADENCE",
                    color = theme.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GlucoseAlarmPreferences.POLLING_INTERVAL_OPTIONS_SECONDS.forEach { seconds ->
                        SelectionChipButton(
                            label = formatPollingIntervalLabel(seconds),
                            selected = pollingIntervalSeconds == seconds,
                            onClick = { onSelectPollingIntervalSeconds(seconds) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = "Shorter intervals catch rapid drops sooner; 90s balances speed and battery.",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun BackgroundReliabilityCard(
    systemHealth: GlucoseSystemHealth,
    onRequestBatteryOptimization: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenUrgentLowChannelSettings: () -> Unit,
    onOpenStandardChannelSettings: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val okColor = glucoseZoneColor(GlucoseZone.IN_RANGE, theme)
    val warnColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
    val dangerColor = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (systemHealth.allHealthy) theme.hairline else warnColor.copy(alpha = 0.55f),
        ),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (systemHealth.allHealthy) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.Warning
                        },
                        contentDescription = null,
                        tint = if (systemHealth.allHealthy) okColor else warnColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "RELIABILITY // SYSTEM HEALTH",
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.2.sp,
                    )
                }

                Text(
                    text = if (systemHealth.allHealthy) "ALL OK" else "ACTION NEEDED",
                    color = if (systemHealth.allHealthy) okColor else warnColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
            }

            ReliabilityRow(
                icon = if (systemHealth.isBatteryOptimizationExempt) {
                    Icons.Default.BatteryChargingFull
                } else {
                    Icons.Default.BatteryAlert
                },
                title = "Battery Optimization",
                statusText = if (systemHealth.isBatteryOptimizationExempt) {
                    "Exempt — Doze polling allowed"
                } else {
                    "Restricted — Doze may delay polls"
                },
                statusColor = if (systemHealth.isBatteryOptimizationExempt) okColor else warnColor,
                actionLabel = if (systemHealth.isBatteryOptimizationExempt) null else "EXEMPT",
                onAction = onRequestBatteryOptimization,
            )

            HorizontalDivider(color = theme.hairline)

            ReliabilityRow(
                icon = Icons.Default.Schedule,
                title = "Exact Alarm Permission",
                statusText = if (systemHealth.canScheduleExactAlarms) {
                    "Granted — precise wake-ups active"
                } else {
                    "Fallback — inexact alarms may drift"
                },
                statusColor = if (systemHealth.canScheduleExactAlarms) okColor else warnColor,
                actionLabel = if (systemHealth.canScheduleExactAlarms) "OPEN" else "GRANT",
                onAction = onOpenExactAlarmSettings,
            )

            HorizontalDivider(color = theme.hairline)

            ReliabilityRow(
                icon = Icons.Default.NotificationsActive,
                title = "Urgent Low Channel",
                statusText = if (systemHealth.isUrgentLowChannelHealthy) {
                    "High priority · DND bypass ready"
                } else {
                    "Importance lowered — alarms may be silent!"
                },
                statusColor = if (systemHealth.isUrgentLowChannelHealthy) okColor else dangerColor,
                actionLabel = if (systemHealth.isUrgentLowChannelHealthy) "CHANNEL" else "FIX",
                onAction = onOpenUrgentLowChannelSettings,
            )

            HorizontalDivider(color = theme.hairline)

            ReliabilityRow(
                icon = Icons.Default.NotificationsActive,
                title = "Standard Alerts Channel",
                statusText = if (systemHealth.isStandardAlarmChannelHealthy) {
                    "High priority · High / Low / No-Data"
                } else {
                    "Importance lowered — alerts may be silent!"
                },
                statusColor = if (systemHealth.isStandardAlarmChannelHealthy) okColor else dangerColor,
                actionLabel = if (systemHealth.isStandardAlarmChannelHealthy) "CHANNEL" else "FIX",
                onAction = onOpenStandardChannelSettings,
            )
        }
    }
}

@Composable
private fun ReliabilityRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    statusText: String,
    statusColor: androidx.compose.ui.graphics.Color,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    val theme = LocalNeonTheme.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(statusColor.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(15.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = theme.ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = statusText,
                color = statusColor,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }

        if (actionLabel != null) {
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = statusColor),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Text(
                    text = actionLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.6.sp,
                )
            }
        }
    }
}

@Composable
private fun SelectionChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = LocalNeonTheme.current
    val containerColor = if (selected) theme.accent.copy(alpha = 0.18f) else theme.canvas
    val borderColor = if (selected) theme.accent else theme.hairline
    val textColor = if (selected) glucoseSelectedChipTextColor(theme) else glucoseMutedInk(theme)

    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .height(38.dp)
            .semantics {
                contentDescription = "$label${if (selected) ", selected" else ""}"
            },
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = textColor,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun resolveSoundDisplayName(
    soundUri: String?,
    defaultLabel: String,
): String {
    val context = LocalContext.current
    return remember(soundUri, defaultLabel) {
        val clean = soundUri?.trim()?.takeIf { it.isNotBlank() } ?: return@remember defaultLabel
        runCatching {
            val uri = clean.toUri()
            RingtoneManager.getRingtone(context, uri)
                ?.getTitle(context)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: "Custom Sound"
    }
}

internal fun formatPollingIntervalLabel(seconds: Int): String = when {
    seconds < 120 -> "${seconds}s"
    seconds % 60 == 0 -> "${seconds / 60}m"
    else -> "${seconds}s"
}

private fun buildRingtonePickerIntent(
    title: String,
    existingUriString: String?,
    defaultUri: Uri?,
): Intent {
    val existingUri = existingUriString?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
        runCatching { raw.toUri() }.getOrNull()
    } ?: defaultUri

    return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
        putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, defaultUri)
        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
    }
}

private fun extractPickedRingtoneUri(data: Intent?): Uri? {
    if (data == null) return null
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
    }
}

@Preview(name = "Glucose Settings — Steve Light", showSystemUi = true)
@Composable
private fun GlucoseSettingsStevePreview() {
    val alex = GlucoseSubject.other("Alex")
    val sampleAccounts = listOf(
        GlucoseAccountItemUi(
            account = GlucoseAccount.self(
                thresholds = AlarmRule(highThreshold = 185, lowThreshold = 70, urgentLowThreshold = 55),
                nightscout = NightscoutFallbackSettings(enabled = true, baseUrl = "https://self.ns.example.com"),
            ),
            hasShareCredentials = true,
            hasNightscoutSecret = true,
        ),
        GlucoseAccountItemUi(
            account = GlucoseAccount.other(
                displayName = "Alex",
                id = "acct_alex",
                thresholds = AlarmRule(highThreshold = 210, lowThreshold = 75, urgentLowThreshold = 60),
            ),
            hasShareCredentials = true,
        ),
    )
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        GlucoseSettingsScreen(
            uiState = GlucoseUiState(
                isLoading = false,
                rule = AlarmRule(highThreshold = 185, lowThreshold = 70, urgentLowThreshold = 55, noDataTimeoutMinutes = 20),
                snoozeMinutes = 15,
                pollingIntervalSeconds = 90,
                alarmSounds = GlucoseAlarmSounds(
                    urgentLowSoundUri = "content://media/internal/audio/media/42",
                    standardAlarmSoundUri = null,
                ),
                systemHealth = GlucoseSystemHealth(
                    isBatteryOptimizationExempt = false,
                    canScheduleExactAlarms = true,
                    isUrgentLowChannelHealthy = true,
                    isStandardAlarmChannelHealthy = true,
                ),
                hasCredentials = true,
                configuredUsername = "parent@example.com",
                activeSubject = alex,
                knownSubjects = listOf(GlucoseSubject.self(), alex),
                accounts = sampleAccounts,
            ),
            onBack = {},
            onSelectSelfSubject = {},
            onSaveOtherSubject = { _, _ -> },
            onSelectSubject = {},
            onUpdateUrgentLowSoundUri = {},
            onUpdateStandardAlarmSoundUri = {},
            onTestUrgentLowAlarm = {},
            onTestStandardAlarm = {},
            onUpdateSnoozeMinutes = {},
            onUpdatePollingIntervalSeconds = {},
            onToggleAlarmsEnabled = {},
            onEditThresholds = {},
            onConfigureCredentials = {},
            onToggleNightscoutEnabled = {},
            onConfigureNightscout = {},
            onRetryNightscoutTest = {},
            onDismissNightscoutTokenReentryHint = {},
            onRequestBatteryOptimization = {},
            onOpenExactAlarmSettings = {},
            onOpenUrgentLowChannelSettings = {},
            onOpenStandardChannelSettings = {},
        )
    }
}

@Preview(name = "Glucose Settings — Pilot Dark", showSystemUi = true)
@Composable
private fun GlucoseSettingsPilotPreview() {
    val sampleAccounts = listOf(
        GlucoseAccountItemUi(
            account = GlucoseAccount.self(),
            hasShareCredentials = true,
        ),
        GlucoseAccountItemUi(
            account = GlucoseAccount.other(
                displayName = "Maya",
                id = "acct_maya",
                enabled = false,
            ),
            hasShareCredentials = false,
        ),
    )
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        GlucoseSettingsScreen(
            uiState = GlucoseUiState(
                isLoading = false,
                rule = AlarmRule(),
                snoozeMinutes = 30,
                pollingIntervalSeconds = 60,
                alarmSounds = GlucoseAlarmSounds(),
                systemHealth = GlucoseSystemHealth(),
                hasCredentials = true,
                configuredUsername = "runner@neon.ascent",
                accounts = sampleAccounts,
            ),
            onBack = {},
            onSelectSelfSubject = {},
            onSaveOtherSubject = { _, _ -> },
            onSelectSubject = {},
            onUpdateUrgentLowSoundUri = {},
            onUpdateStandardAlarmSoundUri = {},
            onTestUrgentLowAlarm = {},
            onTestStandardAlarm = {},
            onUpdateSnoozeMinutes = {},
            onUpdatePollingIntervalSeconds = {},
            onToggleAlarmsEnabled = {},
            onEditThresholds = {},
            onConfigureCredentials = {},
            onToggleNightscoutEnabled = {},
            onConfigureNightscout = {},
            onRetryNightscoutTest = {},
            onDismissNightscoutTokenReentryHint = {},
            onRequestBatteryOptimization = {},
            onOpenExactAlarmSettings = {},
            onOpenUrgentLowChannelSettings = {},
            onOpenStandardChannelSettings = {},
        )
    }
}
