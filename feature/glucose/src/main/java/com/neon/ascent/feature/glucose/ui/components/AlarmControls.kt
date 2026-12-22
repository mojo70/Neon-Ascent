package com.neon.ascent.feature.glucose.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmDecision
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.alarm.NotificationPriority
import com.neon.ascent.feature.glucose.ui.GlucoseViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val SNOOZE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")

/**
 * Displays current alarm status, an active-only Snooze action, and the Start/Stop Following toggle.
 */
@Composable
fun AlarmControls(
    alarmDecision: AlarmDecision?,
    isFollowing: Boolean,
    alarmsEnabled: Boolean,
    onStartFollowing: () -> Unit,
    onStopFollowing: () -> Unit,
    onSnooze: (Int) -> Unit,
    modifier: Modifier = Modifier,
    snoozeMinutes: Int = GlucoseViewModel.DEFAULT_SNOOZE_MINUTES,
    hasCredentials: Boolean = true,
    onConfigureCredentials: () -> Unit = {},
    onTestAlarm: () -> Unit = {},
) {
    val theme = LocalNeonTheme.current
    val alarmState = alarmDecision?.state
    val isActiveAlarm = alarmState is AlarmState.Active

    val statusColor = when {
        !alarmsEnabled -> theme.inkMuted
        alarmState is AlarmState.Active -> when (alarmState.reason) {
            AlarmReason.NO_DATA -> glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
            else -> glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
        }

        alarmState is AlarmState.Snoozed -> glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
        else -> glucoseZoneColor(GlucoseZone.IN_RANGE, theme)
    }

    val statusHeadline = when {
        !alarmsEnabled -> "ALARMS DISABLED"
        alarmState is AlarmState.Active -> activeHeadlineFor(alarmState.reason)
        alarmState is AlarmState.Snoozed -> "ALARM SNOOZED"
        else -> "IDLE — NO ACTIVE ALARMS"
    }

    val statusDetail = when {
        !alarmsEnabled -> "Threshold notifications are muted in settings."
        alarmState is AlarmState.Active -> alarmDecision.message.ifBlank {
            "Condition active: ${reasonLabel(alarmState.reason)}"
        }

        alarmState is AlarmState.Snoozed -> {
            val formattedTime = formatSnoozeUntil(alarmState.until)
            "Muted until $formattedTime (${reasonLabel(alarmState.previousReason)})"
        }

        else -> "All monitored thresholds are currently clear."
    }

    val borderColor = if (isActiveAlarm) {
        statusColor.copy(alpha = 0.6f)
    } else {
        theme.hairline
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "ALARM // CONTROLS",
                color = theme.inkMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.2.sp,
            )

            // Alarm status indicator block
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 5.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusHeadline,
                        color = statusColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = statusDetail,
                        color = theme.inkMuted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            // Snooze button — visible only when alarm is Active
            if (isActiveAlarm) {
                Button(
                    onClick = { onSnooze(snoozeMinutes) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .semantics {
                            contentDescription = "Snooze active glucose alarm for $snoozeMinutes minutes"
                        },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = statusColor.copy(alpha = 0.18f),
                        contentColor = statusColor,
                    ),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f)),
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SNOOZE $snoozeMinutes MIN",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                    )
                }
            }

            HorizontalDivider(color = theme.hairline)

            // Start / Stop Following toggle (disabled with explanation if credentials are not set)
            val canToggleFollower = hasCredentials || isFollowing
            val warningColor = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DEXCOM FOLLOWER",
                        color = if (canToggleFollower) theme.ink else theme.inkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            isFollowing -> "Following — background polling active"
                            !hasCredentials -> "Set Dexcom Share credentials to start monitoring"
                            else -> "Stopped — tap to start monitoring"
                        },
                        color = if (!hasCredentials && !isFollowing) warningColor else theme.inkMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Switch(
                    checked = isFollowing,
                    enabled = canToggleFollower,
                    onCheckedChange = { shouldFollow ->
                        if (shouldFollow) onStartFollowing() else onStopFollowing()
                    },
                    modifier = Modifier.semantics {
                        contentDescription = when {
                            isFollowing -> "Dexcom follower active, switch off to stop following"
                            !hasCredentials -> "Dexcom follower disabled until credentials are set"
                            else -> "Dexcom follower stopped, switch on to start following"
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = theme.surface,
                        checkedTrackColor = theme.accent,
                        uncheckedThumbColor = theme.inkMuted,
                        uncheckedTrackColor = theme.surfaceRaised,
                        uncheckedBorderColor = theme.hairline,
                        disabledUncheckedThumbColor = theme.inkMuted.copy(alpha = 0.5f),
                        disabledUncheckedTrackColor = theme.surfaceRaised.copy(alpha = 0.5f),
                        disabledUncheckedBorderColor = theme.hairline.copy(alpha = 0.6f),
                    ),
                )
            }

            if (!hasCredentials && !isFollowing) {
                OutlinedButton(
                    onClick = onConfigureCredentials,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .semantics {
                            contentDescription = "Set Dexcom Share credentials to enable follower monitoring"
                        },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, warningColor.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = warningColor,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SET CREDENTIALS TO START",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                    )
                }
            }

            HorizontalDivider(color = theme.hairline)

            // Test Alarm action — forces a high-priority glucose_alarm notification even without live data
            OutlinedButton(
                onClick = onTestAlarm,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .semantics {
                        contentDescription = "Trigger a high-priority test glucose alarm notification"
                    },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, theme.hairline),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = theme.ink,
                ),
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = theme.accent,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "TEST ALARM NOTIFICATION",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}

private fun activeHeadlineFor(reason: AlarmReason): String = when (reason) {
    AlarmReason.URGENT_LOW -> "ACTIVE // URGENT LOW"
    AlarmReason.LOW -> "ACTIVE // LOW GLUCOSE"
    AlarmReason.HIGH -> "ACTIVE // HIGH GLUCOSE"
    AlarmReason.NO_DATA -> "ACTIVE // NO DATA"
    AlarmReason.RAPID_RISE -> "ACTIVE // RAPID RISE"
    AlarmReason.RAPID_FALL -> "ACTIVE // RAPID FALL"
}

private fun reasonLabel(reason: AlarmReason): String = when (reason) {
    AlarmReason.URGENT_LOW -> "Urgent Low"
    AlarmReason.LOW -> "Low"
    AlarmReason.HIGH -> "High"
    AlarmReason.NO_DATA -> "No Data"
    AlarmReason.RAPID_RISE -> "Rapid Rise"
    AlarmReason.RAPID_FALL -> "Rapid Fall"
}

private fun formatSnoozeUntil(epochMillis: Long): String =
    SNOOZE_TIME_FORMATTER.format(
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()),
    )

@Preview(name = "AlarmControls — Active Alarm (Cyber)")
@Composable
private fun AlarmControlsActivePreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        AlarmControls(
            alarmDecision = AlarmDecision(
                state = AlarmState.Active(reason = AlarmReason.LOW, since = 1_700_000_000_000L),
                shouldNotify = true,
                message = "Low glucose: 64 mg/dL",
                notificationPriority = NotificationPriority.HIGH,
            ),
            isFollowing = true,
            alarmsEnabled = AlarmRule().enabled,
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "AlarmControls — Snoozed (Cyber)")
@Composable
private fun AlarmControlsSnoozedPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        AlarmControls(
            alarmDecision = AlarmDecision(
                state = AlarmState.Snoozed(
                    until = 1_700_000_900_000L,
                    previousReason = AlarmReason.HIGH,
                ),
                shouldNotify = false,
                message = "",
            ),
            isFollowing = true,
            alarmsEnabled = true,
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "AlarmControls — Idle (Steve Light)")
@Composable
private fun AlarmControlsIdleStevePreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        AlarmControls(
            alarmDecision = AlarmDecision(
                state = AlarmState.Idle,
                shouldNotify = false,
                message = "",
            ),
            isFollowing = false,
            alarmsEnabled = true,
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "AlarmControls — Credentials Missing (Cyber)")
@Composable
private fun AlarmControlsCredentialsMissingPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        AlarmControls(
            alarmDecision = AlarmDecision(
                state = AlarmState.Idle,
                shouldNotify = false,
                message = "",
            ),
            isFollowing = false,
            alarmsEnabled = true,
            hasCredentials = false,
            onStartFollowing = {},
            onStopFollowing = {},
            onSnooze = {},
            modifier = Modifier.padding(12.dp),
        )
    }
}
