package com.neon.ascent.feature.glucose.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.feature.glucose.ui.NightscoutConnectionState

/**
 * Settings card for optional Nightscout fallback configuration under Glucose settings.
 *
 * Dexcom Share remains the primary source; Nightscout is used only when enabled and Share fails
 * or becomes stale beyond the configured threshold.
 */
@Composable
internal fun NightscoutSettingsCard(
    settings: NightscoutFallbackSettings,
    hasSavedSecret: Boolean,
    connectionState: NightscoutConnectionState,
    activeSource: GlucoseDataSource?,
    onToggleEnabled: (Boolean) -> Unit,
    onConfigureClick: () -> Unit,
    onRetryTest: () -> Unit,
    modifier: Modifier = Modifier,
    tokenReentryNeeded: Boolean = false,
    onDismissTokenReentryHint: () -> Unit = {},
) {
    val theme = LocalNeonTheme.current
    val hasError = connectionState is NightscoutConnectionState.Unauthorized ||
        connectionState is NightscoutConnectionState.Unreachable ||
        connectionState is NightscoutConnectionState.InvalidUrl
    val showTokenReentryBanner = tokenReentryNeeded &&
        settings.isConfigured &&
        !hasSavedSecret &&
        !hasError &&
        connectionState !is NightscoutConnectionState.Reachable &&
        connectionState !is NightscoutConnectionState.Testing
    val isActiveFallback = activeSource == GlucoseDataSource.NIGHTSCOUT && settings.isActive

    val statusColor = when {
        hasError -> glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
        showTokenReentryBanner || isActiveFallback -> glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
        settings.isActive -> glucoseZoneColor(GlucoseZone.IN_RANGE, theme)
        else -> theme.inkMuted
    }

    val borderColor = when {
        hasError -> statusColor.copy(alpha = 0.55f)
        showTokenReentryBanner || isActiveFallback -> statusColor.copy(alpha = 0.50f)
        else -> theme.hairline
    }

    val icon = when {
        hasError -> Icons.Default.CloudOff
        connectionState is NightscoutConnectionState.Reachable -> Icons.Default.CloudDone
        else -> Icons.Default.CloudSync
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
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
                    text = "NIGHTSCOUT // FALLBACK",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = settings.isActive,
                        onCheckedChange = { checked ->
                            if (checked && !settings.isConfigured) {
                                onConfigureClick()
                            } else {
                                onToggleEnabled(checked)
                            }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = theme.canvas,
                            checkedTrackColor = theme.accent,
                            uncheckedThumbColor = theme.inkMuted,
                            uncheckedTrackColor = theme.surfaceRaised,
                            uncheckedBorderColor = theme.hairline,
                        ),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onConfigureClick,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier.height(36.dp),
                    ) {
                        Text(
                            text = if (settings.isConfigured) "EDIT" else "SET UP",
                            color = theme.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val primaryLine = when {
                        isActiveFallback -> "ACTIVE FALLBACK · ${NightscoutSource.redactUrl(settings.baseUrl)}"
                        settings.isConfigured -> NightscoutSource.redactUrl(settings.baseUrl)
                        else -> "BACKUP SOURCE — OPTIONAL"
                    }
                    val tokenSummary = if (hasSavedSecret) "Token encrypted" else "No token"
                    val secondaryLine = when {
                        !settings.isConfigured ->
                            "Dexcom Share stays primary. Add Nightscout as a backup if Share stalls."
                        settings.isActive ->
                            "Fallback on Share error or >${settings.clampedStaleThresholdMinutes}m stale · $tokenSummary"
                        else ->
                            "Fallback paused · >${settings.clampedStaleThresholdMinutes}m threshold · $tokenSummary"
                    }

                    Text(
                        text = primaryLine,
                        color = if (isActiveFallback) statusColor else theme.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = secondaryLine,
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            if (showTokenReentryBanner) {
                NightscoutTokenReentryBanner(
                    onEnterToken = onConfigureClick,
                    onDismiss = onDismissTokenReentryHint,
                )
            }

            if (connectionState !is NightscoutConnectionState.Idle) {
                NightscoutConnectionBanner(
                    state = connectionState,
                    onRetry = if (hasError && settings.isConfigured) onRetryTest else null,
                )
            }
        }
    }
}

/**
 * Dialog for editing Nightscout fallback URL, encrypted API secret/token, enable toggle,
 * and optional max Share age threshold before fallback.
 */
@Composable
internal fun NightscoutSettingsDialog(
    initialSettings: NightscoutFallbackSettings,
    hasExistingSecret: Boolean,
    connectionState: NightscoutConnectionState,
    onDismiss: () -> Unit,
    onTestConnection: (baseUrl: String, apiSecretInput: String?, clearSecret: Boolean) -> Unit,
    onSave: (
        baseUrl: String,
        apiSecretInput: String?,
        clearSecret: Boolean,
        enabled: Boolean,
        staleThresholdMinutes: Int,
    ) -> Unit,
    onClearAll: (() -> Unit)? = null,
) {
    val theme = LocalNeonTheme.current
    var url by remember(initialSettings.baseUrl) { mutableStateOf(initialSettings.baseUrl) }
    var apiSecret by remember { mutableStateOf("") }
    var secretVisible by remember { mutableStateOf(false) }
    var clearSavedSecret by remember { mutableStateOf(false) }
    var enabled by remember(initialSettings) {
        mutableStateOf(if (initialSettings.isConfigured) initialSettings.enabled else true)
    }
    var staleMinutesText by remember(initialSettings.staleThresholdMinutes) {
        mutableStateOf(initialSettings.clampedStaleThresholdMinutes.toString())
    }
    var attemptedSubmit by remember { mutableStateOf(false) }

    val trimmedUrl = url.trim()
    val urlValidationError = NightscoutSource.validateBaseUrl(trimmedUrl)
    val parsedStaleMinutes = if (staleMinutesText.isBlank()) {
        NightscoutFallbackSettings.DEFAULT_STALE_THRESHOLD_MINUTES
    } else {
        staleMinutesText.toIntOrNull()
    }
    val staleError = when {
        parsedStaleMinutes == null -> "Enter a valid number of minutes."
        parsedStaleMinutes !in NightscoutFallbackSettings.MIN_STALE_THRESHOLD_MINUTES..
            NightscoutFallbackSettings.MAX_STALE_THRESHOLD_MINUTES ->
            "Max Share age must be between ${NightscoutFallbackSettings.MIN_STALE_THRESHOLD_MINUTES} " +
                "and ${NightscoutFallbackSettings.MAX_STALE_THRESHOLD_MINUTES} minutes."
        else -> null
    }
    val validationError = when {
        !attemptedSubmit -> null
        urlValidationError != null -> urlValidationError
        staleError != null -> staleError
        else -> null
    }

    val isTesting = connectionState is NightscoutConnectionState.Testing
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
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "NIGHTSCOUT FALLBACK",
                    color = theme.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                )

                Text(
                    text = "Backup source only — Dexcom Share stays primary. API secret/token is encrypted locally via Android Keystore and never logged.",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Enable fallback",
                        color = theme.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = theme.canvas,
                            checkedTrackColor = theme.accent,
                            uncheckedThumbColor = theme.inkMuted,
                            uncheckedTrackColor = theme.surfaceRaised,
                            uncheckedBorderColor = theme.hairline,
                        ),
                    )
                }

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = {
                        Text("Nightscout URL", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    },
                    placeholder = {
                        Text(
                            "https://my-site.herokuapp.com",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = theme.inkMuted.copy(alpha = 0.7f),
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = apiSecret,
                    onValueChange = {
                        apiSecret = it
                        if (it.isNotEmpty()) clearSavedSecret = false
                    },
                    label = {
                        Text(
                            "API Secret / Token (optional)",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    },
                    placeholder = {
                        Text(
                            text = when {
                                hasExistingSecret && !clearSavedSecret ->
                                    "Saved securely — leave blank to keep"
                                else -> "API_SECRET or reader-token"
                            },
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = theme.inkMuted.copy(alpha = 0.7f),
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (secretVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { secretVisible = !secretVisible }) {
                            Icon(
                                imageVector = if (secretVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = if (secretVisible) "Hide secret" else "Show secret",
                                tint = theme.inkMuted,
                            )
                        }
                    },
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (hasExistingSecret && apiSecret.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = theme.inkMuted,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (clearSavedSecret) {
                                    "Saved secret will be cleared on Save"
                                } else {
                                    "Secret stored in Keystore"
                                },
                                color = theme.inkMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        TextButton(
                            onClick = { clearSavedSecret = !clearSavedSecret },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = if (clearSavedSecret) "KEEP" else "REMOVE TOKEN",
                                color = if (clearSavedSecret) theme.accent else errorColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = staleMinutesText,
                    onValueChange = { input ->
                        staleMinutesText = input.filter { it.isDigit() }.take(2)
                    },
                    label = {
                        Text(
                            "Max Share age before fallback (min, optional)",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    },
                    supportingText = {
                        Text(
                            text = "Default ${NightscoutFallbackSettings.DEFAULT_STALE_THRESHOLD_MINUTES} min " +
                                "(${NightscoutFallbackSettings.MIN_STALE_THRESHOLD_MINUTES}–" +
                                "${NightscoutFallbackSettings.MAX_STALE_THRESHOLD_MINUTES} min)",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = theme.inkMuted,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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

                if (connectionState !is NightscoutConnectionState.Idle) {
                    NightscoutConnectionBanner(state = connectionState)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (initialSettings.isConfigured && onClearAll != null) {
                        TextButton(
                            onClick = onClearAll,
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

                    OutlinedButton(
                        enabled = !isTesting,
                        onClick = {
                            attemptedSubmit = true
                            if (urlValidationError == null) {
                                onTestConnection(
                                    trimmedUrl,
                                    apiSecret.takeIf { it.isNotBlank() },
                                    clearSavedSecret,
                                )
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(40.dp),
                    ) {
                        Text(
                            text = if (isTesting) "TESTING…" else "TEST SITE",
                            color = theme.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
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
                            attemptedSubmit = true
                            if (urlValidationError == null && staleError == null && parsedStaleMinutes != null) {
                                onSave(
                                    trimmedUrl,
                                    apiSecret.takeIf { it.isNotBlank() },
                                    clearSavedSecret,
                                    enabled,
                                    parsedStaleMinutes,
                                )
                            }
                        },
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
private fun NightscoutConnectionBanner(
    state: NightscoutConnectionState,
    onRetry: (() -> Unit)? = null,
) {
    val theme = LocalNeonTheme.current
    val (accentColor, title, detail) = when (state) {
        NightscoutConnectionState.Idle -> return
        NightscoutConnectionState.Testing -> Triple(
            theme.accent,
            "TESTING NIGHTSCOUT…",
            "Checking /api/v1/entries.json connectivity.",
        )

        is NightscoutConnectionState.Reachable -> Triple(
            glucoseZoneColor(GlucoseZone.IN_RANGE, theme),
            "NIGHTSCOUT REACHABLE",
            if (state.readingCount > 0) {
                "Verified connection (${state.readingCount} recent readings available)."
            } else {
                "Site reachable, but no recent SGV entries were returned."
            },
        )

        is NightscoutConnectionState.Unauthorized -> Triple(
            glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme),
            "AUTHENTICATION FAILED (401)",
            state.detail,
        )

        is NightscoutConnectionState.InvalidUrl -> Triple(
            glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme),
            "INVALID URL",
            state.detail,
        )

        is NightscoutConnectionState.Unreachable -> Triple(
            glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme),
            "SITE UNREACHABLE",
            state.detail,
        )
    }

    Surface(
        color = accentColor.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (state is NightscoutConnectionState.Testing) {
                    CircularProgressIndicator(
                        color = accentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Column {
                    Text(
                        text = title,
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = detail,
                        color = theme.ink,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            if (onRetry != null) {
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "RETRY",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
private fun NightscoutTokenReentryBanner(
    onEnterToken: () -> Unit,
    onDismiss: () -> Unit,
) {
    val theme = LocalNeonTheme.current
    val accentColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)

    Surface(
        color = accentColor.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "RESTORE COMPLETE — CHECK TOKEN",
                color = accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "Nightscout API secret/token is excluded from backups. Re-enter it if your site requires auth, or dismiss for public sites.",
                color = theme.ink,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "DISMISS",
                        color = theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                TextButton(
                    onClick = onEnterToken,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "ENTER TOKEN",
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Preview(name = "Nightscout Card — Pilot (401 Error)")
@Composable
private fun NightscoutSettingsCardPilotPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        NightscoutSettingsCard(
            settings = NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://my-nightscout.herokuapp.com",
                staleThresholdMinutes = 15,
            ),
            hasSavedSecret = true,
            connectionState = NightscoutConnectionState.Unauthorized(
                "Nightscout rejected the API secret or token (HTTP 401). Verify credentials.",
            ),
            activeSource = GlucoseDataSource.SHARE,
            onToggleEnabled = {},
            onConfigureClick = {},
            onRetryTest = {},
        )
    }
}

@Preview(name = "Nightscout Card — Steve Light (Active Fallback)")
@Composable
private fun NightscoutSettingsCardStevePreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        NightscoutSettingsCard(
            settings = NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://my-nightscout.herokuapp.com",
                staleThresholdMinutes = 20,
            ),
            hasSavedSecret = true,
            connectionState = NightscoutConnectionState.Reachable(readingCount = 12),
            activeSource = GlucoseDataSource.NIGHTSCOUT,
            onToggleEnabled = {},
            onConfigureClick = {},
            onRetryTest = {},
        )
    }
}

@Preview(name = "Nightscout Card — Pilot (Post-Restore Token Hint)")
@Composable
private fun NightscoutSettingsCardPostRestorePreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.pilot()) {
        NightscoutSettingsCard(
            settings = NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://my-nightscout.herokuapp.com",
                staleThresholdMinutes = 15,
            ),
            hasSavedSecret = false,
            connectionState = NightscoutConnectionState.Idle,
            activeSource = GlucoseDataSource.SHARE,
            tokenReentryNeeded = true,
            onToggleEnabled = {},
            onConfigureClick = {},
            onRetryTest = {},
        )
    }
}
