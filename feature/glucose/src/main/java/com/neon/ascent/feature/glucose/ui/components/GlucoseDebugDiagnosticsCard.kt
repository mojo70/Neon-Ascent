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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmDecision
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.alarm.NotificationPriority
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import com.neon.ascent.feature.glucose.ui.GlucoseAccountItemUi
import com.neon.ascent.feature.glucose.ui.GlucoseReliabilityStatus
import com.neon.ascent.feature.glucose.ui.GlucoseUiState

/**
 * Lightweight, debug-only validation panel shown on [com.neon.ascent.feature.glucose.ui.GlucoseScreen]
 * when `BuildConfig.DEBUG` is enabled.
 *
 * Exposes:
 * - Force poll trigger
 * - Current [AlarmDecision] for the active subject
 * - Last successful poll timestamp and active source per configured account (strictly isolated)
 */
@Composable
internal fun GlucoseDebugDiagnosticsCard(
    uiState: GlucoseUiState,
    nowMillis: Long,
    onForcePoll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = LocalNeonTheme.current
    val mutedInk = glucoseMutedInk(theme)
    val accentTextColor = glucoseSelectedChipTextColor(theme)
    val decisionSummary = formatAlarmDecisionDebugSummary(uiState.alarmDecision)
    val decisionMessage = uiState.alarmDecision?.message?.takeIf { it.isNotBlank() }
    val sourceLabel = uiState.activeSource?.name ?: "NONE"
    val subjectKind = uiState.activeSubject.type.name

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = theme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, theme.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.BugReport,
                        contentDescription = null,
                        tint = accentTextColor,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "DEBUG // VALIDATION",
                        color = mutedInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.1.sp,
                    )
                }

                OutlinedButton(
                    onClick = onForcePoll,
                    enabled = !uiState.isRefreshing,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.7f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .semantics {
                            contentDescription = if (uiState.isRefreshing) {
                                "Force polling glucose accounts"
                            } else {
                                "Force poll glucose accounts now"
                            }
                        },
                ) {
                    if (uiState.isRefreshing) {
                        CircularProgressIndicator(
                            color = accentTextColor,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "POLLING",
                            color = accentTextColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = accentTextColor,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "FORCE POLL",
                            color = accentTextColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 0.6.sp,
                        )
                    }
                }
            }

            HorizontalDivider(color = theme.hairline)

            // Current AlarmDecision (active subject)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "ALARM DECISION (${uiState.activeSubject.resolvedDisplayName} · $subjectKind)",
                    color = mutedInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = decisionSummary,
                    color = theme.ink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                )
                if (decisionMessage != null) {
                    Text(
                        text = "msg: $decisionMessage",
                        color = mutedInk,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "following=${if (uiState.isFollowing) "ON" else "OFF"} · src=$sourceLabel · status=${uiState.reliabilityStatus.name}",
                    color = mutedInk,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            HorizontalDivider(color = theme.hairline)

            // Per-account last successful poll timestamps
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "LAST SUCCESSFUL POLL PER ACCOUNT",
                    color = mutedInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                )

                if (uiState.accounts.isNotEmpty()) {
                    uiState.accounts.forEach { item ->
                        DebugAccountPollRow(
                            item = item,
                            nowMillis = nowMillis,
                        )
                    }
                } else {
                    val pollText = formatDebugPollTimestamp(
                        epochMillis = uiState.lastSuccessfulPollMillis,
                        nowMillis = nowMillis,
                    )
                    Text(
                        text = "${uiState.activeSubject.resolvedDisplayName} ($subjectKind) · $pollText · src=$sourceLabel",
                        color = theme.ink,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DebugAccountPollRow(
    item: GlucoseAccountItemUi,
    nowMillis: Long,
) {
    val theme = LocalNeonTheme.current
    val mutedInk = glucoseMutedInk(theme)
    val accentTextColor = glucoseSelectedChipTextColor(theme)
    val account = item.account
    val kind = if (account.isSelf) "SELF" else "OTHER"
    val enabledTag = if (account.enabled) "ON" else "OFF"
    val pollText = formatDebugPollTimestamp(
        epochMillis = item.lastSuccessfulPollMillis,
        nowMillis = nowMillis,
    )
    val sourceTag = item.activeSource?.name ?: "—"
    val fallbackTag = formatNightscoutFallbackDebugTag(item.nightscoutFallbackStatus)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = theme.canvas,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, theme.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${account.resolvedDisplayName} ($kind)",
                    color = theme.ink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "[$enabledTag] · $sourceTag",
                    color = if (account.enabled) accentTextColor else mutedInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Text(
                text = buildString {
                    append("Last poll: ")
                    append(pollText)
                    if (fallbackTag != null) {
                        append(" · ")
                        append(fallbackTag)
                    }
                },
                color = mutedInk,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Preview(name = "Glucose Debug Diagnostics (Cyber)")
@Composable
private fun GlucoseDebugDiagnosticsCardPreview() {
    val now = 1_766_599_200_000L
    val selfAccount = GlucoseAccount.self(createdAt = now - 86_400_000L)
    val otherAccount = GlucoseAccount.other(displayName = "Alex", createdAt = now - 43_200_000L)
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        GlucoseDebugDiagnosticsCard(
            uiState = GlucoseUiState(
                isLoading = false,
                isFollowing = true,
                activeSubject = GlucoseSubject.self(),
                activeSource = GlucoseDataSource.SHARE,
                reliabilityStatus = GlucoseReliabilityStatus.HEALTHY,
                alarmDecision = AlarmDecision(
                    state = AlarmState.Active(
                        reason = AlarmReason.LOW,
                        since = now - 2 * 60_000L,
                    ),
                    shouldNotify = true,
                    message = "Glucose low: 64 mg/dL",
                    notificationPriority = NotificationPriority.HIGH,
                ),
                accounts = listOf(
                    GlucoseAccountItemUi(
                        account = selfAccount,
                        hasShareCredentials = true,
                        lastSuccessfulPollMillis = now - 90_000L,
                        activeSource = GlucoseDataSource.SHARE,
                    ),
                    GlucoseAccountItemUi(
                        account = otherAccount,
                        hasShareCredentials = true,
                        lastSuccessfulPollMillis = now - 6 * 60_000L,
                        activeSource = GlucoseDataSource.NIGHTSCOUT,
                        nightscoutFallbackStatus = NightscoutFallbackStatus.Succeeded(
                            readingCount = 12,
                            atMillis = now - 6 * 60_000L,
                        ),
                    ),
                ),
            ),
            nowMillis = now,
            onForcePoll = {},
        )
    }
}
