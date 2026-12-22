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
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.SensorsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.feature.glucose.ui.GlucoseReliabilityStatus

/**
 * Displays the current glucose reading with trend arrow, relative age, and threshold color coding.
 * Visually distinguishes "No data from sensor" vs "Cannot reach Share" vs "Credentials required".
 */
@Composable
fun ReadingCard(
    reading: GlucoseReading?,
    modifier: Modifier = Modifier,
    rule: AlarmRule = AlarmRule(),
    nowMillis: Long = System.currentTimeMillis(),
    reliabilityStatus: GlucoseReliabilityStatus = GlucoseReliabilityStatus.HEALTHY,
) {
    val theme = LocalNeonTheme.current
    val zone = if (reading == null) {
        GlucoseZone.NO_DATA
    } else {
        classifyGlucoseZone(reading.value, rule)
    }
    val statusColor = glucoseZoneColor(zone, theme)

    val badgeLabel = when {
        reading == null && reliabilityStatus == GlucoseReliabilityStatus.SHARE_UNREACHABLE -> "SHARE OFFLINE"
        reading == null && reliabilityStatus == GlucoseReliabilityStatus.CREDENTIALS_REQUIRED -> "SETUP NEEDED"
        reading == null && reliabilityStatus == GlucoseReliabilityStatus.NO_SENSOR_DATA -> "NO SENSOR DATA"
        else -> statusLabelFor(reading, rule)
    }

    val badgeColor = when {
        reading == null && reliabilityStatus == GlucoseReliabilityStatus.SHARE_UNREACHABLE ->
            glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
        reading == null && reliabilityStatus == GlucoseReliabilityStatus.CREDENTIALS_REQUIRED ->
            glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
        reading == null && reliabilityStatus == GlucoseReliabilityStatus.NO_SENSOR_DATA ->
            glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
        else -> statusColor
    }

    val borderColor = when {
        reliabilityStatus == GlucoseReliabilityStatus.SHARE_UNREACHABLE ->
            glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme).copy(alpha = 0.55f)
        zone == GlucoseZone.NO_DATA && reliabilityStatus == GlucoseReliabilityStatus.NO_SENSOR_DATA ->
            glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme).copy(alpha = 0.45f)
        zone == GlucoseZone.NO_DATA -> theme.hairline
        else -> statusColor.copy(alpha = 0.45f)
    }

    val accessibilitySummary = if (reading == null) {
        when (reliabilityStatus) {
            GlucoseReliabilityStatus.SHARE_UNREACHABLE -> "Glucose reading unavailable: Cannot reach Dexcom Share"
            GlucoseReliabilityStatus.CREDENTIALS_REQUIRED -> "Glucose reading unavailable: Credentials required"
            GlucoseReliabilityStatus.NO_SENSOR_DATA -> "Glucose reading unavailable: No data from sensor"
            GlucoseReliabilityStatus.HEALTHY -> "Glucose reading: No data"
        }
    } else {
        val age = formatReadingAge(reading.timestamp, nowMillis)
        val trendText = trendAccessibilityDescription(reading.trend)
        val reliabilityNote = when (reliabilityStatus) {
            GlucoseReliabilityStatus.SHARE_UNREACHABLE -> ", cannot reach Share"
            GlucoseReliabilityStatus.NO_SENSOR_DATA -> ", no recent data from sensor"
            else -> ""
        }
        "Glucose reading ${reading.value} milligrams per deciliter, $trendText, $badgeLabel, updated $age$reliabilityNote"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = accessibilitySummary },
        color = theme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "GLUCOSE // LIVE",
                    color = theme.inkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp,
                )

                StatusBadge(
                    text = badgeLabel,
                    color = badgeColor,
                    surfaceColor = theme.surfaceRaised,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (reading == null) {
                EmptyReadingContent(
                    reliabilityStatus = reliabilityStatus,
                    theme = theme,
                )
            } else {
                val ageText = formatReadingAge(reading.timestamp, nowMillis)
                val stale = isReadingStale(reading, rule, nowMillis)
                val trendSpoken = trendAccessibilityDescription(reading.trend)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = reading.value.toString(),
                            color = statusColor,
                            fontSize = 56.sp,
                            lineHeight = 58.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription =
                                    "Current glucose ${reading.value} milligrams per deciliter, $badgeLabel"
                            },
                        )

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(verticalArrangement = Arrangement.Center) {
                            if (reading.trend != Trend.None) {
                                Text(
                                    text = reading.trend.arrow,
                                    color = statusColor,
                                    fontSize = 30.sp,
                                    lineHeight = 32.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.semantics {
                                        contentDescription = "Glucose trend: $trendSpoken"
                                    },
                                )
                            }
                            Text(
                                text = "mg/dL",
                                color = theme.inkMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val isShareOffline = reliabilityStatus == GlucoseReliabilityStatus.SHARE_UNREACHABLE
                    val dotColor = when {
                        isShareOffline -> glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
                        stale -> glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
                        else -> statusColor
                    }
                    val footerLabel = when {
                        isShareOffline -> "$ageText · CANNOT REACH SHARE"
                        stale -> "$ageText · NO DATA FROM SENSOR"
                        reading.source == GlucoseDataSource.NIGHTSCOUT -> "$ageText · via Nightscout"
                        else -> ageText
                    }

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
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = footerLabel,
                            color = if (isShareOffline || stale) dotColor else theme.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = if (isShareOffline || stale) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = FontFamily.Monospace,
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = "TARGET ${rule.lowThreshold}–${rule.highThreshold}",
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
private fun EmptyReadingContent(
    reliabilityStatus: GlucoseReliabilityStatus,
    theme: NeonThemeData,
) {
    val icon: ImageVector
    val accent: Color
    val headline: String
    val subtitle: String

    when (reliabilityStatus) {
        GlucoseReliabilityStatus.SHARE_UNREACHABLE -> {
            icon = Icons.Default.CloudOff
            accent = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
            headline = "Cannot reach Share"
            subtitle = "Network or Dexcom Share error — check connection or retry sync"
        }

        GlucoseReliabilityStatus.CREDENTIALS_REQUIRED -> {
            icon = Icons.Default.Key
            accent = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
            headline = "Credentials required"
            subtitle = "Add your Dexcom Share login to start receiving readings"
        }

        GlucoseReliabilityStatus.NO_SENSOR_DATA -> {
            icon = Icons.Default.SensorsOff
            accent = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
            headline = "No data from sensor"
            subtitle = "Dexcom Share connected — waiting for transmitter reading"
        }

        GlucoseReliabilityStatus.HEALTHY -> {
            icon = Icons.Default.SensorsOff
            accent = theme.inkMuted
            headline = "No data"
            subtitle = "Waiting for Dexcom Share reading"
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(26.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = headline,
                color = accent,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            color = theme.inkMuted,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun StatusBadge(
    text: String,
    color: Color,
    surfaceColor: Color,
) {
    Surface(
        color = color.copy(alpha = 0.14f).takeIf { color.alpha > 0f } ?: surfaceColor,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Preview(name = "ReadingCard — In Range (Cyber)")
@Composable
private fun ReadingCardInRangePreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        ReadingCard(
            reading = GlucoseReading(
                value = 114,
                timestamp = now - 2 * 60_000L,
                trend = Trend.Flat,
            ),
            nowMillis = now,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "ReadingCard — No Data From Sensor (Cyber)")
@Composable
private fun ReadingCardNoSensorDataPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        ReadingCard(
            reading = null,
            reliabilityStatus = GlucoseReliabilityStatus.NO_SENSOR_DATA,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "ReadingCard — Cannot Reach Share (Cyber)")
@Composable
private fun ReadingCardCannotReachSharePreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        ReadingCard(
            reading = null,
            reliabilityStatus = GlucoseReliabilityStatus.SHARE_UNREACHABLE,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "ReadingCard — Cached Reading While Share Offline (Cyber)")
@Composable
private fun ReadingCardStaleShareOfflinePreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        ReadingCard(
            reading = GlucoseReading(
                value = 118,
                timestamp = now - 18 * 60_000L,
                trend = Trend.Flat,
            ),
            nowMillis = now,
            reliabilityStatus = GlucoseReliabilityStatus.SHARE_UNREACHABLE,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "ReadingCard — In Range (Steve Light)")
@Composable
private fun ReadingCardStevePreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.steve()) {
        ReadingCard(
            reading = GlucoseReading(
                value = 122,
                timestamp = now - 2 * 60_000L,
                trend = Trend.FortyFiveUp,
            ),
            nowMillis = now,
            modifier = Modifier.padding(12.dp),
        )
    }
}
