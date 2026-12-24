package com.neon.ascent.feature.glucose.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.People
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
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
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.data.glucose.NightscoutSource
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.feature.glucose.ui.GlucoseAccountItemUi
import com.neon.ascent.feature.glucose.ui.NightscoutConnectionState

private val STALE_THRESHOLD_OPTIONS_MINUTES = listOf(5, 10, 15, 30)

/**
 * Multi-account Dexcom Share management card for Glucose Settings.
 *
 * Renders the list of configured [GlucoseAccount]s (`SELF` highlighted first, followed by named
 * `OTHER` accounts), supports enabling/disabling polling per account, and launches add, edit,
 * and remove flows. Adapts automatically to both Steve Light and Pilot Dark via [LocalNeonTheme].
 */
@Composable
internal fun GlucoseAccountsCard(
    accounts: List<GlucoseAccountItemUi>,
    onAddClick: () -> Unit,
    onEditClick: (GlucoseAccountItemUi) -> Unit,
    onDeleteClick: (GlucoseAccountItemUi) -> Unit,
    onToggleEnabled: (accountId: String, enabled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showDebugDiagnostics: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val theme = LocalNeonTheme.current
    val mutedInk = glucoseMutedInk(theme)
    val accentTextColor = glucoseSelectedChipTextColor(theme)
    val canAddMore = accounts.size < GlucoseAccount.MAX_ACCOUNTS

    Surface(
        modifier = modifier.fillMaxWidth(),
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
                        imageVector = Icons.Default.People,
                        contentDescription = null,
                        tint = accentTextColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "SHARE // ACCOUNTS",
                        color = mutedInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.2.sp,
                    )
                    Surface(
                        color = theme.canvas,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, theme.hairline),
                    ) {
                        Text(
                            text = "${accounts.size}/${GlucoseAccount.MAX_ACCOUNTS}",
                            color = mutedInk,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                OutlinedButton(
                    onClick = onAddClick,
                    enabled = canAddMore,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (canAddMore) theme.accent.copy(alpha = 0.7f) else theme.hairline,
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = accentTextColor,
                        disabledContentColor = mutedInk,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (canAddMore) "ADD" else "LIMIT",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                    )
                }
            }

            if (accounts.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = theme.canvas,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, theme.hairline),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "No Share accounts configured yet.",
                            color = theme.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = "Add your own (SELF) or one or more followed (OTHER) Dexcom Share accounts with independent thresholds and optional Nightscout fallback.",
                            color = mutedInk,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Button(
                            onClick = onAddClick,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = theme.accent,
                                contentColor = theme.surface,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "ADD SHARE ACCOUNT",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.8.sp,
                            )
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    accounts.forEach { item ->
                        GlucoseAccountRow(
                            item = item,
                            onEdit = { onEditClick(item) },
                            onDelete = { onDeleteClick(item) },
                            onToggleEnabled = { enabled ->
                                onToggleEnabled(item.account.id, enabled)
                            },
                            showDebugDiagnostics = showDebugDiagnostics,
                            nowMillis = nowMillis,
                        )
                    }
                }
            }

            Text(
                text = "At most one SELF account. Readings, alarms, and Nightscout fallback stay strictly isolated per account.",
                color = mutedInk,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun GlucoseAccountRow(
    item: GlucoseAccountItemUi,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    showDebugDiagnostics: Boolean = false,
    nowMillis: Long = System.currentTimeMillis(),
) {
    val theme = LocalNeonTheme.current
    val mutedInk = glucoseMutedInk(theme)
    val accentTextColor = glucoseSelectedChipTextColor(theme)
    val account = item.account
    val okColor = glucoseZoneColor(GlucoseZone.IN_RANGE, theme)
    val warnColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
    val dangerColor = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)

    val borderColor = if (account.isSelf) {
        theme.accent.copy(alpha = 0.55f)
    } else {
        theme.hairline
    }

    val needsCreds = !item.hasShareCredentials || account.shareCredentialsReentryPending
    val shareStatusText = when {
        account.shareCredentialsReentryPending -> "Share: re-enter credentials"
        item.hasShareCredentials -> "Share: configured"
        else -> "Share: credentials needed"
    }
    val shareStatusColor = if (needsCreds) warnColor else okColor

    val thresholdsText = if (account.thresholds.enabled) {
        "Alarms: ${account.thresholds.urgentLowThreshold} / ${account.thresholds.lowThreshold}–${account.thresholds.highThreshold} mg/dL"
    } else {
        "Alarms: disabled"
    }

    val nightscoutText = when {
        account.nightscout.isActive -> {
            val host = NightscoutSource.redactUrl(account.nightscout.baseUrl)
            if (account.nightscoutTokenReentryPending && !item.hasNightscoutSecret) {
                "Nightscout: $host (token needed)"
            } else {
                "Nightscout: $host (${account.nightscout.clampedStaleThresholdMinutes}m stale)"
            }
        }

        account.nightscout.isConfigured -> "Nightscout: paused (${NightscoutSource.redactUrl(account.nightscout.baseUrl)})"
        else -> "Nightscout: off"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.canvas,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (account.isSelf) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (account.isSelf) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .background(theme.accent, RoundedCornerShape(2.dp)),
                        )
                    }
                    Text(
                        text = account.resolvedDisplayName,
                        color = theme.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        color = if (account.isSelf) {
                            theme.accent.copy(alpha = 0.16f)
                        } else {
                            theme.surface
                        },
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(
                            1.dp,
                            if (account.isSelf) theme.accent.copy(alpha = 0.55f) else theme.hairline,
                        ),
                    ) {
                        Text(
                            text = if (account.isSelf) "SELF · PRIMARY" else "OTHER",
                            color = if (account.isSelf) accentTextColor else mutedInk,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.6.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                Switch(
                    checked = account.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.semantics {
                        contentDescription = "Toggle polling for ${account.resolvedDisplayName}"
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = theme.surface,
                        checkedTrackColor = theme.accent,
                        uncheckedThumbColor = mutedInk,
                        uncheckedTrackColor = theme.surface,
                        uncheckedBorderColor = theme.hairline,
                    ),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = if (account.enabled) shareStatusText else "$shareStatusText · Polling paused",
                    color = if (account.enabled) shareStatusColor else mutedInk,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = thresholdsText,
                    color = mutedInk,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = nightscoutText,
                    color = mutedInk,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showDebugDiagnostics) {
                    val pollText = formatDebugPollTimestamp(
                        epochMillis = item.lastSuccessfulPollMillis,
                        nowMillis = nowMillis,
                    )
                    val sourceLabel = item.activeSource?.name ?: "—"
                    Text(
                        text = "Last poll: $pollText · Src: $sourceLabel",
                        color = accentTextColor,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(color = theme.hairline)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = "Remove ${account.resolvedDisplayName} Share account"
                    },
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = null,
                        tint = dangerColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "REMOVE",
                        color = dangerColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.6.sp,
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                OutlinedButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, theme.hairline),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.ink),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "Edit ${account.resolvedDisplayName} Share account"
                        },
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = accentTextColor,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "EDIT",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.6.sp,
                    )
                }
            }
        }
    }
}

/**
 * Add / Edit dialog for a single [GlucoseAccount], covering subject (`SELF` vs `OTHER` + name),
 * encrypted Dexcom Share credentials, per-account alarm thresholds, and optional Nightscout fallback.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GlucoseAccountEditorDialog(
    editingItem: GlucoseAccountItemUi?,
    hasExistingSelfAccount: Boolean,
    mutationError: String?,
    nightscoutTestState: NightscoutConnectionState,
    onTestNightscout: (accountId: String?, baseUrl: String, apiSecretInput: String?, clearSecret: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (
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
    ) -> Unit,
) {
    val theme = LocalNeonTheme.current
    val isEditing = editingItem != null
    val editingAccount = editingItem?.account
    val selfOccupiedByAnother = hasExistingSelfAccount && editingAccount?.isSelf != true

    var subject by remember(editingAccount?.id) {
        mutableStateOf(
            editingAccount?.subject ?: if (selfOccupiedByAnother) {
                GlucoseSubjectType.OTHER
            } else {
                GlucoseSubjectType.SELF
            }
        )
    }
    var displayName by remember(editingAccount?.id) {
        mutableStateOf(
            if (editingAccount?.subject == GlucoseSubjectType.OTHER) {
                editingAccount.resolvedDisplayName
            } else {
                ""
            }
        )
    }
    var enabled by remember(editingAccount?.id) {
        mutableStateOf(editingAccount?.enabled ?: true)
    }

    var shareUsername by remember(editingAccount?.id) {
        mutableStateOf(editingItem?.shareUsername.orEmpty())
    }
    var sharePassword by remember(editingAccount?.id) {
        mutableStateOf("")
    }
    var showSharePassword by remember { mutableStateOf(false) }
    var clearShareCreds by remember(editingAccount?.id) { mutableStateOf(false) }

    val initialRule = editingAccount?.thresholds ?: AlarmRule()
    var alarmsEnabled by remember(editingAccount?.id) { mutableStateOf(initialRule.enabled) }
    var highText by remember(editingAccount?.id) { mutableStateOf(initialRule.highThreshold.toString()) }
    var lowText by remember(editingAccount?.id) { mutableStateOf(initialRule.lowThreshold.toString()) }
    var urgentLowText by remember(editingAccount?.id) { mutableStateOf(initialRule.urgentLowThreshold.toString()) }
    var noDataText by remember(editingAccount?.id) { mutableStateOf(initialRule.noDataTimeoutMinutes.toString()) }

    val initialNs = editingAccount?.nightscout ?: NightscoutFallbackSettings()
    var nsEnabled by remember(editingAccount?.id) { mutableStateOf(initialNs.enabled) }
    var nsUrl by remember(editingAccount?.id) { mutableStateOf(initialNs.baseUrl) }
    var nsSecret by remember(editingAccount?.id) { mutableStateOf("") }
    var showNsSecret by remember { mutableStateOf(false) }
    var clearNsSecret by remember(editingAccount?.id) { mutableStateOf(false) }
    var nsStaleMinutes by remember(editingAccount?.id) {
        mutableIntStateOf(initialNs.clampedStaleThresholdMinutes)
    }

    var localError by remember(editingAccount?.id) { mutableStateOf<String?>(null) }

    val mutedInk = glucoseMutedInk(theme)
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = theme.ink,
        unfocusedTextColor = theme.ink,
        focusedBorderColor = theme.accent,
        unfocusedBorderColor = theme.hairline,
        focusedLabelColor = glucoseSelectedChipTextColor(theme),
        unfocusedLabelColor = mutedInk,
        cursorColor = theme.accent,
    )

    val dangerColor = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
    val okColor = glucoseZoneColor(GlucoseZone.IN_RANGE, theme)
    val warnColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = theme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, theme.hairline),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isEditing) "EDIT SHARE ACCOUNT" else "ADD SHARE ACCOUNT",
                        color = theme.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp,
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = theme.inkMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // 1. Subject choice + Name
                EditorSectionLabel("SUBJECT")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AccountChoiceChip(
                        label = "SELF (YOU)",
                        selected = subject == GlucoseSubjectType.SELF,
                        enabled = !selfOccupiedByAnother,
                        onClick = {
                            subject = GlucoseSubjectType.SELF
                            localError = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                    AccountChoiceChip(
                        label = "OTHER",
                        selected = subject == GlucoseSubjectType.OTHER,
                        enabled = true,
                        onClick = {
                            subject = GlucoseSubjectType.OTHER
                            localError = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (selfOccupiedByAnother) {
                    Text(
                        text = "A SELF account already exists. Edit or remove it to assign SELF elsewhere.",
                        color = theme.inkMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                if (subject == GlucoseSubjectType.OTHER) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = {
                            displayName = it
                            localError = null
                        },
                        label = { Text("Display name (required)", fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                        placeholder = { Text("e.g. Maya, Alex, Mom", fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Enable polling for this account",
                        color = theme.ink,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = theme.surface,
                            checkedTrackColor = theme.accent,
                            uncheckedThumbColor = theme.inkMuted,
                            uncheckedTrackColor = theme.canvas,
                            uncheckedBorderColor = theme.hairline,
                        ),
                    )
                }

                HorizontalDivider(color = theme.hairline)

                // 2. Dexcom Share Credentials
                EditorSectionLabel("DEXCOM SHARE CREDENTIALS")
                OutlinedTextField(
                    value = shareUsername,
                    onValueChange = {
                        shareUsername = it
                        clearShareCreds = false
                        localError = null
                    },
                    label = { Text("Share username", fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = sharePassword,
                    onValueChange = {
                        sharePassword = it
                        clearShareCreds = false
                        localError = null
                    },
                    label = {
                        Text(
                            text = if (editingItem?.hasShareCredentials == true) {
                                "Share password (blank keeps saved)"
                            } else {
                                "Share password"
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showSharePassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showSharePassword = !showSharePassword }) {
                            Icon(
                                imageVector = if (showSharePassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showSharePassword) "Hide password" else "Show password",
                                tint = theme.inkMuted,
                            )
                        }
                    },
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (editingItem?.hasShareCredentials == true) {
                    TextButton(
                        onClick = {
                            clearShareCreds = !clearShareCreds
                            if (clearShareCreds) {
                                shareUsername = ""
                                sharePassword = ""
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (clearShareCreds) "WILL CLEAR SAVED SHARE CREDENTIALS (TAP TO UNDO)" else "CLEAR SAVED SHARE CREDENTIALS",
                            color = if (clearShareCreds) dangerColor else theme.inkMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                HorizontalDivider(color = theme.hairline)

                // 3. Per-Account Thresholds
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EditorSectionLabel("PER-ACCOUNT THRESHOLDS")
                    Switch(
                        checked = alarmsEnabled,
                        onCheckedChange = { alarmsEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = theme.surface,
                            checkedTrackColor = theme.accent,
                            uncheckedThumbColor = theme.inkMuted,
                            uncheckedTrackColor = theme.canvas,
                            uncheckedBorderColor = theme.hairline,
                        ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = highText,
                        onValueChange = { highText = it.filter(Char::isDigit) },
                        label = { Text("High (mg/dL)", fontFamily = FontFamily.Monospace, fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = lowText,
                        onValueChange = { lowText = it.filter(Char::isDigit) },
                        label = { Text("Low (mg/dL)", fontFamily = FontFamily.Monospace, fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = urgentLowText,
                        onValueChange = { urgentLowText = it.filter(Char::isDigit) },
                        label = { Text("Urgent Low", fontFamily = FontFamily.Monospace, fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = noDataText,
                        onValueChange = { noDataText = it.filter(Char::isDigit) },
                        label = { Text("No-Data (min)", fontFamily = FontFamily.Monospace, fontSize = 10.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = fieldColors,
                        modifier = Modifier.weight(1f),
                    )
                }

                HorizontalDivider(color = theme.hairline)

                // 4. Optional Per-Account Nightscout Fallback
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EditorSectionLabel("OPTIONAL NIGHTSCOUT FALLBACK")
                    Switch(
                        checked = nsEnabled,
                        onCheckedChange = { nsEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = theme.surface,
                            checkedTrackColor = theme.accent,
                            uncheckedThumbColor = theme.inkMuted,
                            uncheckedTrackColor = theme.canvas,
                            uncheckedBorderColor = theme.hairline,
                        ),
                    )
                }

                OutlinedTextField(
                    value = nsUrl,
                    onValueChange = {
                        nsUrl = it
                        localError = null
                    },
                    label = { Text("Nightscout URL (optional)", fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                    placeholder = { Text("https://my-site.herokuapp.com", fontFamily = FontFamily.Monospace, fontSize = 11.sp) },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = nsSecret,
                    onValueChange = {
                        nsSecret = it
                        clearNsSecret = false
                    },
                    label = {
                        Text(
                            text = if (editingItem?.hasNightscoutSecret == true) {
                                "API Secret / Token (blank keeps saved)"
                            } else {
                                "API Secret or Access Token (optional)"
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showNsSecret) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showNsSecret = !showNsSecret }) {
                            Icon(
                                imageVector = if (showNsSecret) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showNsSecret) "Hide token" else "Show token",
                                tint = theme.inkMuted,
                            )
                        }
                    },
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (editingItem?.hasNightscoutSecret == true) {
                    TextButton(
                        onClick = {
                            clearNsSecret = !clearNsSecret
                            if (clearNsSecret) nsSecret = ""
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (clearNsSecret) "WILL CLEAR NIGHTSCOUT TOKEN (TAP TO UNDO)" else "CLEAR SAVED NIGHTSCOUT TOKEN",
                            color = if (clearNsSecret) dangerColor else theme.inkMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                if (nsUrl.isNotBlank() || nsEnabled) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "STALE FALLBACK THRESHOLD",
                            color = theme.inkMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            STALE_THRESHOLD_OPTIONS_MINUTES.forEach { mins ->
                                AccountChoiceChip(
                                    label = "${mins}m",
                                    selected = nsStaleMinutes == mins,
                                    enabled = true,
                                    onClick = { nsStaleMinutes = mins },
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                onTestNightscout(
                                    editingAccount?.id,
                                    nsUrl,
                                    nsSecret.takeIf { it.isNotBlank() },
                                    clearNsSecret,
                                )
                            },
                            enabled = nsUrl.isNotBlank() && nightscoutTestState !is NightscoutConnectionState.Testing,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, theme.hairline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = theme.ink),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (nightscoutTestState is NightscoutConnectionState.Testing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = theme.accent,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "TESTING NIGHTSCOUT...",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                )
                            } else {
                                Text(
                                    text = "TEST NIGHTSCOUT CONNECTION",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }

                        when (nightscoutTestState) {
                            is NightscoutConnectionState.Reachable -> Text(
                                text = "Connected (${nightscoutTestState.readingCount} recent entries)",
                                color = okColor,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )

                            is NightscoutConnectionState.Unauthorized -> Text(
                                text = nightscoutTestState.detail,
                                color = dangerColor,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )

                            is NightscoutConnectionState.InvalidUrl -> Text(
                                text = nightscoutTestState.detail,
                                color = warnColor,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )

                            is NightscoutConnectionState.Unreachable -> Text(
                                text = nightscoutTestState.detail,
                                color = dangerColor,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )

                            NightscoutConnectionState.Idle,
                            NightscoutConnectionState.Testing,
                            -> Unit
                        }
                    }
                }

                val effectiveError = localError ?: mutationError
                if (effectiveError != null) {
                    Surface(
                        color = dangerColor.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, dangerColor.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = dangerColor,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = effectiveError,
                                color = dangerColor,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "CANCEL",
                            color = theme.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val cleanName = displayName.trim()
                            if (subject == GlucoseSubjectType.OTHER && cleanName.isBlank()) {
                                localError = "Enter a display name for this person."
                                return@Button
                            }
                            val high = highText.toIntOrNull()
                            val low = lowText.toIntOrNull()
                            val urgentLow = urgentLowText.toIntOrNull()
                            val noData = noDataText.toIntOrNull()
                            if (high == null || low == null || urgentLow == null || noData == null) {
                                localError = "Enter valid numeric alarm thresholds."
                                return@Button
                            }
                            if (urgentLow < 1 || low < urgentLow || high <= low || noData < 1) {
                                localError = "Thresholds must satisfy 1 <= Urgent Low <= Low < High."
                                return@Button
                            }

                            val hasUsername = shareUsername.trim().isNotBlank()
                            val hasPassword = sharePassword.isNotBlank()
                            val keepExistingCreds = editingItem?.hasShareCredentials == true &&
                                !clearShareCreds && !hasPassword &&
                                (shareUsername.trim() == editingItem.shareUsername.orEmpty())
                            if (!keepExistingCreds && !clearShareCreds && (hasUsername != hasPassword)) {
                                localError = "Enter both Share username and password, or leave password blank to keep saved credentials."
                                return@Button
                            }

                            localError = null
                            onSave(
                                editingAccount?.id,
                                subject,
                                if (subject == GlucoseSubjectType.SELF) null else cleanName,
                                enabled,
                                if (keepExistingCreds) null else shareUsername.trim().takeIf { it.isNotBlank() },
                                if (keepExistingCreds) null else sharePassword.takeIf { it.isNotBlank() },
                                clearShareCreds,
                                AlarmRule(
                                    highThreshold = high,
                                    lowThreshold = low,
                                    urgentLowThreshold = urgentLow,
                                    noDataTimeoutMinutes = noData,
                                    enabled = alarmsEnabled,
                                ),
                                NightscoutFallbackSettings(
                                    enabled = nsEnabled && nsUrl.trim().isNotBlank(),
                                    baseUrl = nsUrl.trim(),
                                    staleThresholdMinutes = nsStaleMinutes,
                                ),
                                nsSecret.trim().takeIf { it.isNotBlank() },
                                clearNsSecret,
                            )
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = theme.accent,
                            contentColor = theme.surface,
                        ),
                    ) {
                        Text(
                            text = if (isEditing) "SAVE ACCOUNT" else "ADD ACCOUNT",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.8.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Confirmation dialog before deleting a [GlucoseAccount] and wiping its encrypted credentials.
 */
@Composable
internal fun DeleteGlucoseAccountDialog(
    account: GlucoseAccount,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val dangerColor = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
    val label = if (account.isSelf) "You (SELF)" else account.resolvedDisplayName

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = theme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, dangerColor.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "REMOVE SHARE ACCOUNT?",
                    color = dangerColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                )
                Text(
                    text = "Remove $label from active polling and permanently clear its saved Dexcom Share and Nightscout credentials from this device?",
                    color = theme.ink,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = "CANCEL",
                            color = theme.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onConfirmDelete,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = dangerColor,
                            contentColor = theme.surface,
                        ),
                    ) {
                        Text(
                            text = "REMOVE",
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
private fun EditorSectionLabel(text: String) {
    val theme = LocalNeonTheme.current
    Text(
        text = text,
        color = glucoseMutedInk(theme),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        letterSpacing = 1.sp,
    )
}

@Composable
private fun AccountChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = LocalNeonTheme.current
    val mutedInk = glucoseMutedInk(theme)
    val selectedTextColor = glucoseSelectedChipTextColor(theme)
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        color = when {
            !enabled -> theme.canvas.copy(alpha = 0.5f)
            selected -> theme.accent.copy(alpha = 0.16f)
            else -> theme.canvas
        },
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = when {
                !enabled -> theme.hairline.copy(alpha = 0.5f)
                selected -> theme.accent
                else -> theme.hairline
            },
        ),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = when {
                    !enabled -> mutedInk.copy(alpha = 0.55f)
                    selected -> selectedTextColor
                    else -> mutedInk
                },
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Preview(name = "Share Accounts — Cyber Dark")
@Composable
private fun GlucoseAccountsCyberPreview() {
    val sampleAccounts = listOf(
        GlucoseAccountItemUi(
            account = GlucoseAccount.self(
                thresholds = AlarmRule(highThreshold = 180, lowThreshold = 70, urgentLowThreshold = 55),
                nightscout = NightscoutFallbackSettings(enabled = true, baseUrl = "https://self.ns.example.com"),
            ),
            hasShareCredentials = true,
            hasNightscoutSecret = true,
        ),
        GlucoseAccountItemUi(
            account = GlucoseAccount.other(
                displayName = "Maya",
                id = "acct_maya",
                thresholds = AlarmRule(highThreshold = 210, lowThreshold = 80, urgentLowThreshold = 60),
            ),
            hasShareCredentials = true,
        ),
    )
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        Box(modifier = Modifier.background(NeonThemeData.cyber().canvas).padding(16.dp)) {
            GlucoseAccountsCard(
                accounts = sampleAccounts,
                onAddClick = {},
                onEditClick = {},
                onDeleteClick = {},
                onToggleEnabled = { _, _ -> },
            )
        }
    }
}

@Preview(name = "Share Accounts — Steve Light")
@Composable
private fun GlucoseAccountsStevePreview() {
    val sampleAccounts = listOf(
        GlucoseAccountItemUi(
            account = GlucoseAccount.self(
                thresholds = AlarmRule(highThreshold = 180, lowThreshold = 70, urgentLowThreshold = 55),
                nightscout = NightscoutFallbackSettings(enabled = true, baseUrl = "https://self.ns.example.com"),
            ),
            hasShareCredentials = true,
            hasNightscoutSecret = true,
        ),
        GlucoseAccountItemUi(
            account = GlucoseAccount.other(
                displayName = "Maya",
                id = "acct_maya",
                thresholds = AlarmRule(highThreshold = 210, lowThreshold = 80, urgentLowThreshold = 60),
            ),
            hasShareCredentials = true,
        ),
    )
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        GlucoseAccountsCard(
            accounts = sampleAccounts,
            onAddClick = {},
            onEditClick = {},
            onDeleteClick = {},
            onToggleEnabled = { _, _ -> },
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Preview(name = "Share Accounts — Pilot Dark")
@Composable
private fun GlucoseAccountsPilotPreview() {
    val sampleAccounts = listOf(
        GlucoseAccountItemUi(
            account = GlucoseAccount.self(
                thresholds = AlarmRule(highThreshold = 180, lowThreshold = 70, urgentLowThreshold = 55),
            ),
            hasShareCredentials = true,
        ),
        GlucoseAccountItemUi(
            account = GlucoseAccount.other(
                displayName = "Alex",
                id = "acct_alex",
                enabled = false,
                nightscout = NightscoutFallbackSettings(enabled = true, baseUrl = "https://alex.ns.example.com"),
            ),
            hasShareCredentials = false,
        ),
    )
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        GlucoseAccountsCard(
            accounts = sampleAccounts,
            onAddClick = {},
            onEditClick = {},
            onDeleteClick = {},
            onToggleEnabled = { _, _ -> },
            modifier = Modifier.padding(16.dp),
        )
    }
}
