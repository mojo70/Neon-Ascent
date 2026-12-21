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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neon.ascent.core.common.LocalNeonTheme
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.Trend

/**
 * Displays the current glucose reading with trend arrow, relative age, and threshold color coding.
 * Renders a clear "No data" state when [reading] is `null`.
 */
@Composable
fun ReadingCard(
    reading: GlucoseReading?,
    modifier: Modifier = Modifier,
    rule: AlarmRule = AlarmRule(),
    nowMillis: Long = System.currentTimeMillis(),
) {
    val theme = LocalNeonTheme.current
    val zone = if (reading == null) {
        GlucoseZone.NO_DATA
    } else {
        classifyGlucoseZone(reading.value, rule)
    }
    val statusColor = glucoseZoneColor(zone, theme)
    val badgeLabel = statusLabelFor(reading, rule)
    val borderColor = if (zone == GlucoseZone.NO_DATA) {
        theme.hairline
    } else {
        statusColor.copy(alpha = 0.45f)
    }

    val accessibilitySummary = if (reading == null) {
        "Glucose reading: No data"
    } else {
        val age = formatReadingAge(reading.timestamp, nowMillis)
        val trendText = trendAccessibilityDescription(reading.trend)
        "Glucose reading ${reading.value} milligrams per deciliter, $trendText, $badgeLabel, updated $age"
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
                    color = statusColor,
                    surfaceColor = theme.surfaceRaised,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (reading == null) {
                NoDataContent(
                    inkMuted = theme.inkMuted,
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dotColor = if (stale) {
                            glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
                        } else {
                            statusColor
                        }
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (stale) "$ageText · STALE" else ageText,
                            color = if (stale) dotColor else theme.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = if (stale) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = FontFamily.Monospace,
                        )
                    }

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
private fun NoDataContent(
    inkMuted: Color,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = "No data",
                color = inkMuted,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "-- mg/dL",
                color = inkMuted.copy(alpha = 0.75f),
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Waiting for Dexcom Share reading",
            color = inkMuted.copy(alpha = 0.85f),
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

@Preview(name = "ReadingCard — Near Threshold (Cyber)")
@Composable
private fun ReadingCardNearThresholdPreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        ReadingCard(
            reading = GlucoseReading(
                value = 78,
                timestamp = now - 4 * 60_000L,
                trend = Trend.FortyFiveDown,
            ),
            nowMillis = now,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "ReadingCard — Out of Range (Cyber)")
@Composable
private fun ReadingCardOutOfRangePreview() {
    val now = 1_700_000_000_000L
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        ReadingCard(
            reading = GlucoseReading(
                value = 52,
                timestamp = now - 60_000L,
                trend = Trend.DoubleDown,
            ),
            nowMillis = now,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Preview(name = "ReadingCard — No Data (Cyber)")
@Composable
private fun ReadingCardNoDataPreview() {
    CompositionLocalProvider(LocalNeonTheme provides NeonThemeData.cyber()) {
        ReadingCard(
            reading = null,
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
